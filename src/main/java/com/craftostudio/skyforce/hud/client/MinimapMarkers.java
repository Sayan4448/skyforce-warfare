package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.jet.Stealthy;
import com.craftostudio.skyforce.weapon.MissileEntity;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Entities shown on the minimap, collected every few ticks into fixed arrays (no allocation per frame). Positions are
 * read live at render time, interpolated, so markers stay smooth between scans.
 * <p>
 * The {@link #MAX} slots are filled by priority: missiles, players and vehicles first (whatever their place in the
 * client entity list), then the nearest mobs in what is left. Mobs buried under the surface (caves, deep water) are
 * skipped so they neither clutter the flight map nor use up the budget.
 */
final class MinimapMarkers {
    static final byte PASSIVE = 1, HOSTILE = 2, MISSILE = 3, PLAYER = 4, VEHICLE = 5;
    static final int MAX = 96;

    /** Mobs are listed only inside the map; missiles, players, vehicles... well beyond so they can sit on the rim. */
    private static final double MOB_RANGE = 1.1, FAR_RANGE = 2.5;
    /** Stealth vehicles stay off the map beyond this distance (unless locked, see the HUD). */
    private static final double STEALTH_RANGE = 48.0;
    /** A mob this far below the surface of its column (WORLD_SURFACE heightmap) is in a cave or deep water: hidden. */
    private static final int BURIED_DEPTH = 12;
    /** Under a ceiling (Nether) the heightmap is the roof: mobs are kept only this close to the vehicle's height. */
    private static final double CEILING_DY = 32.0;

    static final Entity[] ENTITIES = new Entity[MAX];
    static final byte[] KINDS = new byte[MAX];
    static int count;

    // Mob candidates of the current scan (the nearest MAX), merged after the priority kinds.
    private static final Entity[] MOB_ENTITIES = new Entity[MAX];
    private static final byte[] MOB_KINDS = new byte[MAX];
    private static final double[] MOB_D2 = new double[MAX];

    static void scan(ClientLevel level, Player viewer, Entity anchor, int radius) {
        clear();
        double ax = anchor.getX(), ay = anchor.getY(), az = anchor.getZ();
        double mobRange = radius * MOB_RANGE, farRange = radius * FAR_RANGE;
        double mobRange2 = mobRange * mobRange, farRange2 = farRange * farRange;
        boolean ceiling = level.dimensionType().hasCeiling();
        int mobs = 0, farthest = -1;
        for (Entity e : level.entitiesForRendering()) {
            if (e.getRootVehicle() == anchor) continue; // our vehicle and everyone aboard
            byte kind = classify(e, viewer);
            if (kind == 0) continue;
            double dx = e.getX() - ax, dz = e.getZ() - az, d2 = dx * dx + dz * dz;
            if (kind >= MISSILE) {
                // Priority kinds go straight into the shown list.
                if (d2 > farRange2) continue;
                if (kind == VEHICLE && e instanceof Stealthy s && s.isStealthy() && d2 > STEALTH_RANGE * STEALTH_RANGE) continue;
                if (count < MAX) {
                    ENTITIES[count] = e;
                    KINDS[count] = kind;
                    count++;
                }
                continue;
            }
            if (d2 > mobRange2 || buried(level, e, ay, ceiling)) continue;
            if (mobs < MAX) {
                MOB_ENTITIES[mobs] = e;
                MOB_KINDS[mobs] = kind;
                MOB_D2[mobs] = d2;
                if (++mobs == MAX) farthest = farthest(mobs);
            } else if (d2 < MOB_D2[farthest]) {
                // Buffer full: the nearer mob takes the farthest one's place.
                MOB_ENTITIES[farthest] = e;
                MOB_KINDS[farthest] = kind;
                MOB_D2[farthest] = d2;
                farthest = farthest(mobs);
            }
        }
        // Mobs fill what the priority kinds left, nearest first when they do not all fit.
        if (mobs > MAX - count) sortMobs(mobs);
        for (int i = 0; i < mobs && count < MAX; i++) {
            ENTITIES[count] = MOB_ENTITIES[i];
            KINDS[count] = MOB_KINDS[i];
            count++;
        }
        for (int i = 0; i < mobs; i++) MOB_ENTITIES[i] = null; // no strong reference past a scan
    }

    /** Cave mobs and fish deep under water stay off the flight map; under a ceiling, mobs far above or below too. */
    private static boolean buried(ClientLevel level, Entity e, double ay, boolean ceiling) {
        if (ceiling) return Math.abs(e.getY() - ay) > CEILING_DY;
        // Level#getHeight: first free block above the surface; min build height when the chunk is not loaded.
        int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, Mth.floor(e.getX()), Mth.floor(e.getZ()));
        return e.getY() < surface - BURIED_DEPTH;
    }

    private static int farthest(int n) {
        int best = 0;
        for (int i = 1; i < n; i++) {
            if (MOB_D2[i] > MOB_D2[best]) best = i;
        }
        return best;
    }

    /** Insertion sort of the mob buffer by distance (at most MAX entries, every few ticks). */
    private static void sortMobs(int n) {
        for (int i = 1; i < n; i++) {
            Entity e = MOB_ENTITIES[i];
            byte kind = MOB_KINDS[i];
            double d2 = MOB_D2[i];
            int j = i - 1;
            while (j >= 0 && MOB_D2[j] > d2) {
                MOB_ENTITIES[j + 1] = MOB_ENTITIES[j];
                MOB_KINDS[j + 1] = MOB_KINDS[j];
                MOB_D2[j + 1] = MOB_D2[j];
                j--;
            }
            MOB_ENTITIES[j + 1] = e;
            MOB_KINDS[j + 1] = kind;
            MOB_D2[j + 1] = d2;
        }
    }

    static void clear() {
        for (int i = 0; i < count; i++) ENTITIES[i] = null; // no strong reference past a scan
        count = 0;
    }

    /** Missiles, players and vehicles out of range stay pinned (dimmed) to the rim; mobs are simply not drawn. */
    static boolean clampsToRim(byte kind) {
        return kind >= MISSILE;
    }

    /** Marker kind, or 0 when the entity is not shown. */
    static byte classify(Entity e, Player viewer) {
        if (e.isRemoved() || !e.isAlive()) return 0;
        if (e instanceof VehicleEntity) return VEHICLE; // IA and SkyForce vehicles
        if (e instanceof MissileEntity) return MISSILE; // missiles in flight (TV missile included)
        if (e.getVehicle() != null && e.getRootVehicle() instanceof VehicleEntity) return 0; // shown by its vehicle
        if (e.isInvisibleTo(viewer)) return 0;
        if (e instanceof Player p) return p.isSpectator() ? 0 : PLAYER;
        if (e instanceof Enemy || e.getType().getCategory() == MobCategory.MONSTER) return HOSTILE;
        if (e instanceof Mob) return PASSIVE; // animals, villagers, golems, fish...
        return 0;
    }

    private MinimapMarkers() {}
}
