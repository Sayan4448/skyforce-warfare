package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * V7 skeleton: calls an alien invasion (tripods and drones through a {@link com.craftostudio.skyforce.space.WormholeEntity}).
 * Item {@code skyforce:alien_invasion_remote} (registry.SkyItems). Owned by the aliens module: {@link #launch} is a stub.
 */
public class AlienInvasionRemoteItem extends SpaceRemoteItem {
    /** Danger radius at power 5, before SkyConfig.EXPLOSION_SCALE (placeholder, the aliens module tunes it). */
    public static final float RADIUS_AT_MAX_POWER = 24.0f;

    public AlienInvasionRemoteItem(Properties properties) {
        super(properties);
    }

    @Override
    public float blastRadius(int power) {
        return SpaceBlast.radius(RADIUS_AT_MAX_POWER, power);
    }

    @Override
    protected String descriptionFallback() {
        return "Opens a wormhole: alien tripods and drones invade the target area";
    }

    /** Stub: no launch yet (returns false, so no durability or recharge is spent). */
    @Override
    public boolean launch(ServerLevel level, ServerPlayer user, Vec3 target, int power, boolean cinematic) {
        return false;
    }
}
