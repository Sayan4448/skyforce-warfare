package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.config.SkyConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Orbital remote: right-click calls a strike on the aimed block (up to {@link #RANGE} blocks).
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
        BlockHitResult hit = aim(level, player);
        if (hit.getType() != HitResult.Type.BLOCK) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.skyforce.orbital.no_target", (int) RANGE)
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

    private static BlockHitResult aim(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1f).scale(RANGE));
        return level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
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
