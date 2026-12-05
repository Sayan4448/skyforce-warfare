package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * V9 blocks thrown by a blast (bomb craters, the nuke, space blasts). A mix: some shatter in flight, some shatter on
 * landing, the others come to rest as blocks. No item is ever dropped. Resting blocks land anywhere, unless
 * {@code flyingBlocksRespectProtection}: then only where the online owner may build (else they shatter on landing).
 * Bounded: at most {@link #MAX_LIVE} at once, and every landing check is charged to the {@link BlockBudget}.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlyingBlocks {
    private static final int MAX_LIVE = 300;
    private static final int REST = 0, BREAK_ON_IMPACT = 1, BREAK_IN_AIR = 2;
    // shortcut: memory only, after a server restart the blocks in flight land as plain vanilla falling blocks
    private static final List<Flying> LIVE = new ArrayList<>();

    /**
     * Throws the block at {@code pos} away from {@code center}. The caller already checked that the owner may edit it.
     * False (nothing done) for block entities, fluids, or when too many blocks are flying.
     */
    public static boolean launch(ServerLevel level, BlockPos pos, BlockState state, Vec3 center, UUID owner) {
        if (LIVE.size() >= MAX_LIVE || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        RandomSource random = level.random;
        FallingBlockEntity block = FallingBlockEntity.fall(level, pos.immutable(), state);
        block.dropItem = false;
        int roll = random.nextInt(20);
        int mode = roll < 8 ? REST : roll < 15 ? BREAK_ON_IMPACT : BREAK_IN_AIR;
        if (mode != REST) block.disableDrop(); // vanishes on landing
        Vec3 out = Vec3.atCenterOf(pos).subtract(center).multiply(1.0, 0.0, 1.0);
        out = out.lengthSqr() < 1.0e-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
        out = out.yRot((random.nextFloat() - 0.5f) * 0.9f);
        block.setDeltaMovement(out.scale(0.3 + random.nextDouble() * 0.9).add(0.0, 0.5 + random.nextDouble() * 0.9, 0.0));
        block.hurtMarked = true;
        LIVE.add(new Flying(block, state, owner, mode, 8 + random.nextInt(25)));
        return true;
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LIVE.clear();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || LIVE.isEmpty()) return;
        boolean respect = SkyConfig.FLYING_BLOCKS_RESPECT_PROTECTION.get();
        for (Iterator<Flying> it = LIVE.iterator(); it.hasNext(); ) {
            Flying f = it.next();
            FallingBlockEntity e = f.entity;
            if (!(e.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            if (e.isRemoved()) { // landed (or unloaded): the ones that do not rest shatter where they were last seen
                if (f.mode != REST) shatter(level, f);
                it.remove();
                continue;
            }
            f.last = e.position();
            Vec3 next = e.getDeltaMovement().add(0.0, -0.04, 0.0); // vanilla applies gravity, then moves
            BlockPos ahead = BlockPos.containing(e.position().add(next));
            // protection on: a block about to leave the ticking area would be saved there and land unchecked later
            if (f.mode == REST && respect && !level.isPositionEntityTicking(ahead)) {
                e.disableDrop();
                f.mode = BREAK_ON_IMPACT;
            }
            if (f.mode == BREAK_IN_AIR && e.tickCount >= f.breakAt) {
                e.discard();
                shatter(level, f);
                it.remove();
            } else if (f.mode == REST && respect && landing(level, e, next)) {
                // no budget left for the check: fail safe, it shatters
                // both ends of this tick's move: a fast block may come down one block further
                if (!BlockBudget.take(4) || !mayLand(level, e.blockPosition(), f.owner)
                        || !ahead.equals(e.blockPosition()) && !mayLand(level, ahead, f.owner)) {
                    e.disableDrop();
                    f.mode = BREAK_ON_IMPACT;
                }
            }
        }
    }

    /** Will it touch something within the next tick? */
    private static boolean landing(ServerLevel level, FallingBlockEntity e, Vec3 next) {
        return !level.noCollision(e, e.getBoundingBox().expandTowards(next).inflate(0.0, 0.3, 0.0));
    }

    /** Protection on: the owner is online and may build there (border, spawn protection, claims). */
    private static boolean mayLand(ServerLevel level, BlockPos pos, UUID ownerId) {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null || !level.isLoaded(pos)) return false;
        FakePlayer fake = BombRules.fake(level, owner);
        return BombRules.mayEdit(level, pos, level.getBlockState(pos), owner, fake)
                && !ForgeEventFactory.onBlockPlace(fake, BlockSnapshot.create(level.dimension(), level, pos), Direction.UP);
    }

    private static void shatter(ServerLevel level, Flying f) {
        BlockPos at = BlockPos.containing(f.last);
        if (level.isLoaded(at)) level.levelEvent(2001, at, Block.getId(f.state)); // break particles + sound
    }

    private static final class Flying {
        final FallingBlockEntity entity;
        final BlockState state;
        final UUID owner;
        final int breakAt;
        int mode;
        Vec3 last;

        Flying(FallingBlockEntity entity, BlockState state, UUID owner, int mode, int breakAt) {
            this.entity = entity;
            this.state = state;
            this.owner = owner;
            this.mode = mode;
            this.breakAt = breakAt;
            this.last = entity.position();
        }
    }

    private FlyingBlocks() {}
}
