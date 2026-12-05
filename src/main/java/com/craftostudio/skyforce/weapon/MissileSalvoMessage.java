package com.craftostudio.skyforce.weapon;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** C2S: how many missiles the sender's missile pods fire per shot (mouse wheel). Clamped in {@link MissileLauncher#setSalvo}. */
public class MissileSalvoMessage extends Message {
    private final int count;

    public MissileSalvoMessage(int count) {
        this.count = count;
    }

    public MissileSalvoMessage(FriendlyByteBuf b) {
        this.count = b.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(count);
    }

    @Override
    public void receive(Player player) {
        if (player instanceof ServerPlayer sender) MissileLauncher.setSalvo(sender, count); // c2s only
    }
}
