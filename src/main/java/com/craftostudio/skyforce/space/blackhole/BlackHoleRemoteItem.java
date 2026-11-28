package com.craftostudio.skyforce.space.blackhole;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Opens a black hole above the target: it pulls everything in, then collapses. Item {@code skyforce:black_hole_remote} (registry.SkyItems). STUB from the architect: everything shared (power 1-5,
 * targeting, persisted recharge, durability, danger zone, tooltip, action bar) is in {@link SpaceRemoteItem}; the
 * blackhole-mothership module writes {@link #launch} (and may tune {@link #RADIUS_AT_MAX_POWER} / {@link #blastRadius}).
 */
public class BlackHoleRemoteItem extends SpaceRemoteItem {
    /** Blast radius at power 5, before SkyConfig.EXPLOSION_SCALE. */
    public static final float RADIUS_AT_MAX_POWER = 14.0f;

    public BlackHoleRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public float blastRadius(int power) {
        return SpaceBlast.radius(RADIUS_AT_MAX_POWER, power);
    }

    @Override
    protected String descriptionFallback() {
        return "Opens a black hole above the target: it pulls everything in, then collapses";
    }

    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        // PLACEHOLDER (architect): a plain SpaceBlast on the target so the remote can be tested before the blackhole-mothership
        // module lands. The module replaces this with its weapon entity (owned by the user), which calls SpaceBlast on impact.
        SpaceBlast.start(level, target, user, null, power, SpaceBlast.spec(RADIUS_AT_MAX_POWER).style(SpaceBlast.STYLE_VOID)
                .sound(SkySounds.BLACK_HOLE_COLLAPSE.get(), 10.0f, 0.9f, 2.0f).knockback(0.0f));
        return true;
    }
}
