package com.craftostudio.skyforce.launcher;

import immersive_aircraft.cobalt.network.Message;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** C2S: fire the launcher at {@code pos} with ordnance {@code type} ({@code count} missiles for a salvo) on (x, z). Checked in {@link LauncherFire#handle}. */
public class LauncherFireMessage extends Message {
    private final BlockPos pos;
    private final int type, count;
    private final double x, z;

    public LauncherFireMessage(BlockPos pos, int type, int count, double x, double z) {
        this.pos = pos;
        this.type = type;
        this.count = count;
        this.x = x;
        this.z = z;
    }

    public LauncherFireMessage(FriendlyByteBuf b) {
        this.pos = b.readBlockPos();
        this.type = b.readVarInt();
        this.count = b.readVarInt();
        this.x = b.readDouble();
        this.z = b.readDouble();
    }

    @Override
    public void encode(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeVarInt(type);
        b.writeVarInt(count);
        b.writeDouble(x);
        b.writeDouble(z);
    }

    @Override
    public void receive(Player player) {
        if (player instanceof ServerPlayer sender) LauncherFire.handle(sender, pos, type, count, x, z); // c2s only
    }
}
