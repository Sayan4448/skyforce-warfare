package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.util.SkyExplosions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Free-fall bomb: keeps the bomber's speed, nose follows the velocity, whistles while falling, explodes on contact. */
public class BombEntity extends ThrowableProjectile {
    private static final int MAX_AGE = 600;
    private static final double WHISTLE_DROP = 3.0;

    public final FlightDir flight = new FlightDir();
    private double startY = Double.NaN;
    private boolean whistled;

    public BombEntity(EntityType<? extends BombEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected float getGravity() {
        return 0.05f;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 192.0 * 192.0;
    }

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;
        if (level().isClientSide) {
            flight.update(getDeltaMovement());
            if (tickCount % 2 == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.25, getZ(), 0.0, 0.0, 0.0);
            return;
        }
        if (Double.isNaN(startY)) startY = getY();
        if (!whistled && startY - getY() > WHISTLE_DROP && getDeltaMovement().y < 0.0) {
            whistled = true;
            // Entity-bound sound: it follows the bomb on every client.
            level().playSound(null, this, SkySounds.BOMB_WHISTLE.get(), SoundSource.NEUTRAL, 4.0f, 0.95f + random.nextFloat() * 0.1f);
        }
        if (tickCount > MAX_AGE) discard();
    }

    @Override
    protected void onHit(HitResult result) {
        if (level().isClientSide || isRemoved()) return;
        super.onHit(result);
        Vec3 at = result.getLocation();
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, SkyConfig.BOMB_POWER.get().floatValue());
        discard();
    }
}
