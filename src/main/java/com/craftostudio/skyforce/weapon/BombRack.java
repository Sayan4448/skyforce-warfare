package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/** Bomb rack (DROP, right click when selected). 1 skyforce:bomb = 1 drop, 0.5 s between drops. */
public class BombRack extends SkyWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:bomb", 1);
    public static final int COOLDOWN = 10;

    public BombRack(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, -0.6f, 0.0f, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return 0.0f;
    }

    @Override
    public SoundEvent getSound() {
        return SoundEvents.DISPENSER_LAUNCH;
    }

    @Override
    protected Vector3f aimDirection() {
        return mountToWorld(0.0f, -1.0f, 0.0f);
    }

    // A bomb released on the runway would spawn in the ground and blow up the aircraft.
    @Override
    public void clientFire(int index) {
        if (!getEntity().onGround()) super.clientFire(index);
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        if (getEntity().onGround() || !serverReady() || !spentAmmo(AMMO, 1)) return;
        spawn(gunner, aimDirection(), 1, false, getSound(), 1.0f); // the client direction is not needed
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        BombEntity bomb = SkyEntities.BOMB.get().create(shooter.level());
        if (bomb == null) return null;
        bomb.setPos(position.x(), position.y(), position.z());
        bomb.setDeltaMovement(direction.x() * 0.1, direction.y() * 0.1, direction.z() * 0.1); // + vehicle speed
        return bomb;
    }
}
