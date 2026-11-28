package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.config.Config;
import immersive_aircraft.entity.misc.PositionDescriptor;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.Map;

/**
 * Main battle tank: pivot steering, 360° turret that follows the gunner's view, built-in cannon (left click)
 * and coaxial machine gun (right click). One crew member drives and shoots.
 */
public class RhinoEntity extends GroundVehicleEntity {
    /** Entity event: the main gun fired (recoil, flash, smoke on every tracking client). */
    public static final byte EVENT_CANNON = 90;
    public static final int RELOAD_TICKS = 60;
    public static final float MIN_ELEVATION = -10.0f, MAX_ELEVATION = 20.0f;
    private static final float TRAVERSE_SPEED = 6.0f, ELEVATION_SPEED = 3.0f; // degrees per tick

    // Model pivots (contract §4): turret (0, 1.35, -0.2), barrel (0, 1.75, 0.7), mg (-0.5, 2.05, -0.5)
    private static final float TURRET_Y = 1.35f, TURRET_Z = -0.2f;
    private static final Vector3f BARREL_FROM_TURRET = new Vector3f(0.0f, 0.4f, 0.9f);
    private static final Vector3f MG_FROM_TURRET = new Vector3f(-0.5f, 0.7f, -0.3f);
    private static final float BARREL_LENGTH = 2.8f;

    private static final EntityDataAccessor<Integer> SHELLS = SynchedEntityData.defineId(RhinoEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ROUNDS = SynchedEntityData.defineId(RhinoEntity.class, EntityDataSerializers.INT);

    /** Turret yaw relative to the hull (degrees, +right) and barrel elevation (degrees, +up), computed on every side. */
    public float turretYaw, prevTurretYaw, elevation, prevElevation;
    /** Barrel recoil, 1 right after a shot, eases back to 0 (clients). */
    public float recoil, prevRecoil;
    /** Ticks until the main gun is ready, as seen by clients (started by the fire event). */
    public int reload;

    private final TankCannon cannon;
    private final CoaxGun coax;

    public RhinoEntity(EntityType<? extends RhinoEntity> type, Level level) {
        super(type, level);
        adaptPlayerRotation = false; // the view (= turret aim) stays put while the hull turns
        cannon = new TankCannon(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -1);
        coax = new CoaxGun(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -2);
        updateMounts();
    }

    @Override
    public Item asItem() {
        return SkyItems.RHINO.get();
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(SHELLS, 0);
        entityData.define(ROUNDS, 0);
    }

    @Override
    protected float steer(float input, double forwardSpeed) {
        return getProperties().get(VehicleStat.YAW_SPEED) * input; // pivot turn, even when stopped
    }

    @Override
    protected float tiltHalfLength() {
        return 1.9f;
    }

    @Override
    protected float tiltHalfWidth() {
        return 1.25f;
    }

    @Override
    protected float turnTravel() {
        return 1.3f;
    }

    @Override
    public double getZoom() {
        return 4.0;
    }

    @Override
    public void tick() {
        super.tick();

        prevTurretYaw = turretYaw;
        prevElevation = elevation;
        prevRecoil = recoil;
        recoil *= 0.8f;
        if (reload > 0) {
            reload--;
        }

        Entity gunner = getGunner(0);
        if (gunner != null) {
            aimTurret(gunner);
        }
        updateMounts();

        if (!level().isClientSide && tickCount % 10 == 0) {
            updateAmmoCounts();
        }
    }

    /** Turns the turret toward the gunner's view, expressed in hull space so it also works on slopes. */
    private void aimTurret(Entity gunner) {
        Vector3f look = Vec3.directionFromRotation(gunner.getXRot(), gunner.getYRot()).toVector3f();
        Vector3f local = getVehicleNormalTransform().transpose().transform(look); // world -> hull
        float targetYaw = (float) Math.toDegrees(Math.atan2(-local.x(), local.z()));
        float targetElevation = Mth.clamp((float) Math.toDegrees(Math.asin(Mth.clamp(local.y(), -1.0f, 1.0f))), MIN_ELEVATION, MAX_ELEVATION);
        turretYaw = Mth.wrapDegrees(Mth.approachDegrees(turretYaw, targetYaw, TRAVERSE_SPEED));
        elevation = Mth.approach(elevation, targetElevation, ELEVATION_SPEED);
    }

    private void updateMounts() {
        setMount(cannon, BARREL_FROM_TURRET);
        setMount(coax, MG_FROM_TURRET);
    }

    private void setMount(Weapon weapon, Vector3f fromTurret) {
        weapon.getMount().transform().identity()
                .translate(0.0f, TURRET_Y, TURRET_Z)
                .rotateY(-turretYaw * Mth.DEG_TO_RAD)
                .translate(fromTurret)
                .rotateX(-elevation * Mth.DEG_TO_RAD);
    }

    /** World direction of a gun, from the turret state (never from the client). */
    private Vector3f aimDirection(Weapon weapon) {
        return new Vector3f(0.0f, 0.0f, 1.0f)
                .mul(new Matrix3f(weapon.getMount().transform()))
                .mul(getVehicleNormalTransform())
                .normalize();
    }

    private Vec3 muzzle(Weapon weapon, float forward) {
        Vector4f p = new Vector4f(0.0f, 0.0f, forward, 1.0f).mul(weapon.getMount().transform()).mul(getVehicleTransform());
        return new Vec3(p.x(), p.y(), p.z());
    }

    /** Server: a fire request from {@link GroundFireMessage}. Cooldown and ammo are checked by the guns. */
    public void serverFire(ServerPlayer player, boolean mainGun) {
        if (getGunner(0) != player) {
            return;
        }
        if (mainGun) {
            if (cannon.tryFire(aimDirection(cannon))) {
                level().broadcastEntityEvent(this, EVENT_CANNON);
            }
        } else {
            coax.tryFire(aimDirection(coax));
        }
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_CANNON) {
            recoil = 1.0f;
            reload = RELOAD_TICKS;
            cannonEffects();
        } else {
            super.handleEntityEvent(id);
        }
    }

    private void cannonEffects() {
        Vec3 m = muzzle(cannon, BARREL_LENGTH + 0.2f);
        Vector3f d = aimDirection(cannon);
        level().addParticle(ParticleTypes.FLASH, m.x, m.y, m.z, 0.0, 0.0, 0.0);
        for (int i = 0; i < 8; i++) {
            double s = 0.1 + random.nextDouble() * 0.25;
            level().addParticle(ParticleTypes.FLAME, m.x, m.y, m.z,
                    d.x() * s + random.nextGaussian() * 0.03, d.y() * s + random.nextGaussian() * 0.03, d.z() * s + random.nextGaussian() * 0.03);
        }
        for (int i = 0; i < 18; i++) {
            double s = random.nextDouble() * 0.4;
            level().addParticle(ParticleTypes.LARGE_SMOKE, m.x, m.y, m.z,
                    d.x() * s + random.nextGaussian() * 0.04, d.y() * s + 0.02 + random.nextGaussian() * 0.04, d.z() * s + random.nextGaussian() * 0.04);
        }
        // blast dust kicked up around the hull
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8.0;
            double cx = Math.cos(a), cz = Math.sin(a);
            level().addParticle(ParticleTypes.POOF, getX() + cx * 2.0, getY() + 0.2, getZ() + cz * 2.0, cx * 0.2, 0.02, cz * 0.2);
        }
    }

    private void updateAmmoCounts() {
        Map<String, Integer> powder = Config.getInstance().gunpowderAmmunition;
        int shells = 0, rounds = coax.getAmmo() / CoaxGun.COST;
        for (int i = 0; i < getInventory().getContainerSize(); i++) {
            ItemStack stack = getInventory().getItem(i);
            if (stack.is(SkyItems.TANK_SHELL.get())) {
                shells += stack.getCount();
            } else if (!stack.isEmpty()) {
                Integer units = powder.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                if (units != null) {
                    rounds += stack.getCount() * units / CoaxGun.COST;
                }
            }
        }
        entityData.set(SHELLS, shells);
        entityData.set(ROUNDS, rounds);
    }

    public int getShells() {
        return entityData.get(SHELLS);
    }

    public int getRounds() {
        return entityData.get(ROUNDS);
    }

    // 360° turret: IA clamps riders to ±105° of the hull on both sides, which would fight the turret.
    @Override
    public void copyEntityData(Entity entity) {
        entity.setYBodyRot(entity.getYRot());
        entity.setYHeadRot(entity.getYRot());
    }

    /** Seats sit in the turret hatch: they swing around the turret axis with the turret. */
    @Override
    public void positionRider(@NotNull Entity passenger, @NotNull MoveFunction positionUpdater) {
        if (!hasPassenger(passenger)) {
            return;
        }
        List<List<PositionDescriptor>> seats = getVehicleData().getPassengerPositions();
        int size = getPassengers().size() - 1;
        int index = getPassengers().indexOf(passenger);
        if (size >= seats.size() || index < 0 || index >= seats.get(size).size()) {
            return;
        }
        PositionDescriptor seat = seats.get(size).get(index);
        float a = -turretYaw * Mth.DEG_TO_RAD;
        float dx = seat.x(), dz = seat.z() - TURRET_Z;
        float x = dx * Mth.cos(a) + dz * Mth.sin(a);
        float z = -dx * Mth.sin(a) + dz * Mth.cos(a) + TURRET_Z;
        Vector4f world = transformPosition(getVehicleTransform(), x, seat.y() + (float) passenger.getMyRidingOffset(), z);
        positionUpdater.accept(passenger, world.x(), world.y(), world.z());
        copyEntityData(passenger);
    }
}
