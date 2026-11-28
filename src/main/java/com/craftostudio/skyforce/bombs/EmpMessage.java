package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.bombs.client.BombClientState;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** S2C: this vehicle is EMP'd for {@code ticks} ticks (engines, weapons and HUD down). */
public class EmpMessage extends Message {
    private final int entityId;
    private final int ticks;

    public EmpMessage(int entityId, int ticks) {
        this.entityId = entityId;
        this.ticks = ticks;
    }

    public EmpMessage(FriendlyByteBuf b) {
        this.entityId = b.readVarInt();
        this.ticks = b.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(entityId);
        b.writeVarInt(ticks);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only: a client sending this to the server is ignored
        int t = Math.max(0, Math.min(ticks, 20 * 60));
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BombClientState.onEmp(entityId, t));
    }
}
