package com.craftostudio.skyforce.weapon;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

/** Decoy flare: burns bright for 3-4 s, brakes hard behind the aircraft and sinks slowly. Missiles may chase it. */
public class FlareEntity extends ThrowableProjectile {
    private static final double AIR_BRAKE = 0.93;
    private final int life;

    public FlareEntity(EntityType<? extends FlareEntity> type, Level level) {
        super(type, level);
        life = 60 + random.nextInt(21);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected float getGravity() {
        return 0.01f;
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return false;
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        if (!level().isClientSide) discard();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;
        setDeltaMovement(getDeltaMovement().scale(AIR_BRAKE));
        if (level().isClientSide) {
            // Forced particles: visible from far away, like a real flare.
            double x = getX(), y = getY() + 0.1, z = getZ();
            level().addParticle(ParticleTypes.FLAME, true, x, y, z, 0.0, 0.0, 0.0);
            level().addParticle(ParticleTypes.FLAME, true, x + (random.nextDouble() - 0.5) * 0.3, y, z + (random.nextDouble() - 0.5) * 0.3, 0.0, 0.02, 0.0);
            level().addParticle(ParticleTypes.END_ROD, true, x, y, z,
                    (random.nextDouble() - 0.5) * 0.06, (random.nextDouble() - 0.5) * 0.06, (random.nextDouble() - 0.5) * 0.06);
            if (tickCount % 2 == 0) level().addParticle(ParticleTypes.SMOKE, true, x, y, z, 0.0, 0.03, 0.0);
        } else if (tickCount > life) {
            discard();
        }
    }
}
