package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.util.SkyExplosions;
import immersive_aircraft.entity.bullet.BulletEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Tank shell: fast, slight drop, smoke trail, explodes on impact. */
public class ShellEntity extends BulletEntity {
    private static final double GRAVITY = 0.015;
    private static final int MAX_AGE = 200;

    public ShellEntity(EntityType<? extends ShellEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float getInertia() {
        return 1.0f; // no air drag
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    @Override
    public void tick() {
        setDeltaMovement(getDeltaMovement().add(0.0, -GRAVITY, 0.0)); // both sides, so clients predict the arc
        super.tick();
        if (level().isClientSide) {
            for (int i = 0; i < 3; i++) {
                double t = i / 3.0;
                level().addParticle(ParticleTypes.SMOKE,
                        Mth.lerp(t, xo, getX()), Mth.lerp(t, yo, getY()) + 0.125, Mth.lerp(t, zo, getZ()), 0.0, 0.01, 0.0);
            }
        } else if (tickCount > MAX_AGE) {
            discard();
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result); // direct-hit damage, then discard (server)
        if (!level().isClientSide) {
            Vec3 p = result.getLocation();
            SkyExplosions.explode(level(), this, p.x, p.y, p.z, SkyConfig.SHELL_POWER.get().floatValue());
        }
    }
}
