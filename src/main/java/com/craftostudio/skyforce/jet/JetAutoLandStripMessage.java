package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.jet.client.JetClient;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** s2c (V8): the strip the server found for the pilot's auto-landing: touchdown point and landing direction. */
public class JetAutoLandStripMessage extends Message {
    private final int jetId;
    private final double x, y, z;
    private final float dx, dz;

    public JetAutoLandStripMessage(int jetId, double x, double y, double z, float dx, float dz) {
        this.jetId = jetId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.dx = dx;
        this.dz = dz;
    }

    public JetAutoLandStripMessage(FriendlyByteBuf b) {
        this(b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat());
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(jetId);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(dx);
        b.writeFloat(dz);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> JetClient.onAutoLandStrip(jetId, x, y, z, dx, dz));
    }
}
