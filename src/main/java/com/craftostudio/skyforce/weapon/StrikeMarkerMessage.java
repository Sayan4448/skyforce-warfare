package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.weapon.client.StrikeMarkers;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** S2C: a missile strike was called here; draw its red laser marker (from the caller) for {@code ticks} ticks. */
public class StrikeMarkerMessage extends Message {
    private final double x, y, z;
    private final int callerId;
    private final int ticks;
    private final float radius;

    public StrikeMarkerMessage(Vec3 target, int callerId, int ticks, float radius) {
        this.x = target.x;
        this.y = target.y;
        this.z = target.z;
        this.callerId = callerId;
        this.ticks = ticks;
        this.radius = radius;
    }

    public StrikeMarkerMessage(FriendlyByteBuf b) {
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.callerId = b.readVarInt();
        this.ticks = b.readVarInt();
        this.radius = b.readFloat();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeVarInt(callerId);
        b.writeVarInt(ticks);
        b.writeFloat(radius);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> StrikeMarkers.add(new Vec3(x, y, z), callerId, ticks, radius));
    }
}
