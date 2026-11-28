package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.bombs.client.BombClientState;
import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * S2C to the gunner of a bomb rack: the bomb stores of his vehicle (the inventory is not synced beyond the weapon
 * slots) and the selected choice ({@link BombChoice}). Counts are {@link BombChoice#UNLIMITED} for a creative pilot.
 */
public class BombStockMessage extends Message {
    private final int vehicleId;
    private final int choice;
    private final int[] counts;

    public BombStockMessage(int vehicleId, int choice, int[] counts) {
        this.vehicleId = vehicleId;
        this.choice = choice;
        this.counts = counts;
    }

    public BombStockMessage(FriendlyByteBuf b) {
        this.vehicleId = b.readVarInt();
        this.choice = b.readVarInt();
        int n = Math.min(b.readVarInt(), 64);
        this.counts = new int[BombChoice.COUNT];
        for (int i = 0; i < n; i++) {
            int c = b.readVarInt();
            if (i < counts.length) counts[i] = c;
        }
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(vehicleId);
        b.writeVarInt(choice);
        b.writeVarInt(counts.length);
        for (int c : counts) b.writeVarInt(c);
    }

    @Override
    public void receive(Player player) {
        if (player != null) return; // s2c only
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BombClientState.onStock(vehicleId, choice, counts));
    }
}
