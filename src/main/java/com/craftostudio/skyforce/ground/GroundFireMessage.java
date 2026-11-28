package com.craftostudio.skyforce.ground;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * c2s: the gunner of a turret vehicle (Rhino, Hydre, Taureau) pulls a trigger (F = main gun, C = secondary) or asks for
 * the next target (H). It carries no direction and no target: the server aims from its own turret state, and checks the
 * gunner, the rate, the reload, the ammo and the lock itself. An unknown action byte is ignored.
 */
public class GroundFireMessage extends Message {
    public enum Action {
        PRIMARY, SECONDARY, CYCLE_TARGET;

        private static final Action[] VALUES = values();

        @Nullable
        static Action of(int ordinal) {
            return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : null;
        }
    }

    @Nullable private final Action action;

    public GroundFireMessage(boolean mainGun) {
        this(mainGun ? Action.PRIMARY : Action.SECONDARY);
    }

    public GroundFireMessage(Action action) {
        this.action = action;
    }

    public GroundFireMessage(FriendlyByteBuf b) {
        this.action = Action.of(b.readByte());
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeByte(action == null ? -1 : action.ordinal());
    }

    @Override
    public void receive(Player player) {
        if (action == null || !(player instanceof ServerPlayer sender) || !sender.isAlive()
                || !(sender.getVehicle() instanceof TurretVehicleEntity vehicle)) {
            return;
        }
        // gunner checks inside
        switch (action) {
            case PRIMARY -> vehicle.serverFire(sender, true);
            case SECONDARY -> vehicle.serverFire(sender, false);
            case CYCLE_TARGET -> vehicle.serverCycleTarget(sender);
        }
    }
}
