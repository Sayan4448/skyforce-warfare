package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.registry.SkyBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Ammo slots and the per-block cooldown of a missile launcher. */
public class LauncherBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SLOTS = 9;
    public final SimpleContainer items = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            LauncherBlockEntity.this.setChanged();
        }
    };
    /** Game time of the last launch (saved): the cooldown survives a reload. */
    long lastFire = Long.MIN_VALUE / 2;

    public LauncherBlockEntity(BlockPos pos, BlockState state) {
        super(SkyBlocks.LAUNCHER_BE.get(), pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Items", items.createTag());
        tag.putLong("LastFire", lastFire);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        items.fromTag(tag.getList("Items", Tag.TAG_COMPOUND));
        if (tag.contains("LastFire")) lastFire = tag.getLong("LastFire");
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.skyforce.missile_launcher");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new LauncherMenu(id, inv, items, worldPosition);
    }
}
