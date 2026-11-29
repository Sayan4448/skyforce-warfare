package com.craftostudio.skyforce.jet;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;

/** c2s (V7): the pilot started a barrel roll; the server may break missile locks (JetEntity#evasiveRoll, rate-limited). */
public class JetRollMessage extends Message {
    public JetRollMessage() {
    }

    public JetRollMessage(FriendlyByteBuf b) {
    }

    @Override
    public void encode(FriendlyByteBuf b) {
    }

    @Override
    public void receive(Player player) {
        // Server side only (player is null on the client): only the pilot of a skyforce jet.
        if (player != null && player.isAlive() && player.getVehicle() instanceof JetEntity jet && !jet.isRemoved()
                && jet.getControllingPassenger() == player) {
            jet.evasiveRoll(player);
        }
    }
}
