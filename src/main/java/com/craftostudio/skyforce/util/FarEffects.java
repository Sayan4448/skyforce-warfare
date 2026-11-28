package com.craftostudio.skyforce.util;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Server: effects seen and heard farther than vanilla sends them. {@code ServerLevel.sendParticles} only reaches players
 * within 32 blocks (and clients drop unforced particles past 32 blocks), a variable-range sound only 16 x volume blocks.
 */
public final class FarEffects {
    /**
     * A copy of a registered sound event with a fixed send range. It keeps the id, so the client still plays the
     * sounds.json entry; it fades over max(volume, 1) x that entry's attenuation_distance.
     */
    public static Holder<SoundEvent> fixedRange(ResourceLocation id, float range) {
        return Holder.direct(SoundEvent.createFixedRangeEvent(id, range));
    }

    /** Forced particles (drawn at any distance) for every player of the level farther than minRange (0: no minimum) and within maxRange. */
    public static void particles(ServerLevel level, ParticleOptions type, double x, double y, double z, int count,
                          double dx, double dy, double dz, double speed, double minRange, double maxRange) {
        double min2 = minRange * minRange, max2 = maxRange * maxRange;
        for (ServerPlayer player : level.players()) {
            double d2 = player.distanceToSqr(x, y, z);
            if ((minRange <= 0.0 || d2 > min2) && d2 <= max2) {
                level.sendParticles(player, type, true, x, y, z, count, dx, dy, dz, speed);
            }
        }
    }

    /** A sound for every player of the level farther than minRange and within maxRange (players nearer get it otherwise). */
    public static void sound(ServerLevel level, Holder<SoundEvent> sound, SoundSource source, double x, double y, double z,
                      float volume, float pitch, double minRange, double maxRange) {
        double min2 = minRange * minRange, max2 = maxRange * maxRange;
        long seed = level.getRandom().nextLong();
        for (ServerPlayer player : level.players()) {
            double d2 = player.distanceToSqr(x, y, z);
            if ((minRange <= 0.0 || d2 > min2) && d2 <= max2) {
                player.connection.send(new ClientboundSoundPacket(sound, source, x, y, z, volume, pitch, seed));
            }
        }
    }

    private FarEffects() {}
}
