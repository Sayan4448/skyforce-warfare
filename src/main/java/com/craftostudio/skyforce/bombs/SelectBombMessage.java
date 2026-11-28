package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.weapon.BombRack;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * C2S: the gunner of a bomb rack picks the bomb to drop ({@link BombChoice}). Checked on the server: the sender rides
 * that vehicle and mans one of its normal bomb racks, the choice is in range, at most one change every 2 ticks.
 */
public class SelectBombMessage extends Message {
    private static final int MIN_INTERVAL = 2;
    private static final Map<ServerPlayer, Long> LAST = new WeakHashMap<>();

    private final int vehicleId;
    private final int choice;

    public SelectBombMessage(int vehicleId, int choice) {
        this.vehicleId = vehicleId;
        this.choice = choice;
    }

    public SelectBombMessage(FriendlyByteBuf b) {
        this.vehicleId = b.readVarInt();
        this.choice = b.readVarInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(vehicleId);
        b.writeVarInt(choice);
    }

    @Override
    public void receive(Player player) {
        if (!(player instanceof ServerPlayer sender) || !sender.isAlive()) return; // c2s only
        if (!BombChoice.valid(choice)) return;
        if (!(sender.getVehicle() instanceof InventoryVehicleEntity vehicle) || vehicle.getId() != vehicleId || vehicle.isRemoved()) return;
        long now = sender.level().getGameTime();
        Long last = LAST.get(sender);
        if (last != null && now - last < MIN_INTERVAL && now >= last) return;
        if (!mansBombRack(vehicle, sender)) return;
        LAST.put(sender, now);
        BombChoice.store(vehicle, choice);
        BombStock.send(vehicle, sender, true);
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
