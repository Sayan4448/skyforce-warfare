package com.craftostudio.skyforce.weapon;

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
 * Orbital beacon rack (DROP, right click when selected, fresh press only). Releases a {@link BeaconEntity} that calls
 * an orbital strike where it lands, owned by the gunner. 1 skyforce:orbital_beacon per drop, 30 s recharge.
 * <p>
 * The recharge is the gunner's vanilla item cooldown on the rack item: it is server state that survives swapping
 * the rack in and out of the slot (a weapon instance does not), it is set only when a beacon really left, and vanilla
 * syncs it to the gunner's client for the HUD.
 */
public class OrbitalBeaconRack extends BombRack {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:orbital_beacon", 1);
    /** Recharge after a release, in ticks (the gunner's item cooldown on the rack). */
    public static final int COOLDOWN = 600;
    /** Client anti double-click only: a refused attempt (no ammo) must not lock the rack for the whole recharge. */
    public static final int CLIENT_GUARD = 20;

    public OrbitalBeaconRack(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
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
        return !gunner.getCooldowns().isOnCooldown(SkyItems.ORBITAL_BEACON_RACK.get());
    }

    // The per-player item cooldown is the gate (see class doc); a per-instance timer would also start on a failed
    // (no ammo) attempt and leave the HUD showing "ready" while the server refuses.
    @Override
    protected boolean serverReady() {
        return true;
    }

    @Override
    protected void onReleased(ServerPlayer gunner) {
        gunner.getCooldowns().addCooldown(SkyItems.ORBITAL_BEACON_RACK.get(), COOLDOWN);
        gunner.displayClientMessage(Component.translatable("message.skyforce.beacon.away").withStyle(ChatFormatting.GOLD), true);
    }

    @Nullable
    @Override
    protected Entity createStore(Level level) {
        return SkyEntities.ORBITAL_BEACON.get().create(level);
    }
}
