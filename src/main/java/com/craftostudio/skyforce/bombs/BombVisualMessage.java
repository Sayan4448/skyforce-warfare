package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.bombs.client.BombClientState;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C: draw a bomb effect. Sent by the server to every player of the level within {@link BombType#visualRange()} when
 * the bomb goes off, again every 2 s while it lasts and at its second phase (bunker buster deep blast, singularity
 * implosion), so it is seen far beyond entity tracking and by players who come closer later. Clients merge repeats by
 * {@link #effectId} (the effect entity's id).
 */
public class BombVisualMessage extends Message {
    /** Flag: the nuke leaves a radioactive zone. */
    public static final int FLAG_RADIATION = 1;

    public final int effectId;
    public final int type;
    public final double x, y, z;
    public final float radius;
    /** Ticks since the bomb went off. */
    public final int age;
    public final int flags;
    /** Ticks since the second phase started, or -1 before it. */
    public final int phaseAge;
    /** Second-phase position (deep blast...), same as the impact when unused. */
    public final double ax, ay, az;

    public BombVisualMessage(int effectId, BombType type, Vec3 pos, float radius, int age, int flags, int phaseAge, Vec3 aux) {
        this.effectId = effectId;
        this.type = type.ordinal();
        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;
        this.radius = radius;
        this.age = age;
        this.flags = flags;
        this.phaseAge = phaseAge;
        this.ax = aux.x;
        this.ay = aux.y;
        this.az = aux.z;
    }

    public BombVisualMessage(FriendlyByteBuf b) {
        this.effectId = b.readVarInt();
        this.type = b.readVarInt();
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.radius = b.readFloat();
        this.age = b.readVarInt();
        this.flags = b.readVarInt();
        this.phaseAge = b.readVarInt();
        this.ax = b.readDouble();
        this.ay = b.readDouble();
        this.az = b.readDouble();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(effectId);
        b.writeVarInt(type);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(radius);
        b.writeVarInt(age);
        b.writeVarInt(flags);
        b.writeVarInt(phaseAge);
        b.writeDouble(ax);
        b.writeDouble(ay);
        b.writeDouble(az);
    }

    /** Server: sends it to every player of the level within the type's visual range. */
    public void broadcast(ServerLevel level) {
        BombType t = BombType.byOrdinal(type);
        if (t == null) return;
        double range2 = (double) t.visualRange() * t.visualRange();
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) <= range2) NetworkHandler.sendToPlayer(this, player);
        }
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only
        BombType t = BombType.byOrdinal(type);
        if (t == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || !Float.isFinite(radius)) return;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BombClientState.onVisual(this));
    }
}
