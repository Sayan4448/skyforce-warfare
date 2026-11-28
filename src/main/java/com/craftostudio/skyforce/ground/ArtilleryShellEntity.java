package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.util.SkyExplosions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
    /** Default power ~6 (twice the tank shell's), following the shellPower server setting. */
    private static final float POWER_FACTOR = 2.0f, MAX_POWER = 12.0f;
    /** bomb_whistle.ogg lasts 2 s; at pitch 0.85 it lasts ~47 ticks and ends at the impact. */
    private static final float WHISTLE_PITCH = 0.85f;
    private static final int WHISTLE_TICKS = 47;
    /** bomb_whistle has no attenuation_distance (16 blocks): volume 4 widens its fade and send range to 64 blocks. */
    private static final float WHISTLE_VOLUME = 4.0f;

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

    /**
     * Server: finishes the flight at once. Entities in chunks outside the simulation distance are not ticked, so a long
     * shot would hang in the air there; the firing vehicle calls this when the shell stops moving. Chunks that are not
     * loaded are never loaded for this: the shell is dropped at their edge.
     */
    public void fastForward() {
        if (level().isClientSide || isRemoved()) {
            return;
        }
        Impact impact = predict(level(), position(), getDeltaMovement(), Math.max(0, maxAge() - tickCount), this, true);
        if (impact.onTerrain()) {
            Vec3 p = impact.pos();
            SkyExplosions.explode(level(), this, p.x, p.y, p.z, explosionPower());
        }
        discard();
    }

    /**
     * Where a shell fired from {@code start} at {@code velocity} first touches a block (entities ignored).
     *
     * @param pos       the impact point, or the last point reached
     * @param ticks     ticks of flight to that point
     * @param onTerrain true for a real block hit; false when the path left the known terrain (see {@link #predict})
     */
    public record Impact(Vec3 pos, int ticks, boolean onTerrain) {}

    /**
     * Steps the shell physics like {@link #tick}: gravity, then the move, then the next tick.
     * <p>
     * Over a chunk that is not loaded: with {@code stopAtUnloaded} the prediction ends there (onTerrain false); without
     * it, the rest of the path is flown over flat ground at the launch height (onTerrain false, an estimate).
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
            if (!blind && !level.hasChunkAt(BlockPos.containing(next))) {
                if (stopAtUnloaded) {
                    return new Impact(pos, t - 1, false);
                }
                blind = true;
            }
            if (blind) {
                if (v.y < 0.0 && next.y <= start.y) {
                    double k = (pos.y - start.y) / Math.max(1.0e-6, pos.y - next.y);
                    return new Impact(pos.lerp(next, Mth.clamp(k, 0.0, 1.0)), t, false);
                }
            } else {
                BlockHitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
                if (hit.getType() != HitResult.Type.MISS) {
                    return new Impact(hit.getLocation(), t, true);
                }
            }
            if (next.y < floor) {
                return new Impact(next, t, false);
            }
            pos = next;
        }
        return new Impact(pos, maxTicks, false);
    }
}
