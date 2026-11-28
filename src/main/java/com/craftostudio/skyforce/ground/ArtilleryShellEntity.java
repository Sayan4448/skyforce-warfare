package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.util.FarEffects;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Howitzer shell: ballistic (no drag, strong gravity: ~200 blocks at 45° on flat ground, ~5.7 s of flight), long smoke trail, whistles
 * on the way down, big explosion. {@link #predict} steps exactly the same physics, for the HUD's range estimate.
 */
public class ArtilleryShellEntity extends ShellEntity {
    public static final double GRAVITY = 0.032;
    public static final float MUZZLE_SPEED = 2.5f;
    public static final int MAX_AGE = 600;
    /** IA's BulletEntity.tick discards a projectile whose speed² drops below this: a steep shell at its apex. */
    public static final double DISCARD_SPEED_SQR = 0.1;
    /** Default power ~6 (twice the tank shell's), following the shellPower server setting. */
    private static final float POWER_FACTOR = 2.0f, MAX_POWER = 12.0f;
    /** bomb_whistle.ogg lasts 2 s; at pitch 0.85 it lasts ~47 ticks and ends at the impact. */
    private static final float WHISTLE_PITCH = 0.85f;
    private static final int WHISTLE_TICKS = 47;
    /** bomb_whistle has no attenuation_distance (16 blocks): volume 4 widens its fade and send range to 64 blocks. */
    private static final float WHISTLE_VOLUME = 4.0f;

    /**
     * The gunner is usually 100-200 blocks from the impact, past the reach of the explosion's own feedback (explode
     * packet 64 blocks, SkyExplosions' particles 32, its sound 16 x volume): players up to here get a forced copy.
     */
    private static final double FAR_RANGE = 256.0, NEAR_PARTICLES = 32.0;
    /** big_explosion has a 96-block attenuation_distance: at SkyExplosions' volume (5 at power 6) it fades over 480. */
    private static final Holder<SoundEvent> FAR_EXPLOSION = FarEffects.fixedRange(SkySounds.BIG_EXPLOSION.getId(), (float) FAR_RANGE);

    /** Server: tick at which the whistle starts (-1 = not planned yet), and whether it played. */
    private int whistleAt = -1;
    private boolean whistled;

    public ArtilleryShellEntity(EntityType<? extends ArtilleryShellEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected double gravity() {
        return GRAVITY;
    }

    @Override
    protected int maxAge() {
        return MAX_AGE;
    }

    @Override
    protected float explosionPower() {
        return Mth.clamp(SkyConfig.SHELL_POWER.get().floatValue() * POWER_FACTOR, 0.0f, MAX_POWER);
    }

    // A shell frozen in a chunk outside the simulation distance would resume much later: drop it with the chunk.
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
        if (!level().isClientSide && !isRemoved()) {
            whistle();
        }
    }

    /** Client: dense smoke close by, plus long-lived puffs that stay visible from far away. */
    @Override
    protected void trail() {
        for (int i = 0; i < 4; i++) {
            double t = i / 4.0;
            level().addParticle(ParticleTypes.SMOKE,
                    Mth.lerp(t, xo, getX()), Mth.lerp(t, yo, getY()) + 0.15, Mth.lerp(t, zo, getZ()), 0.0, 0.01, 0.0);
        }
        for (int i = 0; i < 2; i++) {
            double t = i / 2.0;
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                    Mth.lerp(t, xo, getX()), Mth.lerp(t, yo, getY()) + 0.15, Mth.lerp(t, zo, getZ()),
                    (random.nextDouble() - 0.5) * 0.01, 0.008, (random.nextDouble() - 0.5) * 0.01);
        }
    }

    /** Server: once descending, plan the whistle to end at the predicted impact; it follows the shell on clients. */
    private void whistle() {
        if (whistled) {
            return;
        }
        if (whistleAt < 0) {
            if (getDeltaMovement().y >= 0.0) {
                return; // still climbing
            }
            Impact impact = predict(level(), position(), getDeltaMovement(), maxAge() - tickCount, this, true);
            whistleAt = tickCount + Math.max(0, impact.ticks() - WHISTLE_TICKS);
        }
        if (tickCount >= whistleAt) {
            whistled = true;
            level().playSound(null, this, SkySounds.BOMB_WHISTLE.get(), SoundSource.NEUTRAL, WHISTLE_VOLUME, WHISTLE_PITCH);
        }
    }

    /** Server: the explosion, plus a forced flash, smoke column and sound for the players too far for its own feedback. */
    @Override
    protected void detonate(double x, double y, double z) {
        super.detonate(x, y, z);
        float power = explosionPower();
        if (power <= 0.0f || !(level() instanceof ServerLevel server)) {
            return; // SkyExplosions skipped it
        }
        FarEffects.particles(server, ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0.0, 0.0, 0.0, 0.0, NEAR_PARTICLES, FAR_RANGE);
        FarEffects.particles(server, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 24 + (int) (power * 6),
                power * 0.35, power * 0.25, power * 0.35, 0.04, NEAR_PARTICLES, FAR_RANGE);
        // a smoke column that stays ~15 s and marks the impact for everyone, near or far (count 0: exact velocity)
        for (int i = 0; i < 4; i++) {
            FarEffects.particles(server, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE,
                    x + random.nextGaussian() * power * 0.2, y + 0.5, z + random.nextGaussian() * power * 0.2,
                    0, 0.0, 1.0, 0.0, 0.07, 0.0, FAR_RANGE);
        }
        // same volume as SkyExplosions' copy, which reaches 16 x volume blocks: this one covers the players beyond
        float volume = 2.0f + power * 0.5f;
        FarEffects.sound(server, FAR_EXPLOSION, SoundSource.BLOCKS, x, y, z, volume, 0.9f + random.nextFloat() * 0.2f,
                16.0 * volume, FAR_RANGE);
    }

    /**
     * Server: finishes the flight at once. Entities in chunks outside the simulation distance are not ticked, so a long
     * shot would hang in the air there; the firing vehicle calls this when the shell stops moving. Chunks that are not
     * loaded are never loaded for this: the flight stops at their edge, and the shell explodes only if every chunk its
     * blast can touch is loaded (an explosion reads blocks ~1.7 x power blocks around, and reading a block of a chunk
     * that is not loaded loads it on the server thread). Otherwise the shell is dropped.
     */
    public void fastForward() {
        if (level().isClientSide || isRemoved()) {
            return;
        }
        Impact impact = predict(level(), position(), getDeltaMovement(), Math.max(0, maxAge() - tickCount), this, true);
        if (impact.onTerrain()) {
            Vec3 p = impact.pos();
            int r = Mth.ceil(explosionPower() * 2.0f) + 2;
            int x = Mth.floor(p.x), z = Mth.floor(p.z);
            if (level().hasChunksAt(x - r, z - r, x + r, z + r)) {
                detonate(p.x, p.y, p.z);
            }
        }
        discard();
    }

    /**
     * Where a shell fired from {@code start} at {@code velocity} first touches a block (entities ignored).
     *
     * @param pos       the impact point, or the last point reached
     * @param ticks     ticks of flight to that point
     * @param onTerrain true for a real block hit; false when the path left the known terrain (see {@link #predict})
     * @param dropped   true when IA removes the shell in flight (too slow at the top of a near-vertical arc): no impact
     */
    public record Impact(Vec3 pos, int ticks, boolean onTerrain, boolean dropped) {}

    /**
     * Steps the shell physics like {@link #tick}: gravity, then the move, then IA's low-speed discard, then the next tick.
     * <p>
     * Over a chunk that is not loaded: with {@code stopAtUnloaded} the prediction ends there (onTerrain false); without
     * it, the rest of the path is flown over flat ground at the launch height (onTerrain false, an estimate). Every chunk
     * a step crosses is checked, so the server never reads (and loads) a block of an unloaded chunk.
     *
     * @param context entity used for block collision shapes (the shell or the firing vehicle)
     */
    public static Impact predict(Level level, Vec3 start, Vec3 velocity, int maxTicks, Entity context, boolean stopAtUnloaded) {
        Vec3 pos = start, v = velocity;
        boolean blind = false;
        double floor = level.getMinBuildHeight() - 16.0;
        for (int t = 1; t <= maxTicks; t++) {
            v = v.add(0.0, -GRAVITY, 0.0);
            Vec3 next = pos.add(v);
            if (!blind && !level.hasChunksAt(Mth.floor(Math.min(pos.x, next.x)), Mth.floor(Math.min(pos.z, next.z)),
                    Mth.floor(Math.max(pos.x, next.x)), Mth.floor(Math.max(pos.z, next.z)))) {
                if (stopAtUnloaded) {
                    return new Impact(pos, t - 1, false, false);
                }
                blind = true;
            }
            if (blind) {
                if (v.y < 0.0 && next.y <= start.y) {
                    double k = (pos.y - start.y) / Math.max(1.0e-6, pos.y - next.y);
                    return new Impact(pos.lerp(next, Mth.clamp(k, 0.0, 1.0)), t, false, false);
                }
            } else {
                BlockHitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
                if (hit.getType() != HitResult.Type.MISS) {
                    return new Impact(hit.getLocation(), t, true, false);
                }
            }
            if (v.lengthSqr() < DISCARD_SPEED_SQR) {
                return new Impact(next, t, false, true);
            }
            if (next.y < floor) {
                return new Impact(next, t, false, false);
            }
            pos = next;
        }
        return new Impact(pos, maxTicks, false, false);
    }
}
