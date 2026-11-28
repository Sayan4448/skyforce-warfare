package com.craftostudio.skyforce.weapon;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * What a skyforce weapon is for, which decides how it is fired: guns on the primary fire key, secondaries on the
 * secondary fire key (one group selected at a time, switched with the next-weapon key), flares on their own key.
 * {@link #cooldown} is the client-side time between two shots of the whole group (its launchers fire in turn).
 */
public enum WeaponGroup {
    GUN(false, 0, "hud.skyforce.guns", "Guns"),
    MISSILES(true, MissileLauncher.COOLDOWN, "hud.skyforce.missiles", "Missiles"),
    ROCKETS(true, RocketPod.COOLDOWN, "hud.skyforce.rockets", "Rockets"),
    BOMBS(true, BombRack.COOLDOWN, "hud.skyforce.bombs", "Bombs"),
    CLUSTER(true, ClusterBombRack.COOLDOWN, "hud.skyforce.cluster_bombs", "Cluster bombs"),
    // The real recharge (OrbitalBeaconRack.rechargeTicks) is persisted on the server, mirrored by the item cooldown.
    BEACON(true, OrbitalBeaconRack.CLIENT_GUARD, "hud.skyforce.orbital_beacon", "Orbital beacon"),
    FLARES(false, FlareLauncher.COOLDOWN, "hud.skyforce.flares", "Flares [%s]"),
    /** No group: the skyforce air input handler never fires it (default of {@link SkyWeapon#group}). */
    NONE(false, 0, "hud.skyforce.none", "None");

    private final boolean secondary;
    private final int cooldown;
    private final String langKey;
    private final String fallback;

    WeaponGroup(boolean secondary, int cooldown, String langKey, String fallback) {
        this.secondary = secondary;
        this.cooldown = cooldown;
        this.langKey = langKey;
        this.fallback = fallback;
    }

    /** Fired with the secondary fire key when selected. */
    public boolean isSecondary() {
        return secondary;
    }

    public int cooldown() {
        return cooldown;
    }

    public String langKey() {
        return langKey;
    }

    /** Display name; English when the language file lacks the key (never a raw key on screen). */
    public MutableComponent displayName(Object... args) {
        return Component.translatableWithFallback(langKey, fallback, args);
    }

    /** Released downwards, never while the vehicle is on the ground. */
    public boolean isDrop() {
        return this == BOMBS || this == CLUSTER || this == BEACON;
    }
}
