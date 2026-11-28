package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.entity.InventoryVehicleEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** C2S: the pilot's client locked a missile target (id) or lost it (-1). Validated server side. */
public class LockTargetMessage extends Message {
    private final int targetId;

    public LockTargetMessage(int targetId) {
        this.targetId = targetId;
    }

    public LockTargetMessage(FriendlyByteBuf b) {
        this.targetId = b.readInt();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeInt(targetId);
    }

    @Override
    public void receive(Player player) {
        if (player == null) return; // c2s only
        if (!(player.getRootVehicle() instanceof InventoryVehicleEntity vehicle) || vehicle instanceof GroundVehicleEntity) return;
        if (!Targeting.hasMissileLauncher(vehicle, player)) return;
        if (targetId < 0) {
            Targeting.clearLock(vehicle);
            return;
        }
        Entity target = vehicle.level().getEntity(targetId);
        if (target == null || !Targeting.isTargetable(vehicle, target, player)) return;
        // Loose re-check of the client's cone (server rotation lags behind the pilot), then line of sight.
        double angle = Targeting.angleTo(vehicle, target, Targeting.LOCK_RANGE * 1.25);
        if (Double.isNaN(angle) || angle > 35.0 || !Targeting.hasLineOfSight(vehicle, target)) return;
        Targeting.setLock(vehicle, player, targetId);
    }
}
