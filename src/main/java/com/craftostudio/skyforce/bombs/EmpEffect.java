package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.EngineVehicle;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * EMP state of vehicles: engines and weapons down for a while. Works on both sides:
 * the server keeps the end time in the vehicle's persistent data (saved), clients learn it from {@link EmpMessage}.
 * <p>
 * Public API for the other modules: {@link #isDisabled(Entity)} (weapons must refuse to fire, engines give no thrust) and
 * {@link #ticksLeft(Entity)} (HUDs). Any entity can be passed: a passenger is resolved to its root vehicle.
 * <p>
 * Enforced here without touching the vehicles: every tick (server, and on each client after the level tick) the
 * engine power of an EMP'd {@link EngineVehicle} is forced to 0, which removes the thrust of the jets, IA planes and
 * ground vehicles. Rotor lift and weapon fire need the vehicle / weapon code to check {@link #isDisabled}.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EmpEffect {
    /** Default duration, 10 s. */
    public static final int DURATION = 200;
    private static final String TAG = "skyforce_emp_until";

    /** Server: EMP'd vehicles still running (weak: unloaded vehicles drop out). */
    private static final Map<Entity, Boolean> SERVER_ACTIVE = new WeakHashMap<>();
    /** Client: entity id -> client game time when the EMP ends. */
    private static final Map<Integer, Long> CLIENT = new ConcurrentHashMap<>();

    /** True while this vehicle (or the vehicle carrying this entity) is EMP'd. Both sides. */
    public static boolean isDisabled(@Nullable Entity entity) {
        return ticksLeft(entity) > 0;
    }

    /** Ticks left on the EMP of this vehicle (or of the vehicle carrying this entity), 0 when none. Both sides. */
    public static int ticksLeft(@Nullable Entity entity) {
        if (entity == null) return 0;
        Entity v = entity.getRootVehicle();
        long now = v.level().getGameTime();
        long until;
        if (v.level().isClientSide) {
            Long end = CLIENT.get(v.getId());
            until = end == null ? 0L : end;
        } else {
            until = v.getPersistentData().getLong(TAG);
        }
        return until > now ? (int) Math.min(Integer.MAX_VALUE, until - now) : 0;
    }

    /** Server: EMPs a vehicle for {@code ticks} (an EMP never shortens a running one) and tells the clients. */
    static void apply(ServerLevel level, VehicleEntity vehicle, int ticks) {
        long until = level.getGameTime() + ticks;
        if (vehicle.getPersistentData().getLong(TAG) >= until) return;
        vehicle.getPersistentData().putLong(TAG, until);
        SERVER_ACTIVE.put(vehicle, Boolean.TRUE);
        killEngine(vehicle);
        EmpMessage message = new EmpMessage(vehicle.getId(), ticks);
        NetworkHandler.sendToTrackingPlayers(message, vehicle);
        // passengers track their vehicle, but a pilot who just boarded may not be in the tracker list yet
        for (Entity passenger : vehicle.getIndirectPassengers()) {
            if (passenger instanceof ServerPlayer player) NetworkHandler.sendToPlayer(message, player);
        }
    }

    /** Client (from {@link EmpMessage}): this entity is EMP'd until {@code until} (client game time). */
    public static void clientSet(int entityId, long until) {
        CLIENT.put(entityId, until);
    }

    /** Client: forgets everything (world change). */
    public static void clientClear() {
        CLIENT.clear();
    }

    /** Client: ids currently known as EMP'd (the client enforcer zeroes their engines after each level tick). */
    public static Map<Integer, Long> clientEntries() {
        return CLIENT;
    }

    /** Both sides: no thrust this tick (engine power read by the vehicle physics on its next tick). */
    public static void killEngine(Entity vehicle) {
        if (vehicle instanceof EngineVehicle engine) {
            engine.enginePower.update(0.0f);
            engine.enginePower.decay(0.0f, 1.0f);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.level.isClientSide || SERVER_ACTIVE.isEmpty()) return;
        Iterator<Entity> it = SERVER_ACTIVE.keySet().iterator();
        while (it.hasNext()) {
            Entity v = it.next();
            if (v.level() != event.level) continue;
            if (v.isRemoved() || !isDisabled(v)) {
                it.remove();
                continue;
            }
            killEngine(v);
        }
    }

    private EmpEffect() {}
}
