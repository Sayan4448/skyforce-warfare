package com.craftostudio.skyforce.space.blackhole;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Opens a black hole above the target: it pulls everything in, then collapses. Item {@code skyforce:black_hole_remote}
 * (registry.SkyItems). Everything shared (power 1-5, targeting, persisted recharge, durability, danger zone, tooltip,
 * action bar) is in {@link SpaceRemoteItem}; {@link #launch} spawns a {@link BlackHoleEntity} owned by the user.
 * <p>The danger zone ({@link #blastRadius}) is the PULL radius, larger than the crater: a user standing outside it is
 * never dragged in (he may get the cinematic, which holds him still).
 */
public class BlackHoleRemoteItem extends SpaceRemoteItem {
    /** Collapse crater radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 14.0f;
    /** Pull radius at power 5, before SkyConfig.EXPLOSION_SCALE (the danger zone). */
    public static final float PULL_AT_MAX_POWER = 30.0f;
    /** At most this many black holes at once per dimension (server lag guard). */
    public static final int MAX_ACTIVE = 4;

    public BlackHoleRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public float blastRadius(int power) {
        return Math.max(SpaceBlast.radius(PULL_AT_MAX_POWER, power), SpaceBlast.radius(RADIUS_AT_MAX_POWER, power) * 1.4f);
    }

    @Override
    protected String descriptionFallback() {
        return "Opens a black hole above the target: it pulls everything in, then collapses";
    }

    @Nullable
    @Override
    protected Component launchedMessage(int power) {
        return Component.translatableWithFallback("message.skyforce.black_hole.launched", "Black hole opening: stay clear!")
                .withStyle(ChatFormatting.DARK_PURPLE);
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        if (level.getEntities(SkyEntities.BLACK_HOLE.get(), e -> !e.isRemoved()).size() >= MAX_ACTIVE) {
            user.displayClientMessage(Component.translatableWithFallback("message.skyforce.black_hole.too_many",
                    "Too many black holes open at once: wait for one to collapse").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        BlackHoleEntity hole = SkyEntities.BLACK_HOLE.get().create(level);
        if (hole == null) return false;
        float pull = blastRadius(power);
        // Same column as the aimed block: the core ticks wherever the target does (checked by SpaceRemoteItem).
        Vec3 core = target.add(0.0, BlackHoleEntity.coreHeight(pull), 0.0);
        hole.<BlackHoleEntity>setup(core, user, power, target, cinematic).init(pull);
        return level.addFreshEntity(hole);
    }
}
