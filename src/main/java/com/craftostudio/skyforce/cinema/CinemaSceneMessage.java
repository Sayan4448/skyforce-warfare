package com.craftostudio.skyforce.cinema;

import com.craftostudio.skyforce.cinema.client.SceneCinematics;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C to the player who fired, from {@link CinemaHooks}: which V9 cinematic to play ({@link #LAUNCHER}: pad, target,
 * ordnance type, flight ticks; {@link #NUKE}: centre, radius; {@link #ALIENS}: target, wormhole, mode).
 */
public class CinemaSceneMessage extends Message {
    public static final byte LAUNCHER = 0, NUKE = 1, ALIENS = 2;

    private final byte kind;
    private final Vec3 a, b;
    private final int n;
    private final float f;

    private CinemaSceneMessage(byte kind, Vec3 a, Vec3 b, int n, float f) {
        this.kind = kind;
        this.a = a;
        this.b = b;
        this.n = n;
        this.f = f;
    }

    public CinemaSceneMessage(FriendlyByteBuf buf) {
        this.kind = buf.readByte();
        this.a = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        this.b = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        this.n = buf.readVarInt();
        this.f = buf.readFloat();
    }

    static void send(ServerPlayer to, byte kind, Vec3 a, Vec3 b, int n, float f) {
        NetworkHandler.sendToPlayer(new CinemaSceneMessage(kind, a, b, n, f), to);
    }

    @Override
    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(kind);
        for (Vec3 v : new Vec3[] {a, b}) {
            buf.writeDouble(v.x);
            buf.writeDouble(v.y);
            buf.writeDouble(v.z);
        }
        buf.writeVarInt(n);
        buf.writeFloat(f);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            if (kind == LAUNCHER) SceneCinematics.launcher(a, b, n, (int) f);
            else if (kind == NUKE) SceneCinematics.nuke(a, f);
            else if (kind == ALIENS) SceneCinematics.aliens(a, b, n);
        });
    }
}
