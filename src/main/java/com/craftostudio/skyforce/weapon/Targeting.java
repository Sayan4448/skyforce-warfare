package com.craftostudio.skyforce.weapon;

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

/** Missile targeting rules shared by the client lock-on and the server, plus the server-side lock store. */
public final class Targeting {
    public static final double LOCK_RANGE = 160.0;
    public static final double LOCK_CONE_DEGREES = 12.0;

    private static final int LOCK_TIMEOUT = 40; // the pilot's client refreshes its lock every 20 ticks

    private record Lock(int targetId, UUID player, long time) {}

    // Server thread only. Weak keys: unloaded vehicles drop their lock.
    private static final Map<Entity, Lock> LOCKS = new WeakHashMap<>();

    /** Mobs, players and vehicles; never the shooter's own vehicle or crew. Riders are targeted through their vehicle. */
    public static boolean isTargetable(Entity shooterVehicle, Entity e) {
        if (!e.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
        if (e.getRootVehicle() == shooterVehicle.getRootVehicle()) return false;
        if (e instanceof VehicleEntity) return true;
        return e instanceof LivingEntity && !(e.getVehicle() instanceof VehicleEntity);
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

    public static void setLock(Entity vehicle, Player player, int targetId) {
        LOCKS.put(vehicle, new Lock(targetId, player.getUUID(), vehicle.level().getGameTime()));
    }

    public static void clearLock(Entity vehicle) {
        LOCKS.remove(vehicle);
    }

    /** Server: the locked target to give a new missile, re-validated (still aboard, alive, roughly ahead). */
    @Nullable
    public static Entity lockedTarget(VehicleEntity vehicle, Vector3f launchDirection) {
        Lock lock = LOCKS.get(vehicle);
        if (lock == null) return null;
        boolean ownerAboard = vehicle.getPassengers().stream().anyMatch(p -> p.getUUID().equals(lock.player()));
        Entity target = vehicle.level().getEntity(lock.targetId());
        boolean fresh = vehicle.level().getGameTime() - lock.time() <= LOCK_TIMEOUT;
        if (!fresh || !ownerAboard || target == null || !isTargetable(vehicle, target)) {
            LOCKS.remove(vehicle);
            return null;
        }
        Vec3 to = center(target).subtract(center(vehicle));
        double dist = to.length();
        if (dist > LOCK_RANGE * 1.4) return null;
        Vec3 dir = new Vec3(launchDirection.x(), launchDirection.y(), launchDirection.z());
        // Loose cone: the server only sees the pilot's rotation with some latency.
        return dist < 1.0e-3 || dir.dot(to) / dist > Math.cos(Math.toRadians(50.0)) ? target : null;
    }

    private Targeting() {}
}
