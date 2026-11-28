package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/** The Taureau's howitzer: one skyforce:artillery_shell per shot, 100-tick reload, ballistic shell. */
public class Howitzer extends BuiltInGun {
    private static final Map<String, Integer> AMMO = Map.of(SkyForce.MOD_ID + ":artillery_shell", 1);
    public static final int RELOAD_TICKS = 100;
    /** Barrel length from its pivot to the muzzle, and the spawn point just past it. */
    public static final float BARREL_LENGTH = GroundScale.TANK * 4.2f, SPAWN_PAST_MUZZLE = GroundScale.TANK * 0.4f;
    private static final float SHELL_DAMAGE = 30.0f;
    /** tank_cannon has a 64-block attenuation_distance: volume 2 widens the fade to 128 blocks. */
    private static final Holder<SoundEvent> FIRE_SOUND = farSound(SkySounds.TANK_CANNON, 128.0f);

    @Nullable private ArtilleryShellEntity lastShell;

    public Howitzer(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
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
        playFar(FIRE_SOUND, 2.0f, 0.6f + getEntity().level().getRandom().nextFloat() * 0.1f); // deeper than the tank gun
    }

    /** Server: the shell spawned by the last successful {@link #tryFire}. */
    @Nullable
    public ArtilleryShellEntity lastShell() {
        return lastShell;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, 0.0f, BARREL_LENGTH, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return SPAWN_PAST_MUZZLE;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        ArtilleryShellEntity shell = new ArtilleryShellEntity(SkyEntities.ARTILLERY_SHELL.get(), shooter.level());
        shell.setPos(position.x(), position.y(), position.z());
        if (getEntity() instanceof GroundVehicleEntity vehicle) {
            shell.bind(vehicle);
        }
        shell.setDamage(SHELL_DAMAGE);
        shell.shoot(direction.x(), direction.y(), direction.z(), ArtilleryShellEntity.MUZZLE_SPEED, 0.0f);
        lastShell = shell;
        return shell;
    }

    @Override
    public SoundEvent getSound() {
        return SoundEvents.EMPTY;
    }
}
