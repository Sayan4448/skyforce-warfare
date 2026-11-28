package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Orbital beacon rack (DROP, secondary fire key C when selected, fresh press only). Releases a {@link BeaconEntity} that calls
 * an orbital strike where it lands, owned by the gunner. 1 skyforce:orbital_beacon per drop, {@link #rechargeTicks}
 * recharge.
 * <p>
 * The recharge belongs to the gunner, not to the rack ({@link PersistedRecharge#BEACON}): it survives swapping the rack
 * out of the slot, relog, death and dimension change. It is set only when a beacon really left. The vanilla item
 * cooldown on the rack item is only its client mirror (HUD, client gate).
 */
public class OrbitalBeaconRack extends BombRack {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:orbital_beacon", 1);
    /** Minimum recharge after a release, in ticks. */
    public static final int COOLDOWN = 600;
    /** Client anti double-click only: a refused attempt (no ammo) must not lock the rack for the whole recharge. */
    public static final int CLIENT_GUARD = 20;

    public OrbitalBeaconRack(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    /**
     * Recharge after a release, in ticks: {@link #COOLDOWN}, or the orbital remote's cooldown when the server sets it
     * longer (the beacon is a second way to call a strike, it must not be cheaper). Server config, synced to clients.
     */
    public static int rechargeTicks() {
        try {
            return Math.max(COOLDOWN, SkyConfig.ORBITAL_COOLDOWN_TICKS.get());
        } catch (IllegalStateException notLoaded) {
            return COOLDOWN;
        }
    }

    /** Server: ticks left on this player's beacon recharge. */
    public static int rechargeLeft(ServerPlayer player) {
        return PersistedRecharge.BEACON.left(player);
    }

    @Override
    public int getCooldown() {
        return CLIENT_GUARD;
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.BEACON;
    }

    @Override
    protected Map<String, Integer> ammo() {
        return AMMO;
    }

    @Override
    protected boolean canRelease(ServerPlayer gunner) {
        int left = rechargeLeft(gunner);
        if (left <= 0) return true;
        // The client thought it was ready: its mirror was lost (relog, respawn, dimension change). Restore it.
        gunner.getCooldowns().addCooldown(SkyItems.ORBITAL_BEACON_RACK.get(), left);
        gunner.displayClientMessage(Component.translatable("message.skyforce.orbital.cooldown", (left + 19) / 20)
                .withStyle(ChatFormatting.YELLOW), true);
        return false;
    }

    // The persisted per-player recharge is the gate (see class doc); a per-instance timer would also start on a failed
    // (no ammo) attempt and leave the HUD showing "ready" while the server refuses.
    @Override
    protected boolean serverReady() {
        return true;
    }

    @Override
    protected void onReleased(ServerPlayer gunner) {
        PersistedRecharge.BEACON.start(gunner);
        gunner.displayClientMessage(Component.translatable("message.skyforce.beacon.away").withStyle(ChatFormatting.GOLD), true);
    }

    @Nullable
    @Override
    protected Entity createStore(Level level) {
        return SkyEntities.ORBITAL_BEACON.get().create(level);
    }
}
