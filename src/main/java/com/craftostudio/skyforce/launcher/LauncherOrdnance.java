package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.bombs.BombItem;
import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * What a launcher can fire, by index (shared by the screen and the server): 0 = missile salvo (skyforce:missile ammo,
 * up to {@link #SALVO} per launch), 1 = cruise missile (a cruise missile remote), 2 = MIRV (a MIRV remote), 3.. = the
 * heavy bombs (their bomb item), in {@link BombType} order.
 */
public final class LauncherOrdnance {
    public static final int SALVO_TYPE = 0, CRUISE = 1, MIRV = 2, FIRST_BOMB = 3;
    public static final int COUNT = FIRST_BOMB + BombType.values().length;
    public static final int SALVO = 6;

    public static boolean valid(int type) {
        return type >= 0 && type < COUNT;
    }

    public static Item ammoItem(int type) {
        return switch (type) {
            case SALVO_TYPE -> SkyItems.MISSILE.get();
            case CRUISE -> SkyItems.CRUISE_MISSILE_REMOTE.get();
            case MIRV -> SkyItems.MIRV_REMOTE.get();
            default -> SkyItems.BOMBS.get(bomb(type)).get();
        };
    }

    public static BombType bomb(int type) {
        return BombType.values()[type - FIRST_BOMB];
    }

    public static boolean isAmmo(int type, ItemStack stack) {
        if (stack.isEmpty() || !valid(type)) return false;
        if (type >= FIRST_BOMB) return stack.getItem() instanceof BombItem b && b.getBombType() == bomb(type);
        return stack.is(ammoItem(type));
    }

    public static boolean isAnyAmmo(ItemStack stack) {
        for (int t = 0; t < COUNT; t++) if (isAmmo(t, stack)) return true;
        return false;
    }

    public static Component name(int type) {
        if (type == SALVO_TYPE) return Component.translatableWithFallback("gui.skyforce.launcher.salvo", "Missile salvo (x%s)", SALVO);
        if (type == CRUISE) return Component.translatableWithFallback("gui.skyforce.launcher.cruise", "Cruise missile");
        if (type == MIRV) return Component.translatableWithFallback("gui.skyforce.launcher.mirv", "MIRV (ICBM)");
        return ammoItem(type).getDescription();
    }

    private LauncherOrdnance() {}
}
