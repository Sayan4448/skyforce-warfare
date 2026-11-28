package com.craftostudio.skyforce.space;

import com.craftostudio.skyforce.space.client.SpaceVisuals;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * S2C, generic "far visual" of the space weapons: the state of one effect (kind, key, position, radius, power, age,
 * flags, a direction vector and an int of data), sent to every player of the level within a range (512 blocks), so the
 * effect is drawn far beyond the entity tracking distance (like orbital.OrbitalVisualMessage). Clients hand it to the
 * handler registered for its {@link #kind()} in {@code space.client.SpaceVisuals} (modules register theirs in their
 * client setup); kind {@link #BLAST} is drawn by the shared blast visual ({@link SpaceBlast}).
 * <p>Send it every few ticks while the effect runs (the same key each time; {@link #FLAG_END} when it is removed early),
 * the first one with {@link #FLAG_USER} for the user so his client may start the cinematic.
 */
public class SpaceVisualMessage extends Message {
    /** Kinds: 0 = the shared blast (SpaceBlast); one per module; 7-15 free for later. */
    public static final int BLAST = 0, PLASMA_BALL = 1, METEOR = 2, BLACK_HOLE = 3, MOTHERSHIP = 4, CRUISE_MISSILE = 5, MIRV = 6;
    public static final int MAX_KIND = 15;
    /** This player launched it (first message: he may get the cinematic). */
    public static final int FLAG_USER = 1;
    /** The effect was removed early: drop it now. */
    public static final int FLAG_END = 2;
    /** The user is outside the blast zone (the server's danger check): the cinematic is allowed. */
    public static final int FLAG_CINEMATIC = 4;
    /** Free for the module of that kind. */
    public static final int FLAG_A = 8, FLAG_B = 16, FLAG_C = 32, FLAG_D = 64;

    public static final double DEFAULT_RANGE = 512.0;

    private final byte kind;
    private final int key;
    private final double x, y, z;
    private final float radius;
    private final byte power;
    private final int age;
    private final byte flags;
    private final float vx, vy, vz;
    private final int data;

    /**
     * @param key  identifies the effect across messages (an entity id, or {@link SpaceBlast}'s own key)
     * @param dir  a free vector (direction of travel, beam axis...), may be {@link Vec3#ZERO}
     * @param data a free int (style, phase, target id...)
     */
    public SpaceVisualMessage(int kind, int key, Vec3 pos, float radius, int power, int age, int flags, Vec3 dir, int data) {
        this.kind = (byte) kind;
        this.key = key;
        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;
        this.radius = radius;
        this.power = (byte) power;
        this.age = age;
        this.flags = (byte) flags;
        this.vx = (float) dir.x;
        this.vy = (float) dir.y;
        this.vz = (float) dir.z;
        this.data = data;
    }

    public SpaceVisualMessage(FriendlyByteBuf b) {
        this.kind = b.readByte();
        this.key = b.readInt();
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.radius = b.readFloat();
        this.power = b.readByte();
        this.age = b.readVarInt();
        this.flags = b.readByte();
        this.vx = b.readFloat();
        this.vy = b.readFloat();
        this.vz = b.readFloat();
        this.data = b.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeByte(kind);
        b.writeInt(key);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(radius);
        b.writeByte(power);
        b.writeVarInt(age);
        b.writeByte(flags);
        b.writeFloat(vx);
        b.writeFloat(vy);
        b.writeFloat(vz);
        b.writeVarInt(data);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        if (kind < 0 || kind > MAX_KIND || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(radius)) return;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SpaceVisuals.receive(this));
    }

    /**
     * Sends it to every player of {@code level} within {@code range} of {@code pos}; the player {@code user} (may be
     * null) gets {@code userFlags} added (e.g. {@link #FLAG_USER} | {@link #FLAG_CINEMATIC} on the first message).
     */
    public static void broadcast(ServerLevel level, double range, int kind, int key, Vec3 pos, float radius, int power,
                                 int age, int flags, Vec3 dir, int data, @Nullable UUID user, int userFlags) {
        double r2 = range * range;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(pos) > r2) continue;
            int f = user != null && user.equals(player.getUUID()) ? flags | userFlags : flags;
            NetworkHandler.sendToPlayer(new SpaceVisualMessage(kind, key, pos, radius, power, age, f, dir, data), player);
        }
    }

    public int kind() {
        return kind;
    }

    public int key() {
        return key;
    }

    public Vec3 position() {
        return new Vec3(x, y, z);
    }

    public float radius() {
        return radius;
    }

    public int power() {
        return power;
    }

    public int age() {
        return age;
    }

    public int flags() {
        return flags;
    }

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    public Vec3 direction() {
        return new Vec3(vx, vy, vz);
    }

    public int data() {
        return data;
    }
}
