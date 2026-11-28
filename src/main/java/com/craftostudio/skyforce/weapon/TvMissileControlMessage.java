package com.craftostudio.skyforce.weapon;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * C2S, once per client tick while the pilot flies a {@link TvMissileEntity}: sequence number and keys
 * ({@link TvMissileEntity#PITCH_DOWN} ... {@link TvMissileEntity#RELEASE}). The missile checks the sender is its pilot,
 * the sequence and the rate ({@link TvMissileEntity#acceptControl}).
 */
public class TvMissileControlMessage extends Message {
    private final int missileId;
    private final int seq;
    private final byte flags;

    public TvMissileControlMessage(int missileId, int seq, int flags) {
        this.missileId = missileId;
        this.seq = seq;
        this.flags = (byte) flags;
    }

    public TvMissileControlMessage(FriendlyByteBuf b) {
        this.missileId = b.readVarInt();
        this.seq = b.readVarInt();
        this.flags = b.readByte();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(missileId);
        b.writeVarInt(seq);
        b.writeByte(flags);
    }

    @Override
    public void receive(Player player) {
        if (!(player instanceof ServerPlayer sender)) return; // c2s only
        Entity e = sender.level().getEntity(missileId);
        if (e instanceof TvMissileEntity missile) missile.acceptControl(sender, seq, flags & 0xFF);
    }
}
