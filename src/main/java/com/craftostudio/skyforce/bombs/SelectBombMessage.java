package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.weapon.BombRack;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * C2S: the gunner of a bomb rack picks the bomb to drop ({@link BombChoice}). Checked on the server: the sender rides
 * that vehicle and mans one of its normal bomb racks, the choice is in range. Every selection is applied in order (the
 * last one wins, so a quick scroll ends on the type the HUD shows, and a fire message sent after it drops that type),
 * and every one is answered: the stock message carries the server's choice and this message's sequence number, so a
 * refused pick is corrected on the client at once. Spamming only costs the sender: at most one answer per tick.
 */
public class SelectBombMessage extends Message {
    private final int vehicleId;
    private final int choice;
    private final int seq;

    public SelectBombMessage(int vehicleId, int choice, int seq) {
        this.vehicleId = vehicleId;
        this.choice = choice;
        this.seq = seq;
    }

    public SelectBombMessage(FriendlyByteBuf b) {
        this.vehicleId = b.readVarInt();
        this.choice = b.readVarInt();
        this.seq = b.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(vehicleId);
        b.writeVarInt(choice);
        b.writeVarInt(seq);
    }

    @Override
    public void receive(Player player) {
        if (!(player instanceof ServerPlayer sender)) return; // c2s only
        BombStock.acknowledge(sender, seq);
        if (!(sender.getVehicle() instanceof InventoryVehicleEntity vehicle) || vehicle.isRemoved()) return;
        if (!mansBombRack(vehicle, sender)) return;
        if (sender.isAlive() && BombChoice.valid(choice) && vehicle.getId() == vehicleId) BombChoice.store(vehicle, choice);
        BombStock.send(vehicle, sender, true); // the accepted choice, or the correction of a refused one
    }

    /** True if the sender is the gunner of a normal (selectable) bomb rack of this vehicle. */
    static boolean mansBombRack(InventoryVehicleEntity vehicle, ServerPlayer sender) {
        for (List<Weapon> list : vehicle.getWeapons().values()) {
            for (Weapon w : list) {
                if (w instanceof BombRack rack && rack.selectsBombType() && vehicle.getGunner(w.getGunnerOffset()) == sender) return true;
            }
        }
        return false;
    }
}
