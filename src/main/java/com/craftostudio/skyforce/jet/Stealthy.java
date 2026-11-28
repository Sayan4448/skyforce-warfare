package com.craftostudio.skyforce.jet;

import net.minecraft.world.entity.Entity;

/**
 * A vehicle that radar and missile lock-on acquire more slowly. Common code, no client classes:
 * the weapon module checks it on the target ({@code target instanceof Stealthy s && s.isStealthy()}, or the helpers).
 */
public interface Stealthy {
    /** Lock-on takes this many times longer against a stealthy target (V2 contract: 2x). */
    float LOCK_TIME_FACTOR = 2.0f;

    boolean isStealthy();

    /** True when {@code entity}, or the vehicle it rides, is stealthy. */
    static boolean appliesTo(Entity entity) {
        return entity != null && entity.getRootVehicle() instanceof Stealthy s && s.isStealthy();
    }

    /** Multiplier on lock-on time against {@code entity}: {@link #LOCK_TIME_FACTOR} when stealthy, else 1. */
    static float lockTimeFactor(Entity entity) {
        return appliesTo(entity) ? LOCK_TIME_FACTOR : 1.0f;
    }
}
