package com.craftostudio.skyforce.bombs.client;

import com.craftostudio.skyforce.bombs.BombChoice;
import com.craftostudio.skyforce.bombs.BombVisualMessage;
import com.craftostudio.skyforce.bombs.EmpEffect;
import net.minecraft.client.Minecraft;

import java.util.Arrays;

/**
 * Client: what the server told us about bombs. The local gunner's bomb stock and choice ({@code BombStockMessage}),
 * EMP'd vehicles ({@code EmpMessage}) and bomb visuals ({@code BombVisualMessage}). Main thread only.
 */
public final class BombClientState {
    private static int vehicleId = -1;
    private static int choice = BombChoice.NORMAL;
    private static final int[] COUNTS = new int[BombChoice.COUNT];

    public static void onStock(int vehicle, int selected, int[] counts) {
        vehicleId = vehicle;
        choice = BombChoice.valid(selected) ? selected : BombChoice.NORMAL;
        Arrays.fill(COUNTS, 0);
        System.arraycopy(counts, 0, COUNTS, 0, Math.min(counts.length, COUNTS.length));
    }

    public static void onEmp(int entityId, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        EmpEffect.clientSet(entityId, mc.level.getGameTime() + ticks);
    }

    public static void onVisual(BombVisualMessage message) {
        BombVisuals.upsert(message);
    }

    /** True once the server sent the stock of this vehicle. */
    public static boolean known(int vehicle) {
        return vehicleId == vehicle && vehicle >= 0;
    }

    public static int choice() {
        return choice;
    }

    /** Stores of a choice ({@link BombChoice#UNLIMITED} for a creative pilot). */
    public static int count(int c) {
        return BombChoice.valid(c) ? COUNTS[c] : 0;
    }

    public static boolean available(int c) {
        int n = count(c);
        return n > 0 || n == BombChoice.UNLIMITED;
    }

    /** Number of bomb types in stock. */
    public static int availableTypes() {
        int n = 0;
        for (int c = 0; c < BombChoice.COUNT; c++) if (available(c)) n++;
        return n;
    }

    /** The choice that will really drop: the selected one, or the next one in stock (like the server). */
    public static int effectiveChoice() {
        for (int k = 0; k < BombChoice.COUNT; k++) {
            int c = (choice + k) % BombChoice.COUNT;
            if (available(c)) return c;
        }
        return -1;
    }

    /** The next choice in stock from the current one, {@code step} = +1 / -1; the current one when nothing else. */
    static int next(int step) {
        int from = effectiveChoice() < 0 ? choice : effectiveChoice();
        for (int k = 1; k <= BombChoice.COUNT; k++) {
            int c = Math.floorMod(from + step * k, BombChoice.COUNT);
            if (available(c)) return c;
        }
        return from;
    }

    /** Optimistic local update (the server confirms with a stock message). */
    static void select(int c) {
        if (BombChoice.valid(c)) choice = c;
    }

    static int vehicleId() {
        return vehicleId;
    }

    /** World change: forget everything. */
    static void clear() {
        vehicleId = -1;
        choice = BombChoice.NORMAL;
        Arrays.fill(COUNTS, 0);
        EmpEffect.clientClear();
    }

    private BombClientState() {}
}
