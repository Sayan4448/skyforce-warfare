package com.craftostudio.skyforce.strike;

import com.craftostudio.skyforce.strike.client.AirstrikeCinematic;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import immersive_aircraft.cobalt.network.Message;

/**
 * S2C to the caller of an airstrike: {@link #START} (plane id, target, bomb type, flight direction, half length of the
 * bombed line, load) when the plane is launched, {@link #RELEASE} (bomb id, whether it is the last one) each time a bomb
 * leaves it. The client plays the cinematic from these if enabled.
 */
public class AirstrikeCinematicMessage extends Message {
    public static final byte START = 0, RELEASE = 1;

    private final byte phase;
    private final int planeId, bombId;
    private final double x, y, z;
    private final byte bombType;
    private final float dirX, dirZ, half;
    /** START: the load; RELEASE: 1 for the last bomb. */
    private final byte count;

    private AirstrikeCinematicMessage(byte phase, int planeId, int bombId, Vec3 target, int bombType, float dirX, float dirZ,
                                      float half, int count) {
        this.phase = phase;
        this.planeId = planeId;
        this.bombId = bombId;
        this.x = target.x;
        this.y = target.y;
        this.z = target.z;
        this.bombType = (byte) bombType;
        this.dirX = dirX;
        this.dirZ = dirZ;
        this.half = half;
        this.count = (byte) count;
    }

    public AirstrikeCinematicMessage(FriendlyByteBuf b) {
        this.phase = b.readByte();
        this.planeId = b.readVarInt();
        this.bombId = b.readVarInt();
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.bombType = b.readByte();
        this.dirX = b.readFloat();
        this.dirZ = b.readFloat();
        this.half = b.readFloat();
        this.count = b.readByte();
    }

    static void start(ServerPlayer caller, StrikePlaneEntity plane, Vec3 target) {
        Vec3 v = plane.getDeltaMovement();
        double h = Math.max(1e-4, Math.sqrt(v.x * v.x + v.z * v.z));
        NetworkHandler.sendToPlayer(new AirstrikeCinematicMessage(START, plane.getId(), -1, target,
                plane.getBombType().ordinal(), (float) (v.x / h), (float) (v.z / h), (float) plane.halfLine(), plane.load()), caller);
    }

    static void release(ServerPlayer caller, StrikePlaneEntity plane, Entity bomb, boolean last) {
        NetworkHandler.sendToPlayer(new AirstrikeCinematicMessage(RELEASE, plane.getId(), bomb.getId(), bomb.position(),
                plane.getBombType().ordinal(), 0f, 0f, 0f, last ? 1 : 0), caller);
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeByte(phase);
        b.writeVarInt(planeId);
        b.writeVarInt(bombId);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeByte(bombType);
        b.writeFloat(dirX);
        b.writeFloat(dirZ);
        b.writeFloat(half);
        b.writeByte(count);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            if (phase == START) AirstrikeCinematic.start(planeId, new Vec3(x, y, z), bombType, dirX, dirZ, half, count);
            else if (phase == RELEASE) AirstrikeCinematic.released(planeId, bombId, count == 1);
        });
    }
}
