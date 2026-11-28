package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.weapon.client.TvMissileControl;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** S2C to the pilot right after launch: put the camera on this {@link TvMissileEntity} once the client has it. */
public class TvMissileViewMessage extends Message {
    private final int missileId;

    public TvMissileViewMessage(int missileId) {
        this.missileId = missileId;
    }

    public TvMissileViewMessage(FriendlyByteBuf b) {
        this.missileId = b.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(missileId);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TvMissileControl.expect(missileId));
    }
}
