package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.registry.SkyBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Ammo slots and the per-block cooldown of a missile launcher. */
public class LauncherBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SLOTS = 9;
    public final SimpleContainer items = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            LauncherBlockEntity.this.setChanged();
            // the plate shows the loaded ammo: clients need the slots
            if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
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
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** The missile on the plate is drawn outside this block. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(1.0, 0.0, 1.0).expandTowards(0.0, 3.0, 0.0);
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
