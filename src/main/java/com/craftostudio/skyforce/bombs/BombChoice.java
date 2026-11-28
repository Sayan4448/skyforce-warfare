package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.InventoryVehicleEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Bomb rack ammo choices: 0 = the normal {@code skyforce:bomb}, 1..12 = {@link BombType} ordinal + 1. The choice is kept
 * per vehicle on the server (persistent data, saved with it); the stock is counted in the vehicle inventory.
 */
public final class BombChoice {
    public static final int NORMAL = 0;
    public static final int COUNT = BombType.values().length + 1;
    /** Count shown for a creative pilot (unlimited stores). */
    public static final int UNLIMITED = -1;
    private static final String TAG = "skyforce_bomb_choice";

    /** The bomb type of a choice, or null for the normal bomb. */
    @Nullable
    public static BombType type(int choice) {
        return choice <= NORMAL ? null : BombType.byOrdinal(choice - 1);
    }

    public static int of(BombType type) {
        return type.ordinal() + 1;
    }

    public static boolean valid(int choice) {
        return choice >= 0 && choice < COUNT;
    }

    /** The ammo item of a choice. */
    public static Item item(int choice) {
        BombType type = type(choice);
        return type == null ? SkyItems.BOMB.get() : SkyItems.BOMBS.get(type).get();
    }

    /** Display name (falls back to English). */
    public static MutableComponent name(int choice) {
        BombType type = type(choice);
        return type == null ? Component.translatableWithFallback("item.skyforce.bomb", "Bomb") : type.displayName();
    }

    /** HUD colour of a choice. */
    public static int color(int choice) {
        BombType type = type(choice);
        return type == null ? 0xFFFFFFFF : type.color();
    }

    /** Server: stores per choice in the vehicle inventory. */
    public static int[] count(InventoryVehicleEntity vehicle) {
        int[] counts = new int[COUNT];
        Container inv = vehicle.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) continue;
            int choice = choiceOf(stack.getItem());
            if (choice >= 0) counts[choice] += stack.getCount();
        }
        return counts;
    }

    /** The choice an item is the ammo of, or -1. */
    public static int choiceOf(Item item) {
        if (item instanceof BombItem bomb) return of(bomb.getBombType());
        return item == SkyItems.BOMB.get() ? NORMAL : -1;
    }

    /** Server: the stored choice of this vehicle (normal bomb by default). */
    public static int stored(Entity vehicle) {
        int choice = vehicle.getPersistentData().getInt(TAG);
        return valid(choice) ? choice : NORMAL;
    }

    public static void store(Entity vehicle, int choice) {
        if (valid(choice)) vehicle.getPersistentData().putInt(TAG, choice);
    }

    /**
     * The choice to release: {@code wanted} when it has stores (always for a creative pilot), else -1. Never another
     * type: an empty choice must not turn into the next type in stock (C held down would drop a nuke 0.5 s after the
     * last normal bomb). The gunner switches type himself (N / mouse wheel).
     */
    public static int resolve(int wanted, int[] counts, boolean creative) {
        if (!valid(wanted)) wanted = NORMAL;
        return creative || wanted < counts.length && counts[wanted] > 0 ? wanted : -1;
    }

    /** Server: takes one store of this choice from the inventory; false when there is none. */
    public static boolean take(InventoryVehicleEntity vehicle, int choice) {
        Item item = item(choice);
        Container inv = vehicle.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.getItem() == item) {
                stack.shrink(1);
                inv.setChanged();
                return true;
            }
        }
        return false;
    }

    private BombChoice() {}
}
