package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/**
 * Bomb rack (DROP, secondary fire key C when selected). 1 skyforce:bomb = 1 drop, 0.5 s between drops.
 * Base of every dropped store: subclasses change the ammo, the cooldown and the entity released.
 */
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
    public WeaponGroup group() {
        return WeaponGroup.BOMBS;
    }

    /** Item id -> stores per item. */
    protected Map<String, Integer> ammo() {
        return AMMO;
    }

    /** Server: extra release condition, checked before cooldown and ammo. */
    protected boolean canRelease(ServerPlayer gunner) {
        return true;
    }

    /** Server: called once a store has left the rack. */
    protected void onReleased(ServerPlayer gunner) {
    }

    /** Server: the store to release (position and velocity are set by the caller). */
    @Nullable
    protected Entity createStore(Level level) {
        return SkyEntities.BOMB.get().create(level);
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return modelPoint(0.0f, -0.6f, 0.0f);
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

    // A store released on the runway would spawn in the ground and blow up the aircraft.
    @Override
    public void clientFire(int index) {
        if (!getEntity().onGround()) super.clientFire(index);
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        if (getEntity().onGround() || !canRelease(gunner) || !serverReady() || !spentAmmo(ammo(), 1)) return;
        spawn(gunner, aimDirection(), 1, false, getSound(), 1.0f); // the client direction is not needed
        onReleased(gunner);
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        Entity store = createStore(shooter.level());
        if (store == null) return null;
        store.setPos(position.x(), position.y(), position.z());
        store.setDeltaMovement(direction.x() * 0.1, direction.y() * 0.1, direction.z() * 0.1); // + vehicle speed
        return store;
    }
}
