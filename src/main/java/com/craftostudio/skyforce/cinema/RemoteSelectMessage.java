package com.craftostudio.skyforce.cinema;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * C2S: sneak + wheel / sneak + right click on a {@link SelectableRemote} held in {@code hand}. Validated on the server:
 * known hand, delta of exactly ±1, at most one change every {@link #MIN_INTERVAL} ticks, and the item really is a
 * selectable remote in that hand of the sender.
 */
public class RemoteSelectMessage extends Message {
    private static final String LAST_KEY = "skyforce.remote_select_tick";
    private static final int MIN_INTERVAL = 2;

    private final byte hand;
    private final byte delta;
    private final boolean wrap;

    public RemoteSelectMessage(InteractionHand hand, int delta, boolean wrap) {
        this.hand = (byte) hand.ordinal();
        this.delta = (byte) Integer.signum(delta);
        this.wrap = wrap;
    }

    public RemoteSelectMessage(FriendlyByteBuf b) {
        this.hand = b.readByte();
        this.delta = b.readByte();
        this.wrap = b.readBoolean();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeByte(hand);
        b.writeByte(delta);
        b.writeBoolean(wrap);
    }

    @Override
    public void receive(Player player) {
        if (!(player instanceof ServerPlayer sender)) return; // c2s only
        if ((hand != 0 && hand != 1) || (delta != 1 && delta != -1)) return;
        if (!sender.isAlive() || sender.isSpectator()) return;
        long now = sender.level().getGameTime();
        CompoundTag data = sender.getPersistentData();
        long last = data.getLong(LAST_KEY);
        if (now >= last && now - last < MIN_INTERVAL) return;
        data.putLong(LAST_KEY, now);
        ItemStack stack = sender.getItemInHand(hand == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        if (stack.getItem() instanceof SelectableRemote remote) remote.select(sender, stack, delta, wrap);
    }
}
