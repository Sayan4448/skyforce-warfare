package com.craftostudio.skyforce.bombs;

import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;

/**
 * V9: what a big blast (nuke, titan, thermobaric, large space blasts) does to the players around it, by distance:
 * slowness and mining fatigue (server), and a {@link BlastShockMessage} for the white screen, blurred view and ringing
 * ears (client, {@code blastEffects} option). PvP rules as for the damage: only players the owner may harm, and himself.
 */
public final class BlastShock {
    /**
     * Call once, after the blast passed its protection veto.
     * @param range blocks at which nothing is felt any more
     * @param power 0..1 strength at the centre
     */
    public static void apply(ServerLevel level, Vec3 center, ServerPlayer owner, double range, float power) {
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !BombRules.mayAffect(owner, player)) continue;
            double d = player.position().distanceTo(center);
            if (d >= range) continue;
            float f = Math.min(1.0f, power) * (float) (1.0 - d / range);
            if (f < 0.05f) continue;
            if (!player.isCreative()) { // creative players only get the screen and sound effects
                int ticks = 40 + Math.round(260.0f * f);
                int amplifier = f > 0.6f ? 2 : f > 0.3f ? 1 : 0;
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, amplifier, false, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, ticks, amplifier, false, false, true));
            }
            NetworkHandler.sendToPlayer(new BlastShockMessage(f), player);
        }
    }

    private BlastShock() {}
}
