package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.InventoryVehicleEntity;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.bullet.BulletEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.entity.weapon.Weapon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;
import java.util.Map;

/**
 * Automatic cannon (FRONT, primary fire key F): one skyforce:jet_bullet tracer per {@link #getCooldown()} ticks, rate-limited on
 * the server by a small token bucket. The long cannon_burst sound plays from the first gun of the slot only.
 */
public abstract class GunWeapon extends SkyWeapon {
    private double tokens;
    private long lastRefill = Long.MIN_VALUE / 2;
    private long lastSound = Long.MIN_VALUE / 2;

    protected GunWeapon(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    /** Item id -> rounds per item. */
    protected abstract Map<String, Integer> ammo();

    protected abstract float damage();

    /** Muzzle velocity in blocks/tick, plus the vehicle speed. */
    protected abstract float velocity();

    protected abstract float spread();

    /** Ticks between two cannon_burst sounds (the sample lasts 1 s). */
    protected int soundInterval() {
        return 18;
    }

    protected float soundVolume() {
        return 1.6f;
    }

    /** Server: last touch on a freshly built round. */
    protected void configure(BulletEntity bullet) {
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.GUN;
    }

    @Override
    public SoundEvent getSound() {
        return SkySounds.CANNON_BURST.get();
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        // Token bucket: 1 round per interval on average, bursts of 2 absorb packet jitter.
        long now = getEntity().level().getGameTime();
        tokens = Math.min(2.0, tokens + (now - lastRefill) / (double) Math.max(1, getCooldown()));
        lastRefill = now;
        if (tokens < 1.0 || !spentAmmo(ammo(), 1)) return;
        tokens -= 1.0;

        // Only the first gun of the slot plays the (long) burst sound, at most once per soundInterval.
        SoundEvent sound = null;
        List<Weapon> slotWeapons = getEntity() instanceof InventoryVehicleEntity v ? v.getWeapons().get(getSlot()) : null;
        if (slotWeapons != null && !slotWeapons.isEmpty() && slotWeapons.get(0) == this && now - lastSound >= soundInterval()) {
            lastSound = now;
            sound = getSound();
        }
        spawn(gunner, trusted(direction, aimDirection(), 20.0f), 1, true, sound, soundVolume());
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        // skyforce:jet_bullet: same class as IA's bullet, synced every 2 ticks instead of 10 (smoother fast tracers).
        BulletEntity bullet = SkyEntities.JET_BULLET.get().create(shooter.level());
        if (bullet == null) return null;
        bullet.setPos(position.x(), position.y(), position.z()); // owner set by spawn(): see WeaponRules
        bullet.setDamage(damage());
        bullet.shoot(direction.x(), direction.y(), direction.z(), velocity(), spread());
        configure(bullet);
        return bullet;
    }
}
