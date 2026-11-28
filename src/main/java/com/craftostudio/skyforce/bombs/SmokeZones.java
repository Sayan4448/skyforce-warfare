package com.craftostudio.skyforce.bombs;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Active smoke screens (smoke bomb), on both sides: the server registers them when the bomb goes off, clients when
 * the visual message arrives (so they are known beyond entity tracking range). Public API for the weapon module:
 * <ul>
 * <li>{@link #blocksLock(Level, Vec3)}: the point (a target's centre) is inside a smoke screen: no lock on it;</li>
 * <li>{@link #blocksSight(Level, Vec3, Vec3)}: the segment (seeker to target) crosses a smoke screen.</li>
 * </ul>
 * Zones are kept per level object (weak keys), so they never outlive their world: a new singleplayer world, a
 * restarted server or a dimension change starts clean, and a zone's end time is always that level's game time.
 * Cheap: a handful of zones at most, expired ones are dropped on every call. Thread-safe (integrated server and
 * client threads share the map).
 */
public final class SmokeZones {
    /** How long a smoke screen lasts, in ticks. */
    public static final int SMOKE_TICKS = 400;
    /** A screen's sphere is centred this far above the impact, so it covers the dome drawn on the ground. */
    public static final double LIFT = 3.0;

    private record Zone(Vec3 center, double radius, long until) {}

    private static final Map<Level, List<Zone>> ZONES = new WeakHashMap<>();

    /** True if {@code pos} is inside an active smoke screen of this level. */
    public static boolean blocksLock(Level level, Vec3 pos) {
        synchronized (ZONES) {
            List<Zone> zones = live(level);
            if (zones == null) return false;
            for (Zone z : zones) {
                if (z.center.distanceToSqr(pos) <= z.radius * z.radius) return true;
            }
        }
        return false;
    }

    /** True if the segment {@code from} - {@code to} passes through an active smoke screen of this level. */
    public static boolean blocksSight(Level level, Vec3 from, Vec3 to) {
        synchronized (ZONES) {
            List<Zone> zones = live(level);
            if (zones == null) return false;
            Vec3 d = to.subtract(from);
            double len2 = d.lengthSqr();
            for (Zone z : zones) {
                double t = len2 < 1.0e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, z.center.subtract(from).dot(d) / len2));
                if (from.add(d.scale(t)).distanceToSqr(z.center) <= z.radius * z.radius) return true;
            }
        }
        return false;
    }

    /** Registers a smoke screen on the side of {@code level} for {@code ticks} ticks. */
    public static void add(Level level, Vec3 center, double radius, int ticks) {
        long now = level.getGameTime();
        synchronized (ZONES) {
            List<Zone> zones = ZONES.computeIfAbsent(level, l -> new ArrayList<>());
            zones.removeIf(z -> z.until <= now || z.center.distanceToSqr(center) < 0.01);
            zones.add(new Zone(center, radius, now + ticks));
        }
    }

    /** Client: forgets every client-side zone (world change). */
    public static void clientClear() {
        synchronized (ZONES) {
            ZONES.keySet().removeIf(level -> level.isClientSide);
        }
    }

    /** The level's zones still active, or null when none (expired ones are dropped). Caller holds the lock. */
    private static List<Zone> live(Level level) {
        List<Zone> zones = ZONES.get(level);
        if (zones == null) return null;
        long now = level.getGameTime();
        zones.removeIf(z -> z.until <= now);
        if (zones.isEmpty()) {
            ZONES.remove(level);
            return null;
        }
        return zones;
    }

    private SmokeZones() {}
}
