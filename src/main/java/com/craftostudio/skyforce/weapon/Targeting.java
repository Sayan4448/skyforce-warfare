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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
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
 * The server keeps one continuous <b>track</b> per vehicle: the target the pilot's client is seeking or has locked.
 * The client re-sends its seek every {@link #SEEK_REFRESH} ticks and its lock every {@link #LOCK_REFRESH} ticks; each
 * message is checked server side (target valid, roughly ahead, in line of sight). A message that fails the check ends
 * the track; a gap longer than {@link #SEEK_GAP} ticks while the lock time is still running restarts it. A lock counts
 * only once the track has lasted the target's lock time (minus {@link #SLACK} ticks of network jitter) <i>and</i> was
 * validated again near the end of that time, so a seek sent once cannot be cashed in later, and a forged lock packet
 * cannot lock faster than a real client. A lock packet that arrives early (lag, slow server) is kept and counts when
 * that time is up, so the client's LOCK and the server agree. Stealthy targets ({@link Stealthy}) take twice as long.
 */
public final class Targeting {
    public static final double LOCK_RANGE = 220.0;
    public static final double LOCK_CONE_DEGREES = 20.0;
    /** Steady ticks on a target before the seeker locks; doubled against stealth. */
    public static final int LOCK_TICKS = 15;
    public static final int STEALTH_FACTOR = 2;
    /** Client resend periods (ticks) while seeking and while locked. */
    public static final int SEEK_REFRESH = 3, LOCK_REFRESH = 5;
    /** Server: loose cone around the nose a seek or lock message may claim (its view of the rotation lags). */
    public static final double SERVER_CONE_DEGREES = LOCK_CONE_DEGREES + 20.0;
    /** Blocks kept inside the tracking range (see {@link #lockRange}), and the shortest lock range whatever the view. */
    public static final double TRACK_MARGIN = 12.0, MIN_LOCK_RANGE = 24.0;

    private static final int SLACK = 4;          // network jitter between the seek and the lock packets
    private static final int SEEK_GAP = 8;       // longest silence while the lock time is running
    private static final int LOCK_GAP = 40;      // longest silence once it has run (lock refreshes)
    private static final int LOCK_TIMEOUT = 30;  // a lock not refreshed for this long is gone
    private static final int SIGHT_GRACE = 20;   // a locked target may hide behind terrain this long

    /** A server clock reading: game tick and real time, so a lagging server neither cheats nor penalises the pilot. */
    private record Stamp(long tick, long millis) {
        static Stamp now(Entity vehicle) {
            return new Stamp(vehicle.level().getGameTime(), Util.getMillis());
        }

        /** Time to {@code later} by the faster clock: the client counts its lock time in real time. */
        long until(Stamp later) {
            return Math.max(later.tick - tick, (later.millis - millis) / 50L);
        }

        /** Time to {@code later} by the slower clock: a paused or frozen server does not break a fair track. */
        long gapTo(Stamp later) {
            return Math.min(later.tick - tick, (later.millis - millis) / 50L);
        }
    }

    /** Server: the pilot's continuous track of one target. */
    private static final class Track {
        final int targetId;
        final UUID player;
        final int need;
        Stamp since;
        Stamp lastSeen;      // last validated message
        boolean locked;      // the client claims a lock
        long lockTick;       // game tick of the last lock message
        long sightTick;      // game tick the server last saw the target when asked for it

        Track(int targetId, UUID player, int need, Stamp now) {
            this.targetId = targetId;
            this.player = player;
            this.need = need;
            this.since = now;
            this.lastSeen = now;
            this.sightTick = now.tick;
        }

        boolean matches(int targetId, UUID player) {
            return this.targetId == targetId && this.player.equals(player);
        }

        /** A validated message: continue the track, or restart it after too long a silence. */
        void touch(Stamp now) {
            long allowed = since.until(lastSeen) >= need - SLACK ? LOCK_GAP : SEEK_GAP;
            if (lastSeen.gapTo(now) > allowed) {
                since = now;
                locked = false;
            }
            lastSeen = now;
        }

        /** Counts as locked: claimed, refreshed, lasted the lock time and validated near its end. */
        boolean ready(Stamp now) {
            return locked && now.tick - lockTick <= LOCK_TIMEOUT
                    && since.until(now) >= need - SLACK
                    && since.until(lastSeen) >= need - SLACK - SEEK_GAP;
        }
    }

    // Server thread only. Weak keys: unloaded vehicles drop their track.
    private static final Map<Entity, Track> TRACKS = new WeakHashMap<>();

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

    /**
     * No block between the vehicle and the target: {@link BlockGetter#clip}'s per-block test (collision shapes, fluids
     * ignored), except that a chunk that is not loaded counts as blocking. A server-side clip would otherwise load (or
     * generate) every chunk the segment crosses on the main thread (same rule as {@link RemoteAim}).
     */
    public static boolean hasLineOfSight(VehicleEntity vehicle, Entity target) {
        Level level = vehicle.level();
        Vec3 from = center(vehicle), to = center(target);
        ClipContext ctx = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, vehicle);
        return BlockGetter.traverseBlocks(from, to, ctx, (c, pos) -> {
            if (!level.hasChunkAt(pos)) return Boolean.FALSE;
            BlockState state = level.getBlockState(pos);
            BlockHitResult hit = level.clipWithInteractionOverride(from, to, pos, c.getBlockShape(state, level, pos), state);
            return hit != null ? Boolean.FALSE : null; // null: keep walking
        }, c -> Boolean.TRUE);
    }

    /**
     * How far, <b>horizontally</b>, a lock on this target can reach for a client that tracks {@code viewChunks} chunks
     * around it: the server only sends an entity within min(view distance, farthest tracking range of the entity and its
     * passengers), so a client cannot see, bracket or keep anything farther (V3 report: 128 blocks for monsters, 160 for
     * jets at view 10, never the full {@link #LOCK_RANGE}). {@link #TRACK_MARGIN} is kept so a lock does not start on a
     * target about to drop out of the client's world. The server's tracking test (ChunkMap.TrackedEntity#updatePlayer)
     * ignores height: compare this with the horizontal distance only, see {@link #inLockRange}.
     */
    public static double lockRange(Entity target, int viewChunks) {
        int tracking = target.getType().clientTrackingRange();
        for (Entity passenger : target.getIndirectPassengers()) {
            tracking = Math.max(tracking, passenger.getType().clientTrackingRange());
        }
        return Math.min(searchRange(viewChunks), clampRange(tracking * 16.0 - TRACK_MARGIN));
    }

    /**
     * The horizontal radius to look for lock candidates in, for a client tracking {@code viewChunks} chunks (any target
     * type). Vertically a candidate may be up to {@link #LOCK_RANGE} away.
     */
    public static double searchRange(int viewChunks) {
        return clampRange(viewChunks * 16.0 - TRACK_MARGIN);
    }

    /**
     * The target is within lock range of {@code from}: horizontally within {@link #lockRange} (what the client tracks,
     * height ignored as the server does) and within {@link #LOCK_RANGE} in 3D. {@code factor} scales both (hold range).
     */
    public static boolean inLockRange(Vec3 from, Entity target, int viewChunks, double factor) {
        Vec3 to = center(target).subtract(from);
        double horizontal = lockRange(target, viewChunks) * factor, full = LOCK_RANGE * factor;
        return to.x * to.x + to.z * to.z <= horizontal * horizontal && to.lengthSqr() <= full * full;
    }

    public static boolean inLockRange(Vec3 from, Entity target, int viewChunks) {
        return inLockRange(from, target, viewChunks, 1.0);
    }

    private static double clampRange(double range) {
        return Math.max(MIN_LOCK_RANGE, Math.min(LOCK_RANGE, range));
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

    /** Server: the loose check every seek and lock message must pass (valid, ahead within range, in sight). */
    public static boolean validClaim(VehicleEntity vehicle, Entity target, Player player) {
        if (!isTargetable(vehicle, target, player)) return false;
        double angle = angleTo(vehicle, target, LOCK_RANGE * 1.25);
        return !Double.isNaN(angle) && angle <= SERVER_CONE_DEGREES && hasLineOfSight(vehicle, target) && !inSmoke(vehicle, target);
    }

    /** Smoke bomb screen: a target inside a smoke zone, or seen through one, cannot be locked (both sides). */
    public static boolean inSmoke(Entity vehicle, Entity target) {
        Vec3 to = center(target);
        return com.craftostudio.skyforce.bombs.SmokeZones.blocksLock(vehicle.level(), to)
                || com.craftostudio.skyforce.bombs.SmokeZones.blocksSight(vehicle.level(), center(vehicle), to);
    }

    // ---- server track store ----

    /** The pilot's client lost its target (or left the missiles). */
    public static void clearLock(Entity vehicle) {
        TRACKS.remove(vehicle);
    }

    /**
     * A seek (start or refresh) from the pilot's client. {@code valid}: the target passed {@link #validClaim}. An invalid
     * claim on the tracked target ends the track: the seeker must start again.
     */
    public static void seek(Entity vehicle, Player player, Entity target, boolean valid) {
        Track track = TRACKS.get(vehicle);
        boolean same = track != null && track.matches(target.getId(), player.getUUID());
        if (!valid) {
            if (same) TRACKS.remove(vehicle);
            return;
        }
        Stamp now = Stamp.now(vehicle);
        if (same) {
            track.touch(now);
        } else {
            TRACKS.put(vehicle, new Track(target.getId(), player.getUUID(), lockTicks(target), now));
        }
    }

    /**
     * A lock or lock refresh from the pilot's client, whose target passed {@link #validClaim} (an invalid refresh is
     * simply ignored: the lock then times out). The lock is stored at once and counts once the track has lasted the
     * target's lock time ({@link #lockedTarget} checks it); without a track (lost seek packets, forged packet) one starts
     * now, so the lock still takes its full time.
     */
    public static void requestLock(Entity vehicle, Player player, Entity target) {
        Stamp now = Stamp.now(vehicle);
        Track track = TRACKS.get(vehicle);
        if (track == null || !track.matches(target.getId(), player.getUUID())) {
            track = new Track(target.getId(), player.getUUID(), lockTicks(target), now);
            TRACKS.put(vehicle, track);
        } else {
            track.touch(now);
        }
        track.locked = true;
        track.lockTick = now.tick;
    }

    /**
     * Server: the locked target to give a new missile fired by this gunner, re-validated (his own lock, fresh, past
     * its lock time, still aboard, target valid, roughly ahead, in sight now or a moment ago). Null = fly straight.
     */
    @Nullable
    public static Entity lockedTarget(VehicleEntity vehicle, Vector3f launchDirection, Player gunner) {
        Track track = TRACKS.get(vehicle);
        if (track == null || !track.player.equals(gunner.getUUID())) return null;
        Stamp now = Stamp.now(vehicle);
        Entity target = vehicle.level().getEntity(track.targetId);
        if (gunner.getVehicle() != vehicle || target == null || !isTargetable(vehicle, target, gunner)) {
            TRACKS.remove(vehicle);
            return null;
        }
        if (!track.ready(now)) return null; // kept: an early lock counts once its time is up
        Vec3 to = center(target).subtract(center(vehicle));
        double dist = to.length();
        if (dist > LOCK_RANGE * 1.4) return null;
        if (hasLineOfSight(vehicle, target)) {
            track.sightTick = now.tick;
        } else if (now.tick - track.sightTick > SIGHT_GRACE) {
            return null;
        }
        Vec3 dir = new Vec3(launchDirection.x(), launchDirection.y(), launchDirection.z());
        // Loose cone: the server only sees the pilot's rotation with some latency.
        return dist < 1.0e-3 || dir.dot(to) / dist > Math.cos(Math.toRadians(50.0)) ? target : null;
    }

    private Targeting() {}
}
