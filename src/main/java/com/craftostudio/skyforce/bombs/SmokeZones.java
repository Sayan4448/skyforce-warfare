package com.craftostudio.skyforce.bombs;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Active smoke screens (smoke bomb), on both sides: the server registers them when the bomb goes off, clients when
 * the visual message arrives (so they are known beyond entity tracking range). Public API for the weapon module:
 * <ul>
 * <li>{@link #blocksLock(Level, Vec3)}: the point (a target's centre) is inside a smoke screen: no lock on it;</li>
 * <li>{@link #blocksSight(Level, Vec3, Vec3)}: the segment (seeker to target) crosses a smoke screen.</li>
 * </ul>
 * Cheap: a handful of zones at most, expired ones are dropped on the way.
 */
public final class SmokeZones {
    /** How long a smoke screen lasts, in ticks. */
    public static final int SMOKE_TICKS = 400;
    /** A screen's sphere is centred this far above the impact, so it covers the dome drawn on the ground. */
    public static final double LIFT = 3.0;

    private record Zone(ResourceKey<Level> dimension, Vec3 center, double radius, long until) {}

    private static final List<Zone> SERVER = new ArrayList<>();
    private static final List<Zone> CLIENT = new ArrayList<>();

    /** True if {@code pos} is inside an active smoke screen of this level. */
    public static boolean blocksLock(Level level, Vec3 pos) {
        List<Zone> zones = zones(level);
        long now = level.getGameTime();
        synchronized (zones) {
            zones.removeIf(z -> z.until <= now);
            for (Zone z : zones) {
                if (z.dimension == level.dimension() && z.center.distanceToSqr(pos) <= z.radius * z.radius) return true;
            }
        }
        return false;
    }

    /** True if the segment {@code from} - {@code to} passes through an active smoke screen of this level. */
    public static boolean blocksSight(Level level, Vec3 from, Vec3 to) {
        List<Zone> zones = zones(level);
        long now = level.getGameTime();
        synchronized (zones) {
            zones.removeIf(z -> z.until <= now);
            Vec3 d = to.subtract(from);
            double len2 = d.lengthSqr();
            for (Zone z : zones) {
                if (z.dimension != level.dimension()) continue;
                double t = len2 < 1.0e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, z.center.subtract(from).dot(d) / len2));
                if (from.add(d.scale(t)).distanceToSqr(z.center) <= z.radius * z.radius) return true;
            }
        }
        return false;
    }

    /** Registers a smoke screen on the side of {@code level} for {@code ticks} ticks. */
    public static void add(Level level, Vec3 center, double radius, int ticks) {
        List<Zone> zones = zones(level);
        synchronized (zones) {
            zones.removeIf(z -> z.dimension == level.dimension() && z.center.distanceToSqr(center) < 0.01);
            zones.add(new Zone(level.dimension(), center, radius, level.getGameTime() + ticks));
        }
    }

    /** Client: forgets everything (world change). */
    public static void clientClear() {
        synchronized (CLIENT) {
            CLIENT.clear();
        }
    }

    private static List<Zone> zones(Level level) {
        return level.isClientSide ? CLIENT : SERVER;
    }

    private SmokeZones() {}
}
