package com.craftostudio.skyforce.util;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Shared explosion helper: honours the explosionsBreakBlocks config and adds big-boom feedback. Server side only. */
public final class SkyExplosions {
    /** Vanilla sends explosion packets within 64 blocks and particles within 32: farther viewers get these copies. */
    private static final double FAR_RANGE = 320.0;
    private static final double NEAR_PARTICLES = 32.0;
    private static final double NEAR_SOUND = 60.0;

    /** Cap of the scaled vanilla explosion power (its ray cost grows with it). */
    private static final float MAX_POWER = 40.0f;

    /** {@code power} is multiplied by SkyConfig.EXPLOSION_SCALE (V5) here, for every caller. */
    public static void explode(Level level, @Nullable Entity source, double x, double y, double z, float power) {
        if (level.isClientSide || power <= 0) return;
        power = Math.min(MAX_POWER, SkyConfig.scaled(power));
        Level.ExplosionInteraction mode = SkyConfig.EXPLOSIONS_BREAK_BLOCKS.get()
                ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE;
        level.explode(source, x, y, z, power, mode);
        float volume = 2.0f + power * 0.5f;
        float pitch = 0.9f + level.random.nextFloat() * 0.2f;
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0, 0, 0, 0);
            // V6: the client FX (fx.client.SkyFx) adds the smoke column, fireball and debris: vanilla smoke halved
            server.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 12 + (int) (power * 3),
                    power * 0.35, power * 0.25, power * 0.35, 0.04);
            server.sendParticles(ParticleTypes.FLAME, x, y + 0.3, z, 12 + (int) (power * 4),
                    power * 0.3, power * 0.2, power * 0.3, 0.06);
            // far viewers (pilots who fired from 100+ blocks): forced flash/smoke and a fixed-range boom
            FarEffects.particles(server, ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0, 0, 0, 0, NEAR_PARTICLES, FAR_RANGE);
            FarEffects.particles(server, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 12 + (int) (power * 3),
                    power * 0.35, power * 0.25, power * 0.35, 0.04, NEAR_PARTICLES, FAR_RANGE);
            FarEffects.sound(server, FarEffects.fixedRange(SkySounds.BIG_EXPLOSION.getId(), (float) FAR_RANGE),
                    SoundSource.BLOCKS, x, y, z, volume, pitch, NEAR_SOUND, FAR_RANGE);
        }
        level.playSound(null, x, y, z, SkySounds.BIG_EXPLOSION.get(), SoundSource.BLOCKS, volume, pitch);
    }

    private SkyExplosions() {}
}
