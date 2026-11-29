package com.craftostudio.skyforce.space.mothership;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Calls an alien mothership through a portal: it fires a giant green beam on the target. Item
 * {@code skyforce:mothership_remote} (registry.SkyItems). Everything shared (power 1-5, targeting, persisted recharge,
 * durability, danger zone, tooltip, action bar) is in {@link SpaceRemoteItem}; {@link #launch} opens the portal and
 * spawns a {@link MothershipEntity} owned by the user.
 * <p>V7: the wormhole opens right in front of the target (on the user's side, so the ship comes out facing him; else
 * beside it; else straight above), only {@link MothershipTimeline#PORTAL_LIFT} blocks above the hover height.
 * <p>Attack mode ({@link #MODE_TAG}): sneak + right click toggles it (the mouse wheel still sets the power): deep and
 * precise beam, or a wide sweeping barrage.
 */
public class MothershipRemoteItem extends SpaceRemoteItem {
    /** Crater radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 26.0f;
    /** Damage reach of the blast, in crater radii; the danger zone ({@link #blastRadius}) covers it. */
    public static final float REACH = 1.25f;
    /** At most this many motherships at once per dimension (server lag guard). */
    public static final int MAX_ACTIVE = 2;
    public static final String MODE_TAG = "AttackMode";

    public MothershipRemoteItem(Properties properties) {
        super(properties);
    }

    /** Damage reach (crater x {@link #REACH}): danger zone, tooltip, client danger check. */
    @Override
    public float blastRadius(int power) {
        return dangerRadius(power);
    }

    /** Same, without the item (a summoned mothership sets itself up with it). */
    public static float dangerRadius(int power) {
        return SpaceBlast.radius(RADIUS_AT_MAX_POWER, power) * REACH;
    }

    /** Attack mode stored on the stack (default precise). */
    public static int mode(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag != null && tag.getInt(MODE_TAG) == MothershipTimeline.MODE_WIDE ? MothershipTimeline.MODE_WIDE : MothershipTimeline.MODE_PRECISE;
    }

    /** Sneak + right click ({@code wrap}) toggles the attack mode; the mouse wheel sets the power as usual. */
    @Override
    public void select(ServerPlayer player, ItemStack stack, int delta, boolean wrap) {
        if (!wrap) {
            super.select(player, stack, delta, wrap);
            return;
        }
        int next = mode(stack) == MothershipTimeline.MODE_WIDE ? MothershipTimeline.MODE_PRECISE : MothershipTimeline.MODE_WIDE;
        stack.getOrCreateTag().putInt(MODE_TAG, next);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(),
                SoundSource.PLAYERS, 0.4f, next == MothershipTimeline.MODE_WIDE ? 0.8f : 1.3f);
        player.displayClientMessage(modeLine(next), true);
    }

    private static Component modeLine(int mode) {
        Component name = mode == MothershipTimeline.MODE_WIDE
                ? Component.translatableWithFallback("message.skyforce.mothership.mode.wide", "wide sweeping barrage")
                : Component.translatableWithFallback("message.skyforce.mothership.mode.precise", "deep precise beam");
        return Component.translatableWithFallback("message.skyforce.mothership.mode", "Attack mode: %s", name)
                .withStyle(ChatFormatting.GREEN);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(modeLine(mode(stack)));
        tooltip.add(Component.translatableWithFallback("tooltip.skyforce.mothership.mode_hint",
                "Sneak + right click: change the attack mode").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    protected String descriptionFallback() {
        return "Calls an alien mothership through a portal: it fires a giant green beam on the target";
    }

    @Nullable
    @Override
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.mothership.launched", "Portal opening: the mothership is coming")
                .withStyle(ChatFormatting.GREEN);
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        ItemStack held = user.getMainHandItem().getItem() == this ? user.getMainHandItem() : user.getOffhandItem();
        return launch(level, user, target, power, cinematic, held);
    }

    @Override
    protected boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic, ItemStack used) {
        if (level.getEntities(SkyEntities.MOTHERSHIP.get(), e -> !e.isRemoved()).size() >= MAX_ACTIVE) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.mothership.too_many",
                    "The sky is busy: wait for the other mothership to leave").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        MothershipEntity ship = SkyEntities.MOTHERSHIP.get().create(level);
        if (ship == null) return false;
        int hover = MothershipTimeline.hoverHeight(power);
        Vec3 portal = portalPosition(level, user.position(), target, hover + MothershipTimeline.PORTAL_LIFT, power);
        ship.<MothershipEntity>setup(target, user, power, target, cinematic).init(portal, hover, blastRadius(power), mode(used));
        return level.addFreshEntity(ship);
    }

    /**
     * Portal centre: {@code lift} blocks above the target, shifted toward the user (in front of the target), then
     * sideways (perpendicular to the user's line), then not at all: the first spot where entities tick (the ship must keep ticking along its path).
     */
    static Vec3 portalPosition(ServerLevel level, Vec3 user, Vec3 target, double lift, int power) {
        Vec3 above = target.add(0.0, lift, 0.0);
        double dx = user.x - target.x, dz = user.z - target.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0) return above;
        dx /= len;
        dz /= len;
        double side = 28.0 + 3.0 * power, front = Math.min(side, len * 0.5);
        Vec3[] candidates = {
                above.add(dx * front, 0.0, dz * front),
                above.add(-dz * side, 0.0, dx * side),
                above.add(dz * side, 0.0, -dx * side),
        };
        for (Vec3 c : candidates) {
            if (level.isPositionEntityTicking(BlockPos.containing(c.x, target.y, c.z))) return c;
        }
        return above;
    }
}
