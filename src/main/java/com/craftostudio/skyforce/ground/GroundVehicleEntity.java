package com.craftostudio.skyforce.ground;

import immersive_aircraft.entity.EngineVehicle;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

import java.util.List;

/**
 * Shared base for tracked and wheeled vehicles: drives on the ground only, climbs one block,
 * falls with gravity, grips sideways and never flies. Fuel, inventory and damage come from IA.
 * <p>
 * Physics use the flat (yaw-only) hull axes. Pitch and roll only follow the terrain under the hull;
 * every side computes them from the same blocks, so remote players see the tilt too (IA does not sync roll).
 */
public abstract class GroundVehicleEntity extends EngineVehicle {
    private static final float MAX_TILT = 25.0f;

    /** Smoothed steering input, +1 = left. Only meaningful on the driver's side. */
    protected float steerInput;
    /** Signed distance driven along the hull, from position deltas on every side (wheel / track animation). */
    public double travelled, prevTravelled;

    protected GroundVehicleEntity(EntityType<? extends GroundVehicleEntity> type, Level level) {
        super(type, level, true);
        setMaxUpStep(1.05f);
    }

    /** Degrees of yaw to subtract this tick for a steering input (+1 = left) at a forward speed in blocks/tick. */
    protected abstract float steer(float input, double forwardSpeed);

    /** Half the distance between the front/back terrain samples. */
    protected abstract float tiltHalfLength();

    /** Half the distance between the left/right terrain samples. */
    protected abstract float tiltHalfWidth();

    /** Share of the sideways velocity removed per tick on the ground (0..1). */
    protected float lateralGrip() {
        return 0.8f;
    }

    /** Extra animation travel per radian of yaw (tracks keep rolling while pivoting). */
    protected float turnTravel() {
        return 0.0f;
    }

    /** Engine loop: tracked vehicles use the tank engine, wheeled ones the car engine. */
    public boolean isTracked() {
        return false;
    }

    /** Engine loop: speed (blocks/tick) at which pitch and volume peak. */
    public float engineLoopTopSpeed() {
        return 1.0f;
    }

    /** Engine loop: pitch when idling. */
    public float engineLoopPitch() {
        return 0.8f;
    }

    /**
     * Third person: height above the vehicle origin of the point the camera orbits (client, ground.client.GroundCamera).
     * Above the hull and the crew, so looking up never pulls the camera into the hull or the ground under it.
     */
    public double cameraPivotHeight() {
        return getBbHeight() + 1.5;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    // IA plays engine sounds as one-shots every few ticks; ground vehicles use a client loop instead.
    @Override
    protected SoundEvent getEngineSound() {
        return SoundEvents.EMPTY;
    }

    public Vec3 flatForward() {
        float r = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(r), 0.0, Mth.cos(r));
    }

    /** Local +X, the driver's left. */
    public Vec3 flatLeft() {
        float r = getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(Mth.cos(r), 0.0, Mth.sin(r));
    }

    @Override
    protected void updateController() {
        if (!isVehicle()) {
            return;
        }
        if (canTurnOnEngine(getControllingPassenger())) {
            setEngineTarget(1.0f); // no-op without fuel when the vehicle has boilers
        }

        steerInput += (movementX - steerInput) * 0.35f;
        Vec3 forward = flatForward();
        setYRot(getYRot() - steer(steerInput, getDeltaMovement().dot(forward)));

        if (onGround()) {
            float input = movementZ < 0 ? movementZ * 0.5f : movementZ; // reverse at half thrust
            float power = getEnginePower();
            float thrust = power * power * getProperties().get(VehicleStat.ENGINE_SPEED) * input;
            setDeltaMovement(getDeltaMovement().add(forward.scale(thrust)));
        }
    }

    @Override
    protected void updateVelocity() {
        applyFriction(); // also the only gravity: IA vehicles are isNoGravity()
        if (onGround()) {
            Vec3 v = getDeltaMovement();
            Vec3 side = flatLeft();
            setDeltaMovement(v.subtract(side.scale(v.dot(side) * lateralGrip())));
        }
    }

    @Override
    public void tick() {
        super.tick();

        prevTravelled = travelled;
        Vec3 forward = flatForward();
        double d = (getX() - xo) * forward.x + (getZ() - zo) * forward.z;
        d += Math.abs(Mth.wrapDegrees(getYRot() - yRotO)) * Mth.DEG_TO_RAD * turnTravel();
        travelled += Mth.clamp(d, -3.0, 3.0); // ignore teleports

        updateTilt();
    }

    private void updateTilt() {
        Vec3 forward = flatForward().scale(tiltHalfLength());
        Vec3 left = flatLeft().scale(tiltHalfWidth());
        double front = groundHeight(forward), back = groundHeight(forward.reverse());
        double l = groundHeight(left), r = groundHeight(left.reverse());

        // +xRot = nose down, +roll = left side up (IA vehicle transform)
        float targetPitch = Mth.clamp((float) Math.toDegrees(Math.atan2(back - front, 2.0 * tiltHalfLength())), -MAX_TILT, MAX_TILT);
        float targetRoll = Mth.clamp((float) Math.toDegrees(Math.atan2(l - r, 2.0 * tiltHalfWidth())), -MAX_TILT, MAX_TILT);

        prevRoll = roll;
        setXRot(getXRot() + (targetPitch - getXRot()) * 0.3f);
        roll += (targetRoll - roll) * 0.3f;
    }

    /** Top of the highest solid block under a hull-relative point, within one block up / 1.5 down; hull height if none. */
    private double groundHeight(Vec3 offset) {
        int x = Mth.floor(getX() + offset.x), z = Mth.floor(getZ() + offset.z);
        int top = Mth.floor(getY() + 0.99), bottom = Mth.floor(getY() - 1.5);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = top; y >= bottom; y--) {
            pos.set(x, y, z);
            VoxelShape shape = level().getBlockState(pos).getCollisionShape(level(), pos);
            if (!shape.isEmpty()) {
                return y + shape.max(Direction.Axis.Y);
            }
        }
        return getY();
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        // IA reports terrain bumps (slabs, small drops, walls) as fall damage from the driver's client.
        // Soften them so normal driving does not wreck the vehicle; big crashes still hurt.
        if (source.is(DamageTypes.FALL)) {
            amount = Math.max(0.0f, amount - 12.0f) * 0.5f;
            if (amount <= 0.0f) {
                return false;
            }
        }
        return super.hurt(source, amount);
    }

    @Override
    public void fireWeapon(int slot, int index, Vector3f direction) {
        // IA's FireMessage trusts the client: ignore slots and indices that do not exist
        List<Weapon> list = getWeapons().get(slot);
        if (list != null && index >= 0 && index < list.size()) {
            super.fireWeapon(slot, index, direction);
        }
    }

    /** Projectile owner: the gunner for kill credit, never a creative player (IA deletes any vehicle a creative player hits). */
    static Entity attacker(VehicleEntity vehicle) {
        Entity gunner = vehicle.getGunner(0);
        return gunner instanceof Player player && !player.getAbilities().instabuild ? gunner : vehicle;
    }
}
