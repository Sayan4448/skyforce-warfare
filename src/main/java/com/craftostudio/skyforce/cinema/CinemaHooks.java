package com.craftostudio.skyforce.cinema;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * V9 server-side entry points of the new cinematics. Gameplay modules call these; the cinema module owns the bodies
 * (it sends its own s2c message to the firing player only). All are safe no-ops when the owner is offline.
 * No message goes to a player standing in the danger zone: he must stay free to run.
 */
public final class CinemaHooks {
    /** Rough "too close to watch" distances around a launcher target and an alien landing zone. */
    private static final double LAUNCHER_DANGER = 64.0, ALIEN_DANGER = 40.0;

    /** A launcher fired: {@code type} is a LauncherOrdnance id, the ordnance comes down on the target after {@code hopTicks}. */
    public static void launcherFired(ServerPlayer shooter, Vec3 pad, Vec3 target, int type, int hopTicks) {
        if (shooter == null || pad == null || target == null || near(shooter, target, LAUNCHER_DANGER)) return;
        CinemaSceneMessage.send(shooter, CinemaSceneMessage.LAUNCHER, pad, target, type, hopTicks);
    }

    /** A nuclear bomb just detonated at {@code center} with blast radius {@code radius}. */
    public static void nukeDetonated(ServerLevel level, UUID owner, Vec3 center, float radius) {
        if (level == null || owner == null || center == null) return;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
        if (player == null || player.level() != level || near(player, center, radius * 1.5 + 16.0)) return;
        CinemaSceneMessage.send(player, CinemaSceneMessage.NUKE, center, center, 0, radius);
    }

    /** An alien invasion was called on {@code target}: the wormhole opens {@code wormhole}, mode is an AlienEntity MODE_*. */
    public static void alienInvasion(ServerPlayer caller, Vec3 target, Vec3 wormhole, int mode) {
        if (caller == null || target == null || wormhole == null || near(caller, target, ALIEN_DANGER)) return;
        CinemaSceneMessage.send(caller, CinemaSceneMessage.ALIENS, target, wormhole, mode, 0f);
    }

    private static boolean near(ServerPlayer player, Vec3 point, double distance) {
        return player.position().distanceToSqr(point) < distance * distance;
    }

    private CinemaHooks() {}
}
