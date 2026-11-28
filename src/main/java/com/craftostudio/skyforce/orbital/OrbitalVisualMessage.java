package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.orbital.client.OrbitalVisuals;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C: an orbital strike's visual state (position, radius, power, age), sent every few ticks to every player of the level
 * within {@link OrbitalStrikeEntity#VISUAL_RANGE} blocks. Clients draw the whole strike from it, so it is seen far beyond
 * the entity tracking distance. {@link #SHOOTER}: you fired it (plays the cinematic if enabled); {@link #END}: removed.
 */
public class OrbitalVisualMessage extends Message {
    public static final int SHOOTER = 1, END = 2;

    private final int id;
    private final double x, y, z;
    private final float radius;
    private final byte power;
    private final int age;
    private final byte flags;

    public OrbitalVisualMessage(int id, double x, double y, double z, float radius, int power, int age, int flags) {
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
        this.power = (byte) power;
        this.age = age;
        this.flags = (byte) flags;
    }

    public OrbitalVisualMessage(FriendlyByteBuf b) {
        this.id = b.readVarInt();
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.radius = b.readFloat();
        this.power = b.readByte();
        this.age = b.readVarInt();
        this.flags = b.readByte();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(id);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(radius);
        b.writeByte(power);
        b.writeVarInt(age);
        b.writeByte(flags);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> OrbitalVisuals.receive(id, x, y, z, radius, power, age, flags));
    }
}
