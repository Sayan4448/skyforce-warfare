package com.craftostudio.skyforce.ground;

import immersive_aircraft.config.Config;
import immersive_aircraft.entity.misc.PositionDescriptor;
import immersive_aircraft.entity.weapon.BulletWeapon;
import immersive_aircraft.entity.weapon.Weapon;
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
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.Map;

/**
 * Tracked vehicle with a 360° turret that follows the gunner's view (Rhino, Hydre, Taureau). One crew member drives and
 * shoots. The turret state is computed on every side from the gunner's synced view, in hull space so it also works on
 * slopes; guns are built in ({@link BuiltInGun}) and fire through {@link GroundFireMessage}, which carries no direction:
 * the server aims from its own turret state.
 */
public abstract class TurretVehicleEntity extends GroundVehicleEntity {
    /** Entity event: the main gun fired (recoil, flash, smoke on every tracking client). */
    public static final byte EVENT_MAIN_GUN = 90;

    private static final EntityDataAccessor<Integer> PRIMARY_AMMO = SynchedEntityData.defineId(TurretVehicleEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SECONDARY_AMMO = SynchedEntityData.defineId(TurretVehicleEntity.class, EntityDataSerializers.INT);

    /** Turret yaw relative to the hull (degrees, +right) and gun elevation (degrees, +up), computed on every side. */
    public float turretYaw, prevTurretYaw, elevation, prevElevation;
    /** Main gun recoil, 1 right after a shot, eases back to 0 (clients). */
    public float recoil, prevRecoil;
    /** Ticks until the main gun is ready, as seen by clients (started by the fire event). */
    public int reload;
    /** The main gun, followed by the 3rd-person gun sight ({@link #gunLine}). */
    @Nullable private Weapon sightGun;

    protected TurretVehicleEntity(EntityType<? extends TurretVehicleEntity> type, Level level) {
        super(type, level);
        adaptPlayerRotation = false; // the view (= turret aim) stays put while the hull turns
    }

    // ---- geometry and tuning ----

    /** Turret pivot in hull space (model pivot): height and forward offset. */
    protected abstract float turretPivotY();

    protected abstract float turretPivotZ();

    public abstract float minElevation();

    public abstract float maxElevation();

    /** Degrees per tick. */
    protected abstract float traverseSpeed();

    protected abstract float elevationSpeed();

    /** Share of the recoil kept per tick. */
    protected float recoilDecay() {
        return 0.8f;
    }

    /** Points the built-in guns' mounts along the current turret state. */
    protected abstract void updateMounts();

    /** Server, every 10 ticks: counts the ammo shown on the HUD ({@link #setAmmo}). */
    protected abstract void countAmmo();

    /** Server: the gunner pulled a trigger (SkyKeys F = primary, C = secondary). The sender is already checked to be the gunner. */
    protected abstract void pullTrigger(ServerPlayer gunner, boolean primary);

    /** Client: ticks between two fire requests while the trigger is held; 0 = this trigger never fires. */
    public abstract int triggerInterval(boolean primary);

    /** Client: false while the gun is known to be reloading (no request is sent). */
    public boolean triggerReady(boolean primary) {
        return true;
    }

    /** Client: holding the secondary trigger (C) zooms the view instead of firing. */
    public boolean zoomsOnSecondary() {
        return false;
    }

    /** Server: the gunner asked for the next target (H). The sender is already checked to be the gunner. */
    protected void cycleTarget(ServerPlayer gunner) {
    }

    /** Client: whether {@link #cycleTarget} does anything on this vehicle (no request is sent otherwise). */
    public boolean cyclesTargets() {
        return false;
    }

    @Override
    public boolean isTracked() {
        return true;
    }

    @Override
    public float engineLoopTopSpeed() {
        return 0.4f;
    }

    @Override
    public float engineLoopPitch() {
        return 0.7f;
    }

    // Tracks sit ~1.3 blocks (V2) from the hull axis: that much track per radian of pivot turn.
    @Override
    protected float turnTravel() {
        return GroundScale.TANK * 1.3f;
    }

    @Override
    public double getZoom() {
        return GroundScale.TANK * 4.0;
    }

    // about a block above the turret roof and the gunner's head
    @Override
    public double cameraPivotHeight() {
        return getBbHeight() + 2.0;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PRIMARY_AMMO, 0);
        entityData.define(SECONDARY_AMMO, 0);
    }

    // ---- tick ----

    @Override
    public void tick() {
        super.tick();

        prevTurretYaw = turretYaw;
        prevElevation = elevation;
        prevRecoil = recoil;
        recoil *= recoilDecay();
        if (reload > 0) {
            reload--;
        }

        Entity gunner = getGunner(0);
        if (gunner != null) {
            aimTurret(gunner);
        }
        updateMounts();

        if (!level().isClientSide && tickCount % 10 == 0) {
            countAmmo();
        }
    }

    /** Turns the turret toward the gunner's view, expressed in hull space so it also works on slopes. */
    private void aimTurret(Entity gunner) {
        Vector3f look = Vec3.directionFromRotation(gunner.getXRot(), gunner.getYRot()).toVector3f();
        Vector3f local = getVehicleNormalTransform().transpose().transform(look); // world -> hull
        float targetYaw = (float) Math.toDegrees(Math.atan2(-local.x(), local.z()));
        float targetElevation = Mth.clamp((float) Math.toDegrees(Math.asin(Mth.clamp(local.y(), -1.0f, 1.0f))), minElevation(), maxElevation());
        turretYaw = Mth.wrapDegrees(Mth.approachDegrees(turretYaw, targetYaw, traverseSpeed()));
        elevation = Mth.approach(elevation, targetElevation, elevationSpeed());
    }

    /** Mount = turret pivot, turret yaw, offset of the gun in turret space, then elevation about that point. */
    protected void setMount(Weapon weapon, Vector3f fromTurret) {
        if (sightGun == null) {
            sightGun = weapon; // the first gun mounted is the main gun (updateMounts order)
        }
        weapon.getMount().transform().identity()
                .translate(0.0f, turretPivotY(), turretPivotZ())
                .rotateY(-turretYaw * Mth.DEG_TO_RAD)
                .translate(fromTurret)
                .rotateX(-elevation * Mth.DEG_TO_RAD);
    }

    /** World direction of a gun, from the turret state (never from the client). */
    public Vector3f aimDirection(Weapon weapon) {
        return new Vector3f(0.0f, 0.0f, 1.0f)
                .mul(new Matrix3f(weapon.getMount().transform()))
                .mul(getVehicleNormalTransform())
                .normalize();
    }

    /** World position of a point in a gun's mount space. */
    public Vec3 muzzle(Weapon weapon, float x, float y, float z) {
        Vector4f p = new Vector4f(x, y, z, 1.0f).mul(weapon.getMount().transform()).mul(getVehicleTransform());
        return new Vec3(p.x(), p.y(), p.z());
    }

    /**
     * Client gun sight: the line the main gun fires along (the first gun {@link #setMount} placed), interpolated for
     * this frame. [0] = a point on it, [1] = its unit direction, world space; null before any gun is mounted.
     */
    @Nullable
    public Vec3[] gunLine(float partialTick) {
        if (sightGun == null) {
            return null;
        }
        float yaw = Mth.rotLerp(partialTick, prevTurretYaw, turretYaw) * Mth.DEG_TO_RAD;
        float elev = Mth.lerp(partialTick, prevElevation, elevation) * Mth.DEG_TO_RAD;
        // the gun's offset in turret space, read back from its mount: pivot + yaw rotation of that offset
        Vector3f fromTurret = sightGun.getMount().transform().getTranslation(new Vector3f())
                .sub(0.0f, turretPivotY(), turretPivotZ()).rotateY(turretYaw * Mth.DEG_TO_RAD);
        Vector3f hull = fromTurret.rotateY(-yaw).add(0.0f, turretPivotY(), turretPivotZ());
        Vector4f world = new Vector4f(hull, 1.0f).mul(getVehicleTransform());
        Vector3f dir = new Vector3f(0.0f, 0.0f, 1.0f).rotateX(-elev).rotateY(-yaw).mul(getVehicleNormalTransform()).normalize();
        Vec3 lag = getPosition(partialTick).subtract(position()); // the vehicle transform is the tick position
        return new Vec3[]{new Vec3(world.x() + lag.x, world.y() + lag.y, world.z() + lag.z), new Vec3(dir)};
    }

    /** World position of the turret pivot. */
    public Vec3 turretCenter() {
        Vector4f p = transformPosition(getVehicleTransform(), 0.0f, turretPivotY(), turretPivotZ());
        return new Vec3(p.x(), p.y(), p.z());
    }

    // ---- firing ----

    /** Server: a fire request from {@link GroundFireMessage}. Only the gunner may fire; the guns check rate and ammo. */
    public final void serverFire(ServerPlayer player, boolean primary) {
        if (getGunner(0) == player && !isRemoved() && !com.craftostudio.skyforce.bombs.EmpEffect.isDisabled(this)) {
            pullTrigger(player, primary);
        }
    }

    /** Server: a next-target request from {@link GroundFireMessage}. Only the gunner may cycle; the vehicle limits the rate. */
    public final void serverCycleTarget(ServerPlayer player) {
        if (getGunner(0) == player && !isRemoved()) {
            cycleTarget(player);
        }
    }

    /** Client: muzzle flash, flames, smoke cone and a dust ring around the hull. */
    protected void blastEffects(Vec3 m, Vector3f d, float scale, double ringRadius) {
        level().addParticle(ParticleTypes.FLASH, m.x, m.y, m.z, 0.0, 0.0, 0.0);
        int flames = Math.round(8 * scale), smoke = Math.round(18 * scale);
        for (int i = 0; i < flames; i++) {
            double s = 0.1 + random.nextDouble() * 0.25;
            level().addParticle(ParticleTypes.FLAME, m.x, m.y, m.z,
                    d.x() * s + random.nextGaussian() * 0.03, d.y() * s + random.nextGaussian() * 0.03, d.z() * s + random.nextGaussian() * 0.03);
        }
        for (int i = 0; i < smoke; i++) {
            double s = random.nextDouble() * 0.4 * scale;
            level().addParticle(ParticleTypes.LARGE_SMOKE, m.x, m.y, m.z,
                    d.x() * s + random.nextGaussian() * 0.04, d.y() * s + 0.02 + random.nextGaussian() * 0.04, d.z() * s + random.nextGaussian() * 0.04);
        }
        // blast dust kicked up around the hull
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8.0;
            double cx = Math.cos(a), cz = Math.sin(a);
            level().addParticle(ParticleTypes.POOF, getX() + cx * ringRadius, getY() + 0.2, getZ() + cz * ringRadius, cx * 0.2, 0.02, cz * 0.2);
        }
    }

    // ---- ammo shown on the HUD ----

    protected void setAmmo(int primary, int secondary) {
        entityData.set(PRIMARY_AMMO, primary);
        entityData.set(SECONDARY_AMMO, secondary);
    }

    public int getPrimaryAmmo() {
        return entityData.get(PRIMARY_AMMO);
    }

    public int getSecondaryAmmo() {
        return entityData.get(SECONDARY_AMMO);
    }

    /** Items of one kind in the vehicle inventory. */
    protected int countItems(Item item) {
        int n = 0;
        for (int i = 0; i < getInventory().getContainerSize(); i++) {
            ItemStack stack = getInventory().getItem(i);
            if (stack.is(item)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    /** Rounds left in gunpowder-fed guns: their loaded units plus the inventory gunpowder (IA's gunpowderAmmunition). */
    protected int countPowderRounds(int cost, BulletWeapon... guns) {
        int rounds = 0;
        for (BulletWeapon gun : guns) {
            rounds += gun.getAmmo() / cost;
        }
        Map<String, Integer> powder = Config.getInstance().gunpowderAmmunition;
        for (int i = 0; i < getInventory().getContainerSize(); i++) {
            ItemStack stack = getInventory().getItem(i);
            if (!stack.isEmpty()) {
                Integer units = powder.get(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
                if (units != null) {
                    rounds += stack.getCount() * units / cost;
                }
            }
        }
        return rounds;
    }

    // ---- riders ----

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
        float pivotZ = turretPivotZ();
        float a = -turretYaw * Mth.DEG_TO_RAD;
        float dx = seat.x(), dz = seat.z() - pivotZ;
        float x = dx * Mth.cos(a) + dz * Mth.sin(a);
        float z = -dx * Mth.sin(a) + dz * Mth.cos(a) + pivotZ;
        Vector4f world = transformPosition(getVehicleTransform(), x, seat.y() + (float) passenger.getMyRidingOffset(), z);
        positionUpdater.accept(passenger, world.x(), world.y(), world.z());
        copyEntityData(passenger);
    }
}
