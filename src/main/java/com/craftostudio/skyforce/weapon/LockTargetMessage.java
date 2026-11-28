package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.entity.InventoryVehicleEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * C2S from the pilot's client: started locking a candidate (seek, {@code locked} false), locked it ({@code locked}
 * true, also sent as a refresh every 20 ticks), or lost it (id -1). Validated server side: the sender mans a missile
 * launcher of a skyforce-armed air vehicle, the target is valid and roughly ahead; a new lock also needs line of sight
 * and a seek on the same target that lasted its lock time ({@link Targeting#seekDone}: twice as long on stealth).
 */
public class LockTargetMessage extends Message {
    private final int targetId;
    private final boolean locked;

    public LockTargetMessage(int targetId, boolean locked) {
        this.targetId = targetId;
        this.locked = locked;
    }

    public LockTargetMessage(FriendlyByteBuf b) {
        this.targetId = b.readInt();
        this.locked = b.readBoolean();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeInt(targetId);
        b.writeBoolean(locked);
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
        // Loose re-check of the client's cone (server rotation lags behind the pilot).
        double angle = Targeting.angleTo(vehicle, target, Targeting.LOCK_RANGE * 1.25);
        if (Double.isNaN(angle) || angle > 35.0) return;
        if (!locked) {
            Targeting.startSeek(vehicle, player, targetId);
            return;
        }
        if (!Targeting.hasLineOfSight(vehicle, target)) return;
        // A refresh keeps its lock; a new lock must have been sought long enough (no instant lock from a forged packet).
        if (!Targeting.holdsLock(vehicle, player, targetId) && !Targeting.seekDone(vehicle, player, target)) return;
        Targeting.setLock(vehicle, player, targetId);
    }
}
