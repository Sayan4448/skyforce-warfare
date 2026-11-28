package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.config.SkyConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Orbital remote: right-click calls a strike on the aimed block (up to {@link #RANGE} blocks, less when the server
 * simulation distance is shorter; the tooltip shows the cap since clients do not know that distance).
 * Shift + right-click shows the satellite status. Vanilla item cooldown blocks use() while recharging,
 * so the "recharging" message for that case is shown client-side (orbital.client.OrbitalClientEvents).
 */
public class OrbitalRemoteItem extends Item {
    public static final double RANGE = 256.0;
    /** Creative players pay no durability and only get a short anti double-click cooldown. */
    public static final int CREATIVE_COOLDOWN_TICKS = 20;

    public OrbitalRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            // Reaching use() means the cooldown is over.
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.skyforce.orbital.ready").withStyle(ChatFormatting.AQUA), true);
            }
            return InteractionResultHolder.consume(stack);
        }

        // Raycast on both sides (client: swing feedback only); the server result is authoritative.
        double range = level.isClientSide ? RANGE : serverRange((ServerLevel) level);
        BlockHitResult hit = aim(level, player, range);
        // A strike where entities do not tick would never run (no damage, cooldown lost): refuse it and charge nothing.
        if (hit.getType() != HitResult.Type.BLOCK
                || !level.isClientSide && !((ServerLevel) level).isPositionEntityTicking(BlockPos.containing(hit.getLocation()))) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.skyforce.orbital.no_target", (int) range)
                        .withStyle(ChatFormatting.GRAY), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) return InteractionResultHolder.success(stack);

        Vec3 target = hit.getLocation();
        OrbitalStrikeEntity strike = OrbitalStrikeEntity.spawn((ServerLevel) level, target, player);
        boolean creative = player.getAbilities().instabuild;
        int cooldown = creative ? CREATIVE_COOLDOWN_TICKS : SkyConfig.ORBITAL_COOLDOWN_TICKS.get();
        if (cooldown > 0) player.getCooldowns().addCooldown(this, cooldown);
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand)); // no-op in creative
        player.awardStat(Stats.ITEM_USED.get(this));

        double danger = strike.getRadius() + 4;
        if (player.position().distanceToSqr(target) < danger * danger) {
            player.displayClientMessage(Component.translatable("message.skyforce.orbital.danger").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        } else {
            int seconds = Math.round(OrbitalTimeline.BEAM_LAND / 20f);
            player.displayClientMessage(Component.translatable("message.skyforce.orbital.locked", seconds).withStyle(ChatFormatting.GOLD), true);
        }
        return InteractionResultHolder.consume(stack);
    }

    /** Strikes only run where entities tick: stay inside the simulation distance (one chunk kept for the player's offset). */
    private static double serverRange(ServerLevel level) {
        return Math.min(RANGE, (level.getServer().getPlayerList().getSimulationDistance() - 1) * 16.0);
    }

    /**
     * {@link BlockGetter#clip} (same per-block logic), except that the ray ends as a miss at the first chunk that is not
     * loaded: a server-side clip would otherwise load or generate every chunk it crosses on the main thread.
     */
    private static BlockHitResult aim(Level level, Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1f).scale(range));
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

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.skyforce.orbital_remote.use", (int) RANGE).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.skyforce.orbital_remote.status").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.skyforce.orbital_remote.warning", configRadius()).withStyle(ChatFormatting.RED));
    }

    /** Server config value, or its default when no world is loaded (e.g. tooltips in the main menu). */
    private static int configRadius() {
        try {
            return SkyConfig.ORBITAL_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            return 22;
        }
    }
}
