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
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/** Built-in tank main gun (slot -1): one tank_shell per shot from the vehicle inventory, free for creative pilots. */
public class TankCannon extends BuiltInGun {
    private static final Map<String, Integer> AMMO = Map.of(SkyForce.MOD_ID + ":tank_shell", 1);
    private static final float SHELL_SPEED = 3.0f;
    private static final float SHELL_DAMAGE = 15.0f;
    /** Heard up to the 64 blocks of tank_cannon's attenuation_distance (see {@link #farSound}). */
    private static final Holder<SoundEvent> CANNON_SOUND = farSound(SkySounds.TANK_CANNON, 64.0f);

    public TankCannon(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    protected int minInterval() {
        return RhinoEntity.RELOAD_TICKS;
    }

    @Override
    protected boolean takeAmmo() {
        return spentAmmo(AMMO, 1);
    }

    @Override
    protected void afterShot() {
        playFar(CANNON_SOUND, 1.0f, 0.9f + getEntity().level().getRandom().nextFloat() * 0.2f);
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, 0.0f, RhinoEntity.BARREL_LENGTH, 1.0f);
    }

    // spawn point past the muzzle
    @Override
    protected float getBarrelLength() {
        return GroundScale.TANK * 0.6f;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        ShellEntity shell = new ShellEntity(SkyEntities.TANK_SHELL.get(), shooter.level());
        shell.setPos(position.x(), position.y(), position.z());
        if (getEntity() instanceof GroundVehicleEntity vehicle) {
            shell.bind(vehicle);
        }
        shell.setDamage(SHELL_DAMAGE);
        shell.shoot(direction.x(), direction.y(), direction.z(), SHELL_SPEED, 0.0f);
        return shell;
    }

    // BulletWeapon's own sound has the 16-block reach; afterShot plays the cannon sound instead.
    @Override
    public SoundEvent getSound() {
        return SoundEvents.EMPTY;
    }
}
