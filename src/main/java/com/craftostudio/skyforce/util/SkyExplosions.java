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
    public static void explode(Level level, @Nullable Entity source, double x, double y, double z, float power) {
        if (level.isClientSide || power <= 0) return;
        Level.ExplosionInteraction mode = SkyConfig.EXPLOSIONS_BREAK_BLOCKS.get()
                ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE;
        level.explode(source, x, y, z, power, mode);
        if (level instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.EXPLOSION_EMITTER, x, y, z, 1, 0, 0, 0, 0);
            server.sendParticles(ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 24 + (int) (power * 6),
                    power * 0.35, power * 0.25, power * 0.35, 0.04);
            server.sendParticles(ParticleTypes.FLAME, x, y + 0.3, z, 12 + (int) (power * 4),
                    power * 0.3, power * 0.2, power * 0.3, 0.06);
        }
        level.playSound(null, x, y, z, SkySounds.BIG_EXPLOSION.get(), SoundSource.BLOCKS,
                2.0f + power * 0.5f, 0.9f + level.random.nextFloat() * 0.2f);
    }

    private SkyExplosions() {}
}
