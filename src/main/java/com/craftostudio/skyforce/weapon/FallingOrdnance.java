package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/**
 * Free-falling store (bomb, bomblet, beacon): keeps the bomber's speed, nose follows the velocity, may whistle once it
 * has fallen a few blocks, and {@link #detonate}s on the server at the first contact. Not saved with the world.
 */
public abstract class FallingOrdnance extends ThrowableProjectile {
    private static final double WHISTLE_DROP = 3.0;

    public final FlightDir flight = new FlightDir();
    private double startY = Double.NaN;
    private boolean whistled;

    protected FallingOrdnance(EntityType<? extends FallingOrdnance> type, Level level) {
        super(type, level);
    }

    /** Server: first contact with a block or an entity; the subclass discards itself. */
    protected abstract void detonate(HitResult result);

    /** Server-side age limit in ticks. */
    protected int maxAge() {
        return 600;
    }

    /** Volume of the falling whistle (entity-bound, heard by every client); 0 = silent. */
    protected float whistleVolume() {
        return 4.0f;
    }

    protected float whistlePitch() {
        return 0.95f + random.nextFloat() * 0.1f;
    }

    /** Client, every tick after the move. */
    protected void clientTick() {
        if (tickCount % 2 == 0) level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.25, getZ(), 0.0, 0.0, 0.0);
    }

    /** Server, every tick after the move (not after the age limit). */
    protected void serverTick() {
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
            clientTick();
            return;
        }
        if (Double.isNaN(startY)) startY = getY();
        float volume = whistleVolume();
        if (!whistled && volume > 0.0f && startY - getY() > WHISTLE_DROP && getDeltaMovement().y < 0.0) {
            whistled = true;
            // Entity-bound sound: it follows the store on every client.
            level().playSound(null, this, SkySounds.BOMB_WHISTLE.get(), SoundSource.NEUTRAL, volume, whistlePitch());
        }
        if (tickCount > maxAge()) {
            discard();
            return;
        }
        serverTick();
    }

    @Override
    protected void onHit(HitResult result) {
        if (level().isClientSide || isRemoved()) return;
        super.onHit(result);
        if (!isRemoved()) detonate(result);
    }
}
