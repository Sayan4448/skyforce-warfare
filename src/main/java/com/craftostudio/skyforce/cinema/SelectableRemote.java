package com.craftostudio.skyforce.cinema;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * A remote with a setting chosen while sneaking: sneak + mouse wheel ({@code delta} = ±1, stops at the ends) or
 * sneak + right click ({@code delta} = +1, wraps around). Both arrive through {@link RemoteSelectMessage}, so they work
 * even while the item is on cooldown (vanilla blocks use() then).
 */
public interface SelectableRemote {
    /** Server side, already validated: {@code stack} is in one of the player's hands. */
    void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap);
}
