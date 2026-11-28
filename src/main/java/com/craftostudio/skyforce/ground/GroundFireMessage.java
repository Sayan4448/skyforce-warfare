package com.craftostudio.skyforce.ground;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** c2s: the tank gunner pulls a trigger. The server picks the direction from the turret and checks everything. */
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
        if (player instanceof ServerPlayer sender && sender.isAlive() && sender.getVehicle() instanceof RhinoEntity tank) {
            tank.serverFire(sender, mainGun);
        }
    }
}
