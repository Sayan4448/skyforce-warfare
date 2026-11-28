package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.ground.HydreEntity;
import net.minecraft.world.entity.Entity;

import java.util.function.IntSupplier;

/**
 * Tiny client hook so the minimap can ring the locked target without depending on the weapon module's internals.
 * The weapon module (client side) registers its lock once, e.g. in its FMLClientSetupEvent:
 * <pre>{@code MinimapHooks.setLockedTargetSource(() -> WeaponInput.lockedId);}</pre>
 * The supplier returns the locked entity id, or a negative value when nothing is locked. The Hydre's own SAM lock
 * is read directly from the vehicle (public synced getters).
 */
public final class MinimapHooks {
    private static final IntSupplier NONE = () -> -1;
    private static IntSupplier lockedTarget = NONE;

    /** Called on the client (render thread) by the module that owns the missile lock-on. {@code null} unregisters. */
    public static void setLockedTargetSource(IntSupplier source) {
        lockedTarget = source == null ? NONE : source;
    }

    /** Locked target entity id for the vehicle the local player rides, or -1. */
    static int lockedTargetId(Entity vehicle) {
        int id;
        try {
            id = lockedTarget.getAsInt();
        } catch (RuntimeException e) {
            id = -1; // a faulty source must never break the HUD
        }
        if (id < 0 && vehicle instanceof HydreEntity hydre && hydre.isLocked()) {
            id = hydre.getLockTargetId();
        }
        return id;
    }

    private MinimapHooks() {}
}
