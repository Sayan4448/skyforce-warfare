package com.craftostudio.skyforce.jet;

/**
 * Marker for stealth vehicles (Corbeau): missile seekers and radars need twice as long to lock on.
 * Checked with {@code instanceof} on the target and on its root vehicle (see weapon.Targeting#isStealthy).
 */
public interface Stealthy {
}
