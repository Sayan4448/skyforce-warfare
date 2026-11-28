package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.jet.Stealthy;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.Util;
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
 * Lock timing is enforced on both sides: the client announces each new candidate (seek), and a lock on it counts on
 * the server only once {@link #lockTicks} have passed since that seek (minus a little network slack). A lock packet
 * that arrives early (lag, slow server) is kept and becomes valid when that time is up, so the client's LOCK and the
 * server agree. A seek is only good for a lock that follows it within the lock time plus {@link #SEEK_MAX_LAG}: an
 * older one restarts the timer, so a seek sent once cannot be cashed in later. Stealthy targets ({@link Stealthy})
 * take twice as long.
 */
public final class Targeting {
    public static final double LOCK_RANGE = 160.0;
    public static final double LOCK_CONE_DEGREES = 12.0;
    /** Steady ticks on a target before the seeker locks; doubled against stealth. */
    public static final int LOCK_TICKS = 20;
    public static final int STEALTH_FACTOR = 2;

    private static final int LOCK_TIMEOUT = 40;  // the pilot's client refreshes its lock every 20 ticks
    private static final int SIGHT_GRACE = 20;   // a locked target may hide behind terrain this long
    private static final int SEEK_SLACK = 6;     // network jitter between the seek and the lock packets
    private static final int SEEK_MAX_LAG = 30;  // a lock may trail its seek's lock time by one client refresh + jitter

    /**
     * time = last refresh by the pilot's client, seen = last time the server saw the target. The lock counts once its
     * seek is {@code need - SEEK_SLACK} ticks old.
     */
    private record Lock(int targetId, UUID player, long time, long seen, Seek seek, int need) {
        boolean ready(long now) {
            return seek.age(now) >= need - SEEK_SLACK;
        }

        Lock refreshed(long now) {
            return new Lock(targetId, player, now, now, seek, need);
        }

        Lock seenAt(long now) {
            return new Lock(targetId, player, time, now, seek, need);
        }
    }

    /** The candidate the pilot's client started locking on, and when the server heard of it (game tick and real time). */
    private record Seek(int targetId, UUID player, long tick, long millis) {
        /**
         * Age in ticks by the faster of the two server clocks: the pilot's client counts its lock time in real time, so
         * a server below 20 TPS must not hold back a lock it has earned. Neither clock is in the client's hands.
         */
        long age(long now) {
            return Math.max(now - tick, (Util.getMillis() - millis) / 50L);
        }

        /** Age by the slower clock, so a paused or lagging server does not expire a fair seek. */
        long minAge(long now) {
            return Math.min(now - tick, (Util.getMillis() - millis) / 50L);
        }

        boolean matches(int targetId, UUID player) {
            return this.targetId == targetId && this.player.equals(player);
        }
    }

    // Server thread only. Weak keys: unloaded vehicles drop their lock.
    private static final Map<Entity, Lock> LOCKS = new WeakHashMap<>();
    private static final Map<Entity, Seek> SEEKS = new WeakHashMap<>();

    /** The target, or the vehicle it rides, is stealthy. */
    public static boolean isStealthy(Entity target) {
        // every JetEntity implements Stealthy; only types flagged stealthy (Corbeau) count
        return (target instanceof Stealthy s && s.isStealthy()) || Stealthy.appliesTo(target);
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

    /** Lock and seek both gone (the pilot's client lost its target). */
    public static void clearLock(Entity vehicle) {
        LOCKS.remove(vehicle);
        SEEKS.remove(vehicle);
    }

    /** The pilot's client started locking on this (valid) candidate: start the server's clock. */
    public static void startSeek(Entity vehicle, Player player, int targetId) {
        SEEKS.put(vehicle, new Seek(targetId, player.getUUID(), vehicle.level().getGameTime(), Util.getMillis()));
    }

    /**
     * A lock or a lock refresh from the pilot's client. The caller has checked that the target is valid, in the cone
     * and in sight.
     * <ul>
     * <li>A refresh of this player's lock on this target keeps it (and its timing).</li>
     * <li>A new lock needs this player's seek on this target. It is stored at once and counts once the seek has lasted
     * the target's lock time ({@link #lockedTarget} checks it), so an early packet waits instead of being dropped.</li>
     * <li>Without such a seek, or with one too old for this lock, the timer starts now: the client's next refresh
     * (every 20 ticks) asks again, and the lock counts once that new seek has lasted the lock time.</li>
     * </ul>
     */
    public static void requestLock(Entity vehicle, Player player, Entity target) {
        long now = vehicle.level().getGameTime();
        int id = target.getId();
        UUID uuid = player.getUUID();
        Lock lock = LOCKS.get(vehicle);
        if (lock != null && lock.targetId() == id && lock.player().equals(uuid)) {
            LOCKS.put(vehicle, lock.refreshed(now));
            return;
        }
        int need = lockTicks(target);
        Seek seek = SEEKS.get(vehicle);
        if (seek == null || !seek.matches(id, uuid) || seek.minAge(now) > need + SEEK_MAX_LAG) {
            startSeek(vehicle, player, id);
            return;
        }
        LOCKS.put(vehicle, new Lock(id, uuid, now, now, seek, need));
    }

    /**
     * Server: the locked target to give a new missile fired by this gunner, re-validated (his own lock, fresh, past
     * its lock time, still aboard, target valid, roughly ahead, in sight now or a moment ago).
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
        if (!lock.ready(now)) return null; // kept: it counts once its seek has lasted the lock time
        Vec3 to = center(target).subtract(center(vehicle));
        double dist = to.length();
        if (dist > LOCK_RANGE * 1.4) return null;
        if (hasLineOfSight(vehicle, target)) {
            LOCKS.put(vehicle, lock.seenAt(now));
        } else if (now - lock.seen() > SIGHT_GRACE) {
            return null;
        }
        Vec3 dir = new Vec3(launchDirection.x(), launchDirection.y(), launchDirection.z());
        // Loose cone: the server only sees the pilot's rotation with some latency.
        return dist < 1.0e-3 || dir.dot(to) / dist > Math.cos(Math.toRadians(50.0)) ? target : null;
    }

    private Targeting() {}
}
