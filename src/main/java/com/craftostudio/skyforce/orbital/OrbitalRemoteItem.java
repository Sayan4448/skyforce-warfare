package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.cinema.RemoteTargeting;
import com.craftostudio.skyforce.cinema.SelectableRemote;
import com.craftostudio.skyforce.config.SkyConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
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
 * Orbital remote: right-click calls a strike on the aimed block (up to {@link #RANGE} blocks, less when the server
 * simulation distance is shorter; the tooltip shows the cap since clients do not know that distance).
 * V4: power level 1-5 kept on the stack ({@link #POWER_TAG}, default 5 = the V3 strike): sneak + mouse wheel or
 * sneak + right click changes it (cinema.RemoteSelectMessage, so it also works while recharging), shown in the action
 * bar and the tooltip. Radius, beam/dome duration and damage scale with it, up to the server config.
 * Vanilla item cooldown blocks use() while recharging, so that readout is client-side (orbital.client.OrbitalClientEvents).
 */
public class OrbitalRemoteItem extends Item implements SelectableRemote {
    public static final double RANGE = 256.0;
    /** Creative players pay no durability and only get a short anti double-click cooldown. */
    public static final int CREATIVE_COOLDOWN_TICKS = 20;
    public static final String POWER_TAG = "PowerLevel";

    public OrbitalRemoteItem(Properties properties) {
        super(properties);
    }

    /** Power level stored on the stack (1-5, default 5). */
    public static int power(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.contains(POWER_TAG) ? OrbitalTimeline.clampLevel(tag.getInt(POWER_TAG)) : OrbitalTimeline.MAX_LEVEL;
    }

    @Override
    public void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap) {
        int old = power(stack);
        int next = old + delta;
        if (wrap) {
            if (next > OrbitalTimeline.MAX_LEVEL) next = OrbitalTimeline.MIN_LEVEL;
            if (next < OrbitalTimeline.MIN_LEVEL) next = OrbitalTimeline.MAX_LEVEL;
        } else {
            next = OrbitalTimeline.clampLevel(next);
        }
        if (next != old) {
            stack.getOrCreateTag().putInt(POWER_TAG, next);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                    SoundSource.PLAYERS, 0.4f, 0.8f + 0.12f * next);
        }
        player.displayClientMessage(powerLine(next), true);
    }

    /** "Orbital power: [3 full squares, 2 empty] 3/5 (radius 13 blocks)" */
    private static Component powerLine(int level) {
        StringBuilder bars = new StringBuilder();
        for (int i = 1; i <= OrbitalTimeline.MAX_LEVEL; i++) bars.append(i <= level ? '■' : '□');
        ChatFormatting colour = level >= 5 ? ChatFormatting.RED : level >= 3 ? ChatFormatting.GOLD : ChatFormatting.YELLOW;
        return Component.translatableWithFallback("message.skyforce.orbital.power", "Orbital power: %s %s/5 (radius %s blocks)",
                Component.literal(bars.toString()).withStyle(colour), level, Mth.floor(OrbitalTimeline.radiusFor(level, configRadius())))
                .withStyle(ChatFormatting.AQUA);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            // Normally caught client-side (cinema.client.RemoteSelectInput) and sent as a RemoteSelectMessage.
            if (!level.isClientSide) select((ServerPlayer) player, stack, 1, true);
            return InteractionResultHolder.consume(stack);
        }

        // Raycast on both sides (client: swing feedback only); the server result is authoritative.
        double range = level.isClientSide ? RANGE : RemoteTargeting.serverRange((ServerLevel) level, RANGE);
        BlockHitResult hit = RemoteTargeting.aim(level, player, range);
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
        int power = power(stack);
        // Decided before the spawn: a shooter inside the blast zone gets no cinematic (it would hold him still, hide the
        // DANGER warning and keep him in the dome), only the warning, so he can run (V4 contract section 3).
        boolean inDanger = inDangerZone(player.position(), target, power);
        OrbitalStrikeEntity.spawn((ServerLevel) level, target, player, power, !inDanger);
        boolean creative = player.getAbilities().instabuild;
        int cooldown = creative ? CREATIVE_COOLDOWN_TICKS : SkyConfig.ORBITAL_COOLDOWN_TICKS.get();
        if (cooldown > 0) player.getCooldowns().addCooldown(this, cooldown);
        stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand)); // no-op in creative
        player.awardStat(Stats.ITEM_USED.get(this));

        if (inDanger) {
            player.displayClientMessage(Component.translatable("message.skyforce.orbital.danger").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), true);
        } else {
            int seconds = Math.round(OrbitalTimeline.BEAM_LAND / 20f);
            player.displayClientMessage(Component.translatable("message.skyforce.orbital.locked", seconds).withStyle(ChatFormatting.GOLD), true);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int power = power(stack);
        int radius = Mth.floor(OrbitalTimeline.radiusFor(power, configRadius()));
        tooltip.add(Component.translatable("tooltip.skyforce.orbital_remote.use", (int) RANGE).withStyle(ChatFormatting.GRAY));
        MutableComponent line = Component.translatableWithFallback("tooltip.skyforce.orbital_remote.power",
                "Power: %s/5 (radius %s blocks)", power, radius);
        tooltip.add(line.withStyle(power >= 5 ? ChatFormatting.RED : ChatFormatting.GOLD));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.orbital_remote.power_keys",
                "Sneak + mouse wheel or sneak + right click: change the power").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.skyforce.orbital_remote.warning", radius).withStyle(ChatFormatting.RED));
    }

    /** Extra blocks around the strike radius counted as the blast zone (warning, no cinematic). */
    public static final double DANGER_MARGIN = 4.0;

    /** Whether {@code pos} is in the blast zone of a strike of power {@code power} on {@code target}. */
    public static boolean inDangerZone(Vec3 pos, Vec3 target, int power) {
        return withinRadiusDanger(pos, target, OrbitalTimeline.radiusFor(power, configRadius()));
    }

    /** Same, from a known strike radius (clients: the radius sent with the visual). */
    public static boolean withinRadiusDanger(Vec3 pos, Vec3 target, float radius) {
        double danger = radius + DANGER_MARGIN;
        return pos.distanceToSqr(target) < danger * danger;
    }

    /**
     * Server config value times SkyConfig.EXPLOSION_SCALE (V5), or its default when no world is loaded (e.g. tooltips in the
     * main menu). Only for the tooltip, the action bar and the danger zone; the strike clamps its own radius.
     */
    static float configRadius() {
        int radius;
        try {
            radius = SkyConfig.ORBITAL_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            radius = 22;
        }
        return SkyConfig.scaled((float) radius);
    }
}
