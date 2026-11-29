package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.registry.SkyBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** 9 ammo slots (only launcher ammo fits) + the player inventory. Layout matches the screen (346 x 222). */
public class LauncherMenu extends AbstractContainerMenu {
    public static final int SLOT_X = 180, SLOT_Y = 114, INV_Y = 140;
    public final BlockPos pos;
    public final Container items;
    private final ContainerLevelAccess access;

    /** Client side (pos sent by NetworkHooks.openScreen). */
    public LauncherMenu(int id, Inventory inv, FriendlyByteBuf buf) {
        this(id, inv, new SimpleContainer(LauncherBlockEntity.SLOTS), buf.readBlockPos(), ContainerLevelAccess.NULL);
    }

    /** Server side. */
    public LauncherMenu(int id, Inventory inv, Container items, BlockPos pos) {
        this(id, inv, items, pos, ContainerLevelAccess.create(inv.player.level(), pos));
    }

    private LauncherMenu(int id, Inventory inv, Container items, BlockPos pos, ContainerLevelAccess access) {
        super(SkyBlocks.LAUNCHER_MENU.get(), id);
        this.pos = pos;
        this.items = items;
        this.access = access;
        for (int i = 0; i < LauncherBlockEntity.SLOTS; i++) {
            addSlot(new Slot(items, i, SLOT_X + i * 18, SLOT_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return LauncherOrdnance.isAnyAmmo(stack);
                }
            });
        }
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) addSlot(new Slot(inv, 9 + r * 9 + c, SLOT_X + c * 18, INV_Y + r * 18));
        }
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, SLOT_X + c * 18, INV_Y + 58));
    }

    /** Ammo for {@code type} in the slots (synced to the client, so the screen can show it). */
    public int ammo(int type) {
        int n = 0;
        for (int i = 0; i < items.getContainerSize(); i++) {
            ItemStack s = items.getItem(i);
            if (LauncherOrdnance.isAmmo(type, s)) n += s.getCount();
        }
        return n;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        int n = LauncherBlockEntity.SLOTS;
        if (index < n) {
            if (!moveItemStackTo(stack, n, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 0, n, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, SkyBlocks.MISSILE_LAUNCHER.get());
    }
}
