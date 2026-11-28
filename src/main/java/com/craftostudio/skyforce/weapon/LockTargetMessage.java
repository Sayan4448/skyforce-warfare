package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import immersive_aircraft.cobalt.network.Message;
import immersive_aircraft.entity.InventoryVehicleEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * C2S from the pilot's client: seeking a candidate ({@code locked} false, re-sent every {@link Targeting#SEEK_REFRESH}
 * ticks), locked on it ({@code locked} true, re-sent every {@link Targeting#LOCK_REFRESH} ticks), or lost it (id -1).
 * Validated server side: the sender mans a missile launcher of a skyforce-armed air vehicle, and every claim is checked
 * ({@link Targeting#validClaim}: target valid, roughly ahead, in line of sight). The server only counts a lock once its
 * continuous track has lasted the target's lock time ({@link Targeting}: twice as long on stealth).
 */
public class LockTargetMessage extends Message {
    private static final java.util.Map<java.util.UUID, Long> LAST_CLAIM = new java.util.concurrent.ConcurrentHashMap<>();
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
        if (!(player instanceof ServerPlayer sender)) return; // c2s only
        if (!(sender.getRootVehicle() instanceof InventoryVehicleEntity vehicle) || vehicle instanceof GroundVehicleEntity) return;
        if (!Targeting.hasMissileLauncher(vehicle, sender)) return;
        if (targetId < 0) {
            Targeting.clearLock(vehicle);
            return;
        }
        Entity target = vehicle.level().getEntity(targetId);
        if (target == null) {
            Targeting.clearLock(vehicle);
            return;
        }
        // validClaim raycasts up to ~275 blocks: at most one claim per sender every 2 ticks (clients send every 3-5)
        long now = sender.level().getGameTime();
        Long last = LAST_CLAIM.put(sender.getUUID(), now);
        if (last != null && now >= last && now - last < 2) return;
        boolean valid = Targeting.validClaim(vehicle, target, sender);
        if (!locked) {
            Targeting.seek(vehicle, sender, target, valid);
        } else if (valid) {
            Targeting.requestLock(vehicle, sender, target);
        }
    }
}
