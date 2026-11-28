package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.util.SkyExplosions;
import immersive_aircraft.entity.bullet.BulletEntity;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Unguided rocket: flies straight at launch speed (no drag), smoke trail, explodes on impact (70 % of the missile
 * power), bursts harmlessly in the air after 4 s.
 */
public class RocketEntity extends BulletEntity {
    private static final int LIFETIME = 80;
    private static final float POWER_FACTOR = 0.7f;
    private static final double MAX_STEP_SQR = 16.0 * 16.0; // a longer move is a teleport, not a direction

    public final FlightDir flight = new FlightDir();
    // Client: position at the end of the previous tick. The motion packet clamps each velocity axis to 3.9 b/t, so
    // a rocket fired from a fast jet would point the wrong way if its nose followed the client-side velocity.
    @Nullable private Vec3 lastPos;

    public RocketEntity(EntityType<? extends RocketEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float getInertia() {
        return 1.0f;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    // The vanilla trail spawns half a block above the projectile: use a particle that pops out of water at once.
    @Override
    protected ParticleOptions getTrailParticle() {
        return ParticleTypes.BUBBLE;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public void tick() {
        if (!level().isClientSide && tickCount > LIFETIME) {
            airburst();
            return;
        }
        super.tick();
        if (isRemoved() || !level().isClientSide) return;
        // Sampled after the move (xo.. are already overwritten before tick()).
        Vec3 pos = position();
        Vec3 prev = lastPos;
        lastPos = pos;
        Vec3 step = prev == null ? getDeltaMovement() : pos.subtract(prev);
        if (step.lengthSqr() > 1.0e-6 && step.lengthSqr() < MAX_STEP_SQR) {
            flight.update(step);
            trail(prev == null ? pos.subtract(step) : prev, pos);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        if (level().isClientSide || isRemoved()) return; // the server decides, clients just see the explosion
        Vec3 at = result.getLocation();
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, SkyConfig.MISSILE_POWER.get().floatValue() * POWER_FACTOR);
        super.onHit(result); // direct-hit damage, then discard
    }

    /** Server: out of fuel, pops in the air without damage. */
    private void airburst() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.POOF, getX(), getY(), getZ(), 6, 0.3, 0.3, 0.3, 0.02);
        }
        discard();
    }

    /** Client: flame at the nozzle and grey smoke filling the gap since the last tick. */
    private void trail(Vec3 from, Vec3 to) {
        Vec3 d = flight.get(1.0f);
        if (d == null) return;
        double h = getBbHeight() * 0.5;
        Vec3 tail = to.add(0.0, h, 0.0).subtract(d.scale(0.5));
        Vec3 prevTail = from.add(0.0, h, 0.0).subtract(d.scale(0.5));
        level().addParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z, -d.x * 0.05, -d.y * 0.05, -d.z * 0.05);
        for (int i = 0; i < 3; i++) {
            Vec3 p = prevTail.lerp(tail, i / 3.0);
            level().addParticle(i == 0 ? ParticleTypes.CLOUD : ParticleTypes.SMOKE, true, p.x, p.y, p.z,
                    (random.nextDouble() - 0.5) * 0.02, 0.01, (random.nextDouble() - 0.5) * 0.02);
        }
    }
}
