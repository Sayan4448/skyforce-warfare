package com.craftostudio.skyforce.jet;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;

/**
 * c2s: the pilot's bank (roll, degrees). Vanilla only syncs yaw and pitch; with loops and inverted flight the bank
 * can no longer be guessed from the turn rate, so the server stores it in synced entity data for every other player
 * (and uses it for its own vehicle transform: weapon mounts, hit boxes).
 * Sent by the pilot's client only when the bank moved (see JetEntity#syncBank), validated and rate-limited here.
 */
public class JetAttitudeMessage extends Message {
    private final float bank;

    public JetAttitudeMessage(float bank) {
        this.bank = bank;
    }

    public JetAttitudeMessage(FriendlyByteBuf b) {
        bank = b.readFloat();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeFloat(bank);
    }

    @Override
    public void receive(Player player) {
        // Server side only (player is null on the client): only the pilot of a skyforce jet may set its bank.
        if (player != null && player.isAlive() && Float.isFinite(bank)
                && player.getVehicle() instanceof JetEntity jet && !jet.isRemoved() && jet.getControllingPassenger() == player) {
            jet.receiveBank(bank);
        }
    }
}
