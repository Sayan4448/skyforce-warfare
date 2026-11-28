package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Launches a big cruise missile you pilot from its nose camera. Item {@code skyforce:cruise_missile_remote} (registry.SkyItems). STUB from the architect: everything shared (power 1-5,
 * targeting, persisted recharge, durability, danger zone, tooltip, action bar) is in {@link SpaceRemoteItem}; the
 * missiles module writes {@link #launch} (and may tune {@link #RADIUS_AT_MAX_POWER} / {@link #blastRadius}).
 */
public class CruiseMissileRemoteItem extends SpaceRemoteItem {
    /** Blast radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 8.0f;

    public CruiseMissileRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public float blastRadius(int power) {
        return SpaceBlast.radius(RADIUS_AT_MAX_POWER, power);
    }

    @Override
    protected String descriptionFallback() {
        return "Launches a big cruise missile you pilot from its nose camera";
    }

    /** Fired from the user and piloted: no block target, no danger zone. */
    @Override
    public boolean needsTarget() {
        return false;
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        // PLACEHOLDER (architect): the missiles module spawns the piloted CruiseMissileEntity here.
        user.displayClientMessage(Component.translatableWithFallback("message.skyforce.space.unavailable",
                "Not available yet").withStyle(ChatFormatting.GRAY), true);
        return false;
    }
}
