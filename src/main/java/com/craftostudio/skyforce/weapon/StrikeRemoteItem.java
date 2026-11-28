package com.craftostudio.skyforce.weapon;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Missile strike remote: right click on a block up to {@link #RANGE} blocks away (less when the server simulation
 * distance is shorter) lays a red laser marker; {@link MissileStrikes#DELAY} ticks later a salvo of
 * {@link MissileStrikes#MISSILES} missiles falls from the sky on the area, owned by the player (protections and PvP
 * rules apply). {@link #COOLDOWN} ticks recharge kept in his player data ({@link PersistedRecharge#STRIKE}), 1 durability.
 */
public class StrikeRemoteItem extends Item {
    public static final double RANGE = 300.0;
    public static final int COOLDOWN = 600; // 30 s

    public StrikeRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            // Feedback only (swing); the server's own raycast decides.
            return RemoteAim.aim(level, player, RANGE).getType() == HitResult.Type.BLOCK
                    ? InteractionResultHolder.success(stack) : InteractionResultHolder.fail(stack);
        }
        ServerPlayer server = (ServerPlayer) player;
        ServerLevel serverLevel = server.serverLevel();
        int left = PersistedRecharge.STRIKE.left(server);
        if (left > 0) {
            // The client thought it was ready: its cooldown mirror was lost (relog, respawn). Restore it.
            PersistedRecharge.STRIKE.sync(server);
            player.displayClientMessage(MissileRemoteItem.text("message.skyforce.strike_remote.cooldown",
                    "Strike remote recharging: %s s", (left + 19) / 20).withStyle(ChatFormatting.YELLOW), true);
            return InteractionResultHolder.fail(stack);
        }
        double range = RemoteAim.serverRange(serverLevel, RANGE);
        BlockHitResult hit = RemoteAim.aim(level, player, range);
        if (hit.getType() != HitResult.Type.BLOCK || !serverLevel.isPositionEntityTicking(hit.getBlockPos())) {
            player.displayClientMessage(MissileRemoteItem.text("message.skyforce.strike_remote.no_target",
                    "No target in range (%s blocks)", (int) range).withStyle(ChatFormatting.GRAY), true);
            return InteractionResultHolder.fail(stack);
        }

        Vec3 target = hit.getLocation();
        MissileStrikes.schedule(serverLevel, target, server);
        PersistedRecharge.STRIKE.start(server);
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand)); // no-op in creative
        player.awardStat(Stats.ITEM_USED.get(this));
        double danger = MissileStrikes.SPREAD + 8.0;
        if (player.position().distanceToSqr(target) < danger * danger) {
            player.displayClientMessage(MissileRemoteItem.text("message.skyforce.strike_remote.danger",
                    "DANGER: you are in the strike zone!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        } else {
            player.displayClientMessage(MissileRemoteItem.text("message.skyforce.strike_remote.marked",
                    "Target marked: missiles in %s s", Math.round(MissileStrikes.DELAY / 20.0f)).withStyle(ChatFormatting.GOLD), true);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.strike_remote.use",
                "Right click on a block (up to %s blocks): %s missiles fall on it after %s s",
                (int) RANGE, MissileStrikes.MISSILES, MissileStrikes.DELAY / 20).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.strike_remote.cooldown",
                "Recharge: %s s", COOLDOWN / 20).withStyle(ChatFormatting.GRAY));
    }
}
