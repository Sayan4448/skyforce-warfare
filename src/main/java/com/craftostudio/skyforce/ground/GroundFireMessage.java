package com.craftostudio.skyforce.ground;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * c2s: the gunner of a turret vehicle (Rhino, Hydre, Taureau) pulls a trigger: true = left click (main gun).
 * It carries no direction and no target: the server aims from its own turret state, and checks the gunner, the rate,
 * the reload, the ammo and the lock itself.
 */
public class GroundFireMessage extends Message {
    private final boolean mainGun;

    public GroundFireMessage(boolean mainGun) {
        this.mainGun = mainGun;
    }

    public GroundFireMessage(FriendlyByteBuf b) {
        this.mainGun = b.readBoolean();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeBoolean(mainGun);
    }

    @Override
    public void receive(Player player) {
        if (player instanceof ServerPlayer sender && sender.isAlive() && sender.getVehicle() instanceof TurretVehicleEntity vehicle) {
            vehicle.serverFire(sender, mainGun); // gunner check inside
        }
    }
}
