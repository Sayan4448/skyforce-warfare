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
    /** Give up waiting for the server to see our last pick after this long (lost answer): adopt its choice. */
    private static final long ACK_TIMEOUT_MS = 2000L;

    private static int vehicleId = -1;
    private static int choice = BombChoice.NORMAL;
    private static final int[] COUNTS = new int[BombChoice.COUNT];
    /** Sequence number of our last selection message, and whether the server has not answered it yet. */
    private static int sentSeq;
    private static boolean awaiting;
    private static long awaitingSince;

    /**
     * Stock and choice from the server. While a selection we sent is not acknowledged ({@code ack} is the sequence
     * number of the last selection the server handled), our own pick stays: an older answer must not flip the HUD back.
     */
    public static void onStock(int vehicle, int selected, int ack, int[] counts) {
        boolean keepOwn = awaiting && vehicle == vehicleId && ack != sentSeq
                && System.currentTimeMillis() - awaitingSince < ACK_TIMEOUT_MS;
        vehicleId = vehicle;
        if (!keepOwn) {
            choice = BombChoice.valid(selected) ? selected : BombChoice.NORMAL;
            awaiting = false;
        }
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

    /**
     * The next choice in stock from the selected one, {@code step} = +1 / -1; the selected one when nothing else. Only
     * the selected type drops (an empty one drops nothing, like the server), so this is the only way to change type.
     */
    static int next(int step) {
        for (int k = 1; k <= BombChoice.COUNT; k++) {
            int c = Math.floorMod(choice + step * k, BombChoice.COUNT);
            if (available(c)) return c;
        }
        return choice;
    }

    /** Optimistic local update; returns the sequence number to send with it (the server's answer echoes it). */
    static int select(int c) {
        if (BombChoice.valid(c)) choice = c;
        awaiting = true;
        awaitingSince = System.currentTimeMillis();
        return ++sentSeq;
    }

    static int vehicleId() {
        return vehicleId;
    }

    /** World change: forget everything. */
    static void clear() {
        vehicleId = -1;
        choice = BombChoice.NORMAL;
        awaiting = false;
        Arrays.fill(COUNTS, 0);
        EmpEffect.clientClear();
    }

    private BombClientState() {}
}
