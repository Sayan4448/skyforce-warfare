package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.jet.Stealthy;
import com.craftostudio.skyforce.weapon.MissileEntity;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * Entities shown on the minimap, collected every few ticks into fixed arrays (no allocation per frame). Positions are
 * read live at render time, interpolated, so markers stay smooth between scans.
 */
final class MinimapMarkers {
    static final byte PASSIVE = 1, HOSTILE = 2, MISSILE = 3, PLAYER = 4, VEHICLE = 5;
    static final int MAX = 96;

    /** Mobs are listed only inside the map; players, vehicles... a bit beyond so they can sit on the rim. */
    private static final double MOB_RANGE = 1.1, FAR_RANGE = 2.5;
    /** Stealth vehicles stay off the map beyond this distance (unless locked, see the HUD). */
    private static final double STEALTH_RANGE = 48.0;

    static final Entity[] ENTITIES = new Entity[MAX];
    static final byte[] KINDS = new byte[MAX];
    static int count;

    static void scan(ClientLevel level, Player viewer, Entity anchor, int radius) {
        clear();
        double ax = anchor.getX(), az = anchor.getZ();
        double mobRange = radius * MOB_RANGE, farRange = radius * FAR_RANGE;
        for (Entity e : level.entitiesForRendering()) {
            if (e.getRootVehicle() == anchor) continue; // our vehicle and everyone aboard
            byte kind = classify(e, viewer);
            if (kind == 0) continue;
            double dx = e.getX() - ax, dz = e.getZ() - az, d2 = dx * dx + dz * dz;
            double range = kind <= MISSILE ? mobRange : farRange;
            if (d2 > range * range) continue;
            if (kind == VEHICLE && e instanceof Stealthy s && s.isStealthy() && d2 > STEALTH_RANGE * STEALTH_RANGE) continue;
            ENTITIES[count] = e;
            KINDS[count] = kind;
            if (++count >= MAX) break;
        }
    }

    static void clear() {
        for (int i = 0; i < count; i++) ENTITIES[i] = null; // no strong reference past a scan
        count = 0;
    }

    static boolean clampsToRim(byte kind) {
        return kind == PLAYER || kind == VEHICLE;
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
