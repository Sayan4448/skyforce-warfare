package com.craftostudio.skyforce.launcher;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** C2S: fire the launcher at {@code pos} with ordnance {@code type} on (x, z). Checked in {@link LauncherFire#handle}. */
public class LauncherFireMessage extends Message {
    private final BlockPos pos;
    private final int type;
    private final double x, z;

    public LauncherFireMessage(BlockPos pos, int type, double x, double z) {
        this.pos = pos;
        this.type = type;
        this.x = x;
        this.z = z;
    }

    public LauncherFireMessage(FriendlyByteBuf b) {
        this.pos = b.readBlockPos();
        this.type = b.readVarInt();
        this.x = b.readDouble();
        this.z = b.readDouble();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeVarInt(type);
        b.writeDouble(x);
        b.writeDouble(z);
    }

    @Override
    public void receive(Player player) {
        if (player instanceof ServerPlayer sender) LauncherFire.handle(sender, pos, type, x, z); // c2s only
    }
}
