package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * A recharge that belongs to the player, not to an item stack or a weapon instance: the time of his last use is kept in
 * his persisted player data, so it survives relog, death and dimension change (vanilla item cooldowns do not). The
 * vanilla item cooldown on {@link #mirror} is only its client mirror (HUD, client gate); the server restores it
 * whenever the client may have lost it.
 */
public record PersistedRecharge(String key, Supplier<Item> mirror, IntSupplier duration) {
    /** Every recharge whose client mirror is restored on login, respawn and dimension change. */
    private static final List<PersistedRecharge> ALL = new ArrayList<>();

    /** Orbital beacon rack: game time of the gunner's last release (key kept from V2 saves). */
    public static final PersistedRecharge BEACON = of("skyforce:beacon_released",
            () -> SkyItems.ORBITAL_BEACON_RACK.get(), OrbitalBeaconRack::rechargeTicks);
    /** Missile strike remote: game time of the last strike called. */
    public static final PersistedRecharge STRIKE = of("skyforce:strike_remote_used",
            () -> SkyItems.STRIKE_REMOTE.get(), () -> StrikeRemoteItem.COOLDOWN);
    /** Missile launcher block, per player (replacing the block must not reset it): salvos and bombs. */
    public static final PersistedRecharge LAUNCHER = of("skyforce:launcher_used",
            () -> SkyItems.MISSILE_LAUNCHER.get(), () -> com.craftostudio.skyforce.launcher.LauncherFire.COOLDOWN);
    /** Missile launcher, cruise and MIRV: same recharge as the space remotes (server config). */
    public static final PersistedRecharge LAUNCHER_HEAVY = of("skyforce:launcher_heavy_used",
            () -> SkyItems.MISSILE_LAUNCHER.get(), com.craftostudio.skyforce.config.SkyConfig::spaceCooldownTicks);

    private static PersistedRecharge of(String key, Supplier<Item> mirror, IntSupplier duration) {
        PersistedRecharge r = new PersistedRecharge(key, mirror, duration);
        ALL.add(r);
        return r;
    }

    /** Ticks left before this player may use it again. */
    public int left(ServerPlayer player) {
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!persisted.contains(key, Tag.TAG_LONG)) return 0;
        long since = gameTime(player) - persisted.getLong(key);
        if (since < 0) return 0; // saved in another world: its clock means nothing here
        long left = duration.getAsInt() - since;
        return left > 0 ? (int) left : 0;
    }

    /** The player used it now: start the recharge and its client mirror. */
    public void start(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG); // a detached new tag when missing
        persisted.putLong(key, gameTime(player));
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        int ticks = duration.getAsInt();
        if (ticks > 0) player.getCooldowns().addCooldown(mirror.get(), ticks);
    }

    /** Re-sends the remaining recharge to the client mirror (the item cooldown), which the client may have lost. */
    public void sync(ServerPlayer player) {
        int left = left(player);
        if (left > 0) player.getCooldowns().addCooldown(mirror.get(), left);
    }

    // Shared by every dimension (derived levels read the overworld's clock).
    private static long gameTime(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    /** A new client player starts with no item cooldowns: restore every mirror. */
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class Sync {
        @SubscribeEvent
        public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncAll(player);
        }

        @SubscribeEvent
        public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncAll(player);
        }

        @SubscribeEvent
        public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) syncAll(player);
        }

        private static void syncAll(ServerPlayer player) {
            for (PersistedRecharge r : ALL) r.sync(player);
        }

        private Sync() {}
    }
}
