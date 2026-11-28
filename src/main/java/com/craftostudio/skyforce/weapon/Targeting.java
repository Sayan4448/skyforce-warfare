package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.jet.Stealthy;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Missile targeting rules shared by the client lock-on and the server, plus the server-side lock store.
 * <p>
 * Lock timing is enforced on both sides: the client announces each new candidate (seek), and the server accepts the
 * lock for it only once {@link #lockTicks} have passed since that seek (minus a little network slack). Stealthy
 * targets ({@link Stealthy}) take twice as long.
 */
public final class Targeting {
    public static final double LOCK_RANGE = 160.0;
    public static final double LOCK_CONE_DEGREES = 12.0;
    /** Steady ticks on a target before the seeker locks; doubled against stealth. */
    public static final int LOCK_TICKS = 20;
    public static final int STEALTH_FACTOR = 2;

    private static final int LOCK_TIMEOUT = 40; // the pilot's client refreshes its lock every 20 ticks
    private static final int SIGHT_GRACE = 20;  // a locked target may hide behind terrain this long
    private static final int SEEK_SLACK = 6;    // network jitter between the seek and the lock packets

    /** time = last refresh by the pilot's client, seen = last time the server saw the target. */
    private record Lock(int targetId, UUID player, long time, long seen) {}

    /** The candidate the pilot's client started locking on, and when the server heard of it. */
    private record Seek(int targetId, UUID player, long since) {}

    // Server thread only. Weak keys: unloaded vehicles drop their lock.
    private static final Map<Entity, Lock> LOCKS = new WeakHashMap<>();
    private static final Map<Entity, Seek> SEEKS = new WeakHashMap<>();

    /** The target, or the vehicle it rides, is stealthy. */
    public static boolean isStealthy(Entity target) {
        return target instanceof Stealthy || target.getRootVehicle() instanceof Stealthy;
    }

    /** Ticks a seeker (or radar) must hold this target before it locks. */
    public static int lockTicks(Entity target) {
        return isStealthy(target) ? LOCK_TICKS * STEALTH_FACTOR : LOCK_TICKS;
    }

    /**
     * Mobs, players and vehicles; never the shooter's own vehicle or crew. Riders are targeted through their vehicle.
     * Players the shooter may not harm (server PvP off, same team), and vehicles carrying them, are not targets.
     */
    public static boolean isTargetable(Entity shooterVehicle, Entity e, Player shooter) {
        if (!e.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
        if (e.getRootVehicle() == shooterVehicle.getRootVehicle()) return false;
        if (!(e instanceof VehicleEntity) && !(e instanceof LivingEntity && !(e.getVehicle() instanceof VehicleEntity))) return false;
        return WeaponRules.mayHarm(shooter, e);
    }

    public static Vec3 center(Entity e) {
        return e.getBoundingBox().getCenter();
    }

    /** Angle in degrees between the vehicle nose and the target, or NaN if farther than maxDistance. */
    public static double angleTo(VehicleEntity vehicle, Entity target, double maxDistance) {
        Vec3 to = center(target).subtract(center(vehicle));
        double dist = to.length();
        if (dist > maxDistance || dist < 1.0e-3) return Double.NaN;
        Vec3 fwd = vehicle.toVec3d(vehicle.getForwardDirection()).normalize();
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, fwd.dot(to) / dist))));
    }

    public static boolean hasLineOfSight(VehicleEntity vehicle, Entity target) {
        return vehicle.level().clip(new ClipContext(center(vehicle), center(target),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle)).getType() == HitResult.Type.MISS;
    }

    /** True if the player is the gunner of at least one missile launcher of this vehicle. */
    public static boolean hasMissileLauncher(InventoryVehicleEntity vehicle, Player player) {
        for (List<Weapon> list : vehicle.getWeapons().values()) {
            for (Weapon w : list) {
                if (w instanceof MissileLauncher && vehicle.getGunner(w.getGunnerOffset()) == player) return true;
            }
        }
        return false;
    }

    // ---- server lock store ----

    /** The caller has checked that the target is valid and in sight. */
    public static void setLock(Entity vehicle, Player player, int targetId) {
        long now = vehicle.level().getGameTime();
        LOCKS.put(vehicle, new Lock(targetId, player.getUUID(), now, now));
    }

    /** Lock and seek both gone (the pilot's client lost its target). */
    public static void clearLock(Entity vehicle) {
        LOCKS.remove(vehicle);
        SEEKS.remove(vehicle);
    }

    /** The pilot's client started locking on this (valid) candidate: start the server's clock. */
    public static void startSeek(Entity vehicle, Player player, int targetId) {
        SEEKS.put(vehicle, new Seek(targetId, player.getUUID(), vehicle.level().getGameTime()));
    }

    /** This player already holds a lock on this target (a refresh, not a new lock). */
    public static boolean holdsLock(Entity vehicle, Player player, int targetId) {
        Lock lock = LOCKS.get(vehicle);
        return lock != null && lock.targetId() == targetId && lock.player().equals(player.getUUID());
    }

    /** The player's seek on this target has lasted the target's lock time. */
    public static boolean seekDone(Entity vehicle, Player player, Entity target) {
        Seek seek = SEEKS.get(vehicle);
        if (seek == null || seek.targetId() != target.getId() || !seek.player().equals(player.getUUID())) return false;
        long elapsed = vehicle.level().getGameTime() - seek.since();
        return elapsed >= lockTicks(target) - SEEK_SLACK;
    }

    /**
     * Server: the locked target to give a new missile fired by this gunner, re-validated (his own lock, fresh, still
     * aboard, target valid, roughly ahead, in sight now or a moment ago).
     */
    @Nullable
    public static Entity lockedTarget(VehicleEntity vehicle, Vector3f launchDirection, Player gunner) {
        Lock lock = LOCKS.get(vehicle);
        if (lock == null || !lock.player().equals(gunner.getUUID())) return null;
        long now = vehicle.level().getGameTime();
        Entity target = vehicle.level().getEntity(lock.targetId());
        boolean fresh = now - lock.time() <= LOCK_TIMEOUT;
        if (!fresh || gunner.getVehicle() != vehicle || target == null || !isTargetable(vehicle, target, gunner)) {
            LOCKS.remove(vehicle);
            return null;
        }
        Vec3 to = center(target).subtract(center(vehicle));
        double dist = to.length();
        if (dist > LOCK_RANGE * 1.4) return null;
        if (hasLineOfSight(vehicle, target)) {
            LOCKS.put(vehicle, new Lock(lock.targetId(), lock.player(), lock.time(), now));
        } else if (now - lock.seen() > SIGHT_GRACE) {
            return null;
        }
        Vec3 dir = new Vec3(launchDirection.x(), launchDirection.y(), launchDirection.z());
        // Loose cone: the server only sees the pilot's rotation with some latency.
        return dist < 1.0e-3 || dir.dot(to) / dist > Math.cos(Math.toRadians(50.0)) ? target : null;
    }

    private Targeting() {}
}
