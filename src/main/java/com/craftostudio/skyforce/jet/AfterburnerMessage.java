package com.craftostudio.skyforce.jet;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;

/** c2s: the pilot holds or releases the afterburner key. The server stores it in synced entity data. */
public class AfterburnerMessage extends Message {
    private final boolean on;

    public AfterburnerMessage(boolean on) {
        this.on = on;
    }

    public AfterburnerMessage(FriendlyByteBuf b) {
        on = b.readBoolean();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeBoolean(on);
    }

    @Override
    public void receive(Player player) {
        // Server side only (player is null on the client); only the pilot of a skyforce jet may toggle it,
        // and setAfterburner keeps it off on jets that have no afterburner.
        if (player != null && player.isAlive() && player.getVehicle() instanceof JetEntity jet && !jet.isRemoved()
                && jet.getControllingPassenger() == player && jet.isAfterburnerOn() != (on && jet.hasAfterburner())) {
            jet.setAfterburner(on);
        }
    }
}
