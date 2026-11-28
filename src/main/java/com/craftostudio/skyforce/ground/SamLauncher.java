package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.MissileEntity;
import com.craftostudio.skyforce.weapon.MissileLauncher;
import com.craftostudio.skyforce.weapon.WeaponRules;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/**
 * The Hydre's surface-to-air launchers: one skyforce:missile per shot, fired from the left and right rails in turn,
 * homing on the Hydre's lock (weapon.MissileEntity does the guidance, flare decoys and proximity fuse).
 */
public class SamLauncher extends BuiltInGun {
    private static final Map<String, Integer> AMMO = Map.of(SkyForce.MOD_ID + ":missile", 1);
    public static final int RELOAD_TICKS = MissileLauncher.COOLDOWN;
    /** Rail offset from the launcher mount, along the turret's X axis (+X = left). */
    public static final float RAIL_X = GroundScale.TANK * 1.0f;
    private static final float LAUNCH_SPEED = 1.6f;
    private static final float DAMAGE = 8.0f;
    private static final Holder<SoundEvent> LAUNCH_SOUND = farSound(SkySounds.MISSILE_LAUNCH, 48.0f);

    private int side = 1; // +1 = left rail
    @Nullable private Entity target;
    @Nullable private Player gunner;

    public SamLauncher(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    /** Server: launches from the next rail toward {@code direction}, homing on {@code target} (null = straight). */
    public boolean launch(Vector3f direction, @Nullable Entity target, @Nullable Player gunner) {
        this.target = target;
        this.gunner = gunner;
        try {
            return tryFire(direction);
        } finally {
            this.target = null;
            this.gunner = null;
        }
    }

    /** The rail the next missile leaves from: +1 left, -1 right. */
    public int nextSide() {
        return side;
    }

    @Override
    protected int minInterval() {
        return RELOAD_TICKS;
    }

    @Override
    protected boolean takeAmmo() {
        return spentAmmo(AMMO, 1);
    }

    @Override
    protected void afterShot() {
        side = -side;
        // volume 3 = heard over 48 blocks (missile_launch has no attenuation_distance)
        playFar(LAUNCH_SOUND, 3.0f, 0.85f + getEntity().level().getRandom().nextFloat() * 0.1f);
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(side * RAIL_X, 0.0f, 0.0f, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return GroundScale.TANK * 0.8f;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        MissileEntity missile = new MissileEntity(SkyEntities.MISSILE.get(), shooter.level());
        missile.setPos(position.x(), position.y(), position.z());
        WeaponRules.bind(missile, getEntity(), gunner);
        missile.setDamage(DAMAGE);
        missile.shoot(direction.x(), direction.y(), direction.z(), LAUNCH_SPEED, 0.0f);
        missile.setTarget(target);
        return missile;
    }

    @Override
    public SoundEvent getSound() {
        return SoundEvents.EMPTY;
    }
}
