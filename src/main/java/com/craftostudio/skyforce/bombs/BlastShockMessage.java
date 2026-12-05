package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.bombs.client.BlastShockClient;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** S2C: a big blast went off near you, {@code strength} 0..1 (white screen, blur, ringing ears). */
public class BlastShockMessage extends Message {
    private final float strength;

    public BlastShockMessage(float strength) {
        this.strength = strength;
    }

    public BlastShockMessage(FriendlyByteBuf b) {
        this.strength = b.readFloat();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeFloat(strength);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        float f = Float.isNaN(strength) ? 0.0f : Math.max(0.0f, Math.min(1.0f, strength));
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BlastShockClient.start(f));
    }
}
