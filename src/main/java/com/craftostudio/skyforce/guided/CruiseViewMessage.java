package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.guided.client.CruiseMissileControl;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C to the pilot of a {@link CruiseMissileEntity}: {@link #ATTACH} right after launch (put the camera on it once the
 * client has it), then how the flight ended, sent just before the missile is removed: {@link #IMPACT} (with the impact
 * point, the blast radius and whether the impact view may play: the server's blast-zone check) or a harmless end
 * ({@link #ABORTED}, {@link #SIGNAL_LOST}, {@link #OUT_OF_FUEL}, {@link #DUD}).
 */
public class CruiseViewMessage extends Message {
    public static final int ATTACH = 0, IMPACT = 1, ABORTED = 2, SIGNAL_LOST = 3, OUT_OF_FUEL = 4, DUD = 5;
    private static final int MAX_EVENT = DUD;

    private final int missileId;
    private final byte event;
    private final double x, y, z;
    private final float radius;
    private final boolean cinematic;
    private final float dx, dy, dz;

    public CruiseViewMessage(int missileId, int event, Vec3 pos, float radius, boolean cinematic, Vec3 dir) {
        this.missileId = missileId;
        this.event = (byte) event;
        this.x = pos.x;
        this.y = pos.y;
        this.z = pos.z;
        this.radius = radius;
        this.cinematic = cinematic;
        this.dx = (float) dir.x;
        this.dy = (float) dir.y;
        this.dz = (float) dir.z;
    }

    /** The launch message: camera on this missile. */
    public static CruiseViewMessage attach(int missileId) {
        return new CruiseViewMessage(missileId, ATTACH, Vec3.ZERO, 0.0f, false, Vec3.ZERO);
    }

    public CruiseViewMessage(FriendlyByteBuf b) {
        this.missileId = b.readVarInt();
        this.event = b.readByte();
        this.x = b.readDouble();
        this.y = b.readDouble();
        this.z = b.readDouble();
        this.radius = b.readFloat();
        this.cinematic = b.readBoolean();
        this.dx = b.readFloat();
        this.dy = b.readFloat();
        this.dz = b.readFloat();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(missileId);
        b.writeByte(event);
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeFloat(radius);
        b.writeBoolean(cinematic);
        b.writeFloat(dx);
        b.writeFloat(dy);
        b.writeFloat(dz);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        if (event < 0 || event > MAX_EVENT || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(radius) || !Float.isFinite(dx) || !Float.isFinite(dy) || !Float.isFinite(dz)) return;
        int id = missileId, ev = event;
        Vec3 pos = new Vec3(x, y, z), dir = new Vec3(dx, dy, dz);
        float r = Mth.clamp(radius, 0.0f, 256.0f);
        boolean view = cinematic;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            if (ev == ATTACH) CruiseMissileControl.expect(id);
            else CruiseMissileControl.ended(id, ev, pos, r, view, dir);
        });
    }
}
