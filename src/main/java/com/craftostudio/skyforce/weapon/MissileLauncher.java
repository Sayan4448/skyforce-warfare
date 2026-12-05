package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Missile pod (FRONT, secondary fire key C when selected). 1 skyforce:missile = 1 shot; homes on the pilot's lock. */
public class MissileLauncher extends SkyWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:missile", 1);
    public static final int COOLDOWN = 30; // 1.5 s
    public static final int MAX_SALVO = 4;
    /** Missiles per shot asked by each gunner (mouse wheel), 1 when absent. Server thread only. */
    private static final Map<UUID, Integer> SALVO = new HashMap<>();
    private static final float LAUNCH_SPEED = 1.6f;
    private static final float DAMAGE = 8.0f;

    @Nullable private Entity launchTarget; // server, only during serverFire

    public MissileLauncher(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    /** C2S (untrusted): clamped to 1..{@link #MAX_SALVO}; each missile still costs one ammo in {@link #serverFire}. */
    public static void setSalvo(ServerPlayer gunner, int count) {
        SALVO.put(gunner.getUUID(), Mth.clamp(count, 1, MAX_SALVO));
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.MISSILES;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return modelPoint(0.0f, -0.3f, 0.6f); // the missile hangs under the mount point
    }

    @Override
    protected float getBarrelLength() {
        return modelLength(0.4f);
    }

    @Override
    public SoundEvent getSound() {
        return SkySounds.MISSILE_LAUNCH.get();
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        if (!serverReady()) return;
        int want = SALVO.getOrDefault(gunner.getUUID(), 1), n = 0;
        while (n < want && spentAmmo(AMMO, 1)) n++; // min(salvo, ammo)
        if (n == 0) return;
        Vector3f dir = trusted(direction, aimDirection(), 20.0f);
        launchTarget = Targeting.lockedTarget(getEntity(), dir, gunner); // null = flies straight
        try {
            // fanned out a little so the missiles of a salvo do not overlap
            for (int i = 0; i < n; i++) spawn(gunner, new Vector3f(dir).rotateY((i - (n - 1) * 0.5f) * 0.05f), 1, true, getSound(), 2.0f);
        } finally {
            launchTarget = null;
        }
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        MissileEntity missile = SkyEntities.MISSILE.get().create(shooter.level());
        if (missile == null) return null;
        missile.setPos(position.x(), position.y(), position.z());
        missile.setDamage(DAMAGE);
        missile.shoot(direction.x(), direction.y(), direction.z(), LAUNCH_SPEED, 0.0f);
        missile.setTarget(launchTarget);
        return missile;
    }
}
