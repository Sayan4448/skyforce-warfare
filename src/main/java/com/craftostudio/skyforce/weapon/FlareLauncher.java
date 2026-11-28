package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/** Countermeasure dispenser (DROP, key G). 1 flare cartridge = 1 salvo of 2-4 flares, 3 s cooldown. */
public class FlareLauncher extends SkyWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:flare_cartridge", 1);
    public static final int COOLDOWN = 60;

    public FlareLauncher(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.FLARES;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, -0.2f, 0.0f, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return 0.0f;
    }

    @Override
    public SoundEvent getSound() {
        return SkySounds.FLARE_LAUNCH.get();
    }

    @Override
    protected Vector3f aimDirection() {
        return mountToWorld(0.0f, -1.0f, 0.0f);
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        if (!serverReady() || !spentAmmo(AMMO, 1)) return;
        spawn(gunner, aimDirection(), 2 + getEntity().level().random.nextInt(3), false, getSound(), 1.5f);
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        FlareEntity flare = SkyEntities.FLARE.get().create(shooter.level());
        if (flare == null) return null;
        RandomSource r = shooter.level().random;
        flare.setPos(position.x(), position.y(), position.z());
        // Spread the salvo sideways and down from the aircraft, plus its speed (added by spawn()).
        Vector3f side = getEntity().getRightDirection();
        float s = (r.nextFloat() - 0.5f) * 0.7f;
        flare.setDeltaMovement(direction.x() * 0.3 + side.x() * s, direction.y() * 0.3 + side.y() * s + 0.05, direction.z() * 0.3 + side.z() * s);
        return flare;
    }
}
