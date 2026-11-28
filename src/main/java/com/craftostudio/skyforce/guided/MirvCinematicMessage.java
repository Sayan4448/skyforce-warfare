package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.guided.client.GuidedCinematics;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C to the user of the MIRV remote, only when he is outside the blast zone (the server's danger check): start the
 * MIRV cinematic (launch, bus releasing its warheads, rain of fire). The client checks its config and the zone again.
 */
public class MirvCinematicMessage extends Message {
    private final int missileId;
    private final double padX, padY, padZ, x, y, z;
    private final float zone, ring;
    private final byte count, power;

    public MirvCinematicMessage(int missileId, Vec3 pad, Vec3 target, float zone, float ring, int count, int power) {
        this.missileId = missileId;
        this.padX = pad.x;
        this.padY = pad.y;
        this.padZ = pad.z;
        this.x = target.x;
        this.y = target.y;
        this.z = target.z;
        this.zone = zone;
        this.ring = ring;
        this.count = (byte) count;
        this.power = (byte) power;
    }

    public MirvCinematicMessage(FriendlyByteBuf b) {
        this.missileId = b.readVarInt();
        this.padX = b.readDouble();
        this.padY = b.readDouble();
        this.padZ = b.readDouble();
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.zone = b.readFloat();
        this.ring = b.readFloat();
        this.count = b.readByte();
        this.power = b.readByte();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(missileId);
        b.writeDouble(padX);
        b.writeDouble(padY);
        b.writeDouble(padZ);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(zone);
        b.writeFloat(ring);
        b.writeByte(count);
        b.writeByte(power);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        if (!Double.isFinite(padX) || !Double.isFinite(padY) || !Double.isFinite(padZ) || !Double.isFinite(x)
                || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(zone) || !Float.isFinite(ring)) return;
        int id = missileId;
        Vec3 pad = new Vec3(padX, padY, padZ), target = new Vec3(x, y, z);
        float zoneRadius = Mth.clamp(zone, 1.0f, 300.0f), ringRadius = Mth.clamp(ring, 1.0f, 300.0f);
        int warheads = Mth.clamp(count, 1, 63), level = Mth.clamp(power, 1, 5);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> GuidedCinematics.mirv(id, pad, target, zoneRadius, ringRadius, warheads, level));
    }
}
