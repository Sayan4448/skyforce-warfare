package com.craftostudio.skyforce.weapon;

/**
 * What a skyforce weapon is for, which decides how it is fired: guns on left click, secondaries on right click (one
 * group selected at a time, switched with the wheel or the next-weapon key), flares on their own key.
 * {@link #cooldown} is the client-side time between two shots of the whole group (its launchers fire in turn).
 */
public enum WeaponGroup {
    GUN(false, 0, "hud.skyforce.guns"),
    MISSILES(true, MissileLauncher.COOLDOWN, "hud.skyforce.missiles"),
    ROCKETS(true, RocketPod.COOLDOWN, "hud.skyforce.rockets"),
    BOMBS(true, BombRack.COOLDOWN, "hud.skyforce.bombs"),
    CLUSTER(true, ClusterBombRack.COOLDOWN, "hud.skyforce.cluster_bombs"),
    // The real recharge (OrbitalBeaconRack.rechargeTicks) is persisted on the server, mirrored by the item cooldown.
    BEACON(true, OrbitalBeaconRack.CLIENT_GUARD, "hud.skyforce.orbital_beacon"),
    FLARES(false, FlareLauncher.COOLDOWN, "hud.skyforce.flares"),
    /** No group: the skyforce air input handler never fires it (default of {@link SkyWeapon#group}). */
    NONE(false, 0, "hud.skyforce.none");

    private final boolean secondary;
    private final int cooldown;
    private final String langKey;

    WeaponGroup(boolean secondary, int cooldown, String langKey) {
        this.secondary = secondary;
        this.cooldown = cooldown;
        this.langKey = langKey;
    }

    /** Fired with the use key (right click) when selected. */
    public boolean isSecondary() {
        return secondary;
    }

    public int cooldown() {
        return cooldown;
    }

    public String langKey() {
        return langKey;
    }

    /** Released downwards, never while the vehicle is on the ground. */
    public boolean isDrop() {
        return this == BOMBS || this == CLUSTER || this == BEACON;
    }
}
