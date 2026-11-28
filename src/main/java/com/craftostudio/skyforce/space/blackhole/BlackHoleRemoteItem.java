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
 * <p>The danger zone ({@link #inDangerZone}) is the PULL sphere around the core (which sits {@link
 * BlackHoleEntity#coreHeight} above the target) plus the same radius around the target (the implosion's reach, smaller):
 * a user standing outside it, even up a hill or a tower, is never dragged in (he may get the cinematic, which holds him
 * still). {@link #blastRadius} stays the pull radius (tooltip, action bar; at ground level the zone ends there + margin).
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
        return pullRadius(power);
    }

    /** Pull radius at this power (EXPLOSION_SCALE included), never below the implosion's reach (crater x 1.4). */
    public static float pullRadius(int power) {
        return Math.max(SpaceBlast.radius(PULL_AT_MAX_POWER, power), SpaceBlast.radius(RADIUS_AT_MAX_POWER, power) * 1.4f);
    }

    /** Danger zone of a launch: the pull sphere around the raised core, and the implosion around the target. */
    @Override
    public boolean inDangerZone(Vec3 pos, Vec3 target, int power) {
        float pull = pullRadius(power);
        return inDanger(pos, target, target.add(0.0, BlackHoleEntity.coreHeight(pull), 0.0), pull);
    }

    /** Same, from a known core and pull radius (clients: the values sent with the visual). */
    public static boolean inDanger(Vec3 pos, Vec3 target, Vec3 core, float pull) {
        return withinDanger(pos, target, pull) || withinDanger(pos, core, pull);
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
