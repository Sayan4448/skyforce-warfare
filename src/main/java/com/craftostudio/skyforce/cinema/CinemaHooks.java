package com.craftostudio.skyforce.cinema;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * V9 server-side entry points of the new cinematics. Gameplay modules call these; the cinema module owns the bodies
 * (it sends its own s2c message to the firing player only). All are safe no-ops when the owner is offline.
 */
public final class CinemaHooks {
    /** A launcher fired: {@code type} is a LauncherOrdnance id, the ordnance comes down on the target after {@code hopTicks}. */
    public static void launcherFired(ServerPlayer shooter, Vec3 pad, Vec3 target, int type, int hopTicks) {}

    /** A nuclear bomb just detonated at {@code center} with blast radius {@code radius}. */
    public static void nukeDetonated(ServerLevel level, UUID owner, Vec3 center, float radius) {}

    /** An alien invasion was called on {@code target}: the wormhole opens {@code wormhole}, mode is an AlienEntity MODE_*. */
    public static void alienInvasion(ServerPlayer caller, Vec3 target, Vec3 wormhole, int mode) {}

    private CinemaHooks() {}
}
