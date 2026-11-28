package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.util.SkyExplosions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Cluster sub-munition: falls silently and explodes on contact (power = 40 % of the bomb power, about 2). */
public class BombletEntity extends FallingOrdnance {
    private static final float POWER_FACTOR = 0.4f;

    public BombletEntity(EntityType<? extends BombletEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected int maxAge() {
        return 300;
    }

    @Override
    protected float whistleVolume() {
        return 0.0f; // ten whistles at once would drown everything
    }

    // Neighbours going off must not shove the others out of the pattern.
    @Override
    public boolean ignoreExplosion() {
        return true;
    }

    @Override
    protected void clientTick() {
        if (tickCount % 3 == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.15, getZ(), 0.0, 0.0, 0.0);
    }

    @Override
    protected void detonate(HitResult result) {
        Vec3 at = result.getLocation();
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, SkyConfig.BOMB_POWER.get().floatValue() * POWER_FACTOR);
        discard();
    }
}
