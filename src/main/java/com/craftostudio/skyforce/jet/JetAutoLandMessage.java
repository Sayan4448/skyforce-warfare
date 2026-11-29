package com.craftostudio.skyforce.jet;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** c2s (V8): the pilot asks for an auto-landing; the server looks for a strip (JetEntity#requestAutoLand, rate-limited). */
public class JetAutoLandMessage extends Message {
    public JetAutoLandMessage() {
    }

    public JetAutoLandMessage(FriendlyByteBuf b) {
    }

    @Override
    public void encode(FriendlyByteBuf b) {
    }

    @Override
    public void receive(Player player) {
        // Server side only (player is null on the client): only the pilot of a skyforce jet.
        if (player instanceof ServerPlayer sp && sp.isAlive() && sp.getVehicle() instanceof JetEntity jet && !jet.isRemoved()
                && jet.getControllingPassenger() == sp) {
            jet.requestAutoLand(sp);
        }
    }
}
