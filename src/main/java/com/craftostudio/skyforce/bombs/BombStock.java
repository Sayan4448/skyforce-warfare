package com.craftostudio.skyforce.bombs;

import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.InventoryVehicleEntity;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Server: keeps each bomb rack gunner's HUD up to date ({@link BombStockMessage}): checked every 10 ticks, sent when
 * the stock, the choice or the vehicle changed, and at least every 2 s. Several racks of one gunner share the same send.
 */
public final class BombStock {
    private static final int CHECK_EVERY = 10, REFRESH_EVERY = 40;

    private record Sent(int vehicleId, int hash, long tick) {}

    private static final Map<ServerPlayer, Sent> SENT = new WeakHashMap<>();

    /** Called every server tick by each normal bomb rack for its gunner. */
    public static void tick(InventoryVehicleEntity vehicle, ServerPlayer gunner) {
        long now = vehicle.level().getGameTime();
        if ((now + vehicle.getId()) % CHECK_EVERY != 0) return;
        send(vehicle, gunner, false);
    }

    /** Sends the stock if it changed (or {@code force}); at most once per tick per gunner. */
    public static void send(InventoryVehicleEntity vehicle, ServerPlayer gunner, boolean force) {
        long now = vehicle.level().getGameTime();
        int[] counts = stock(vehicle);
        int choice = BombChoice.stored(vehicle);
        int hash = 31 * Arrays.hashCode(counts) + choice;
        Sent last = SENT.get(gunner);
        if (last != null && last.tick == now) return;
        if (!force && last != null && last.vehicleId == vehicle.getId() && last.hash == hash && now - last.tick < REFRESH_EVERY) return;
        SENT.put(gunner, new Sent(vehicle.getId(), hash, now));
        NetworkHandler.sendToPlayer(new BombStockMessage(vehicle.getId(), choice, counts), gunner);
    }

    /** Counts per choice, all {@link BombChoice#UNLIMITED} for a creative pilot. */
    static int[] stock(InventoryVehicleEntity vehicle) {
        if (vehicle.isPilotCreative()) {
            int[] all = new int[BombChoice.COUNT];
            Arrays.fill(all, BombChoice.UNLIMITED);
            return all;
        }
        return BombChoice.count(vehicle);
    }

    private BombStock() {}
}
