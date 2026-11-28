package com.craftostudio.skyforce.space.mothership;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Calls an alien mothership through a portal: it fires a giant green beam on the target. Item
 * {@code skyforce:mothership_remote} (registry.SkyItems). Everything shared (power 1-5, targeting, persisted recharge,
 * durability, danger zone, tooltip, action bar) is in {@link SpaceRemoteItem}; {@link #launch} opens the portal and
 * spawns a {@link MothershipEntity} owned by the user.
 * <p>The portal opens beside the target (to the side of the user's line of sight when that area is simulated, so the
 * glide is seen in profile; else toward the user; else straight above the target), {@link MothershipTimeline#PORTAL_LIFT}
 * blocks above the hover height.
 */
public class MothershipRemoteItem extends SpaceRemoteItem {
    /** Crater radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 26.0f;
    /** Damage reach of the blast, in crater radii; the danger zone ({@link #blastRadius}) covers it. */
    public static final float REACH = 1.25f;
    /** At most this many motherships at once per dimension (server lag guard). */
    public static final int MAX_ACTIVE = 2;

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
        if (level.getEntities(SkyEntities.MOTHERSHIP.get(), e -> !e.isRemoved()).size() >= MAX_ACTIVE) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.mothership.too_many",
                    "The sky is busy: wait for the other mothership to leave").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        MothershipEntity ship = SkyEntities.MOTHERSHIP.get().create(level);
        if (ship == null) return false;
        int hover = MothershipTimeline.hoverHeight(power);
        Vec3 portal = portalPosition(level, user.position(), target, hover + MothershipTimeline.PORTAL_LIFT, power);
        ship.<MothershipEntity>setup(target, user, power, target, cinematic).init(portal, hover, blastRadius(power));
        return level.addFreshEntity(ship);
    }

    /**
     * Portal centre: {@code lift} blocks above the target, shifted sideways (perpendicular to the user's line), then
     * toward the user, then not at all: the first spot where entities tick (the ship must keep ticking along its path).
     */
    static Vec3 portalPosition(ServerLevel level, Vec3 user, Vec3 target, double lift, int power) {
        Vec3 above = target.add(0.0, lift, 0.0);
        double dx = user.x - target.x, dz = user.z - target.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0) return above;
        dx /= len;
        dz /= len;
        double side = 40.0 + 4.0 * power;
        Vec3[] candidates = {
                above.add(-dz * side, 0.0, dx * side),
                above.add(dz * side, 0.0, -dx * side),
                above.add(dx * Math.min(side, len * 0.5), 0.0, dz * Math.min(side, len * 0.5)),
        };
        for (Vec3 c : candidates) {
            if (level.isPositionEntityTicking(BlockPos.containing(c.x, target.y, c.z))) return c;
        }
        return above;
    }
}
