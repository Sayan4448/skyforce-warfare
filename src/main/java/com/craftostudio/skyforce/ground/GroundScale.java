package com.craftostudio.skyforce.ground;

/**
 * V3 scale factors (V3 contract §0, "on est trop grand"): models, seats, pivots, muzzles, hit boxes and every
 * geometry constant of the code are the V1/V2 contract values times S. Constants are written as {@code S * v2Value}
 * so they can be checked against the contracts.
 */
public final class GroundScale {
    /** Rhino, Hydre, Taureau. */
    public static final float TANK = 1.5f;
    /** Mule. */
    public static final float JEEP = 1.25f;

    private GroundScale() {}
}
