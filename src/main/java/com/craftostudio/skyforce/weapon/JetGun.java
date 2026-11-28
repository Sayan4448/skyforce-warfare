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

/** Fast-firing nose cannon (FRONT, left click). 1 gunpowder = 24 rounds, about 10 rounds per second. */
public class JetGun extends SkyWeapon {
    private static final Map<String, Integer> AMMO = Map.of("minecraft:gunpowder", 24);
    private static final int INTERVAL = 2;          // ticks between rounds
    private static final float DAMAGE = 4.0f;
    private static final float VELOCITY = 5.0f;     // blocks/tick, plus the vehicle speed
    private static final float SPREAD = 0.75f;
    private static final int SOUND_INTERVAL = 18;   // cannon_burst.ogg lasts 1 s

    private double tokens;
    private long lastRefill = Long.MIN_VALUE / 2;
    private long lastSound = Long.MIN_VALUE / 2;

    public JetGun(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return INTERVAL;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, 0.0f, 0.4f, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return 0.6f;
    }

    @Override
    public SoundEvent getSound() {
        return SkySounds.CANNON_BURST.get();
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        // Token bucket: 1 round per INTERVAL on average, bursts of 2 absorb packet jitter.
        long now = getEntity().level().getGameTime();
        tokens = Math.min(2.0, tokens + (now - lastRefill) / (double) INTERVAL);
        lastRefill = now;
        if (tokens < 1.0 || !spentAmmo(AMMO, 1)) return;
        tokens -= 1.0;

        // Only the first gun of the slot plays the (long) burst sound, at most once per second.
        SoundEvent sound = null;
        List<Weapon> slotWeapons = getEntity() instanceof InventoryVehicleEntity v ? v.getWeapons().get(getSlot()) : null;
        if (slotWeapons != null && !slotWeapons.isEmpty() && slotWeapons.get(0) == this && now - lastSound >= SOUND_INTERVAL) {
            lastSound = now;
            sound = getSound();
        }
        spawn(gunner, trusted(direction, aimDirection(), 20.0f), 1, true, sound, 1.6f);
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        // skyforce:jet_bullet: same class as IA's bullet, synced every 2 ticks instead of 10 (smoother fast tracers).
        BulletEntity bullet = SkyEntities.JET_BULLET.get().create(shooter.level());
        if (bullet == null) return null;
        bullet.setPos(position.x(), position.y(), position.z()); // owner set by spawn(): see WeaponRules
        bullet.setDamage(DAMAGE);
        bullet.shoot(direction.x(), direction.y(), direction.z(), VELOCITY, SPREAD);
        return bullet;
    }
}
