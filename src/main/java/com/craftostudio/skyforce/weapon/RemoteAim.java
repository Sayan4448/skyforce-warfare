package com.craftostudio.skyforce.weapon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Long-range block aiming for the remotes. */
public final class RemoteAim {
    /**
     * The block the player looks at, up to {@code range} blocks: {@link BlockGetter#clip} (same per-block logic), except
     * that the ray ends as a miss at the first chunk that is not loaded, since a server-side clip would otherwise load
     * or generate every chunk it crosses on the main thread.
     */
    public static BlockHitResult aim(Level level, Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0f).scale(range));
        BlockHitResult miss = BlockHitResult.miss(end, Direction.UP, BlockPos.containing(end));
        ClipContext ctx = new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player);
        return BlockGetter.traverseBlocks(eye, end, ctx, (c, pos) -> {
            if (!level.hasChunkAt(pos)) return miss;
            BlockState state = level.getBlockState(pos);
            BlockHitResult block = level.clipWithInteractionOverride(eye, end, pos, c.getBlockShape(state, level, pos), state);
            BlockHitResult fluid = c.getFluidShape(level.getFluidState(pos), level, pos).clip(eye, end, pos);
            if (block == null || fluid == null) return block == null ? fluid : block;
            return eye.distanceToSqr(block.getLocation()) <= eye.distanceToSqr(fluid.getLocation()) ? block : fluid;
        }, c -> miss);
    }

    /** Server: how far a strike can be called: things only run where entities tick (one chunk kept for the offset). */
    public static double serverRange(ServerLevel level, double max) {
        return Math.min(max, (level.getServer().getPlayerList().getSimulationDistance() - 1) * 16.0);
    }

    private RemoteAim() {}
}
