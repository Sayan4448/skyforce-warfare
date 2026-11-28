package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.entity.weapon.BulletWeapon;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/** Built-in tank main gun (slot -1): one tank_shell per shot from the vehicle inventory, free for creative pilots. */
public class TankCannon extends BulletWeapon {
    private static final Map<String, Integer> AMMO = Map.of(SkyForce.MOD_ID + ":tank_shell", 1);
    private static final float SHELL_SPEED = 3.0f;
    private static final float SHELL_DAMAGE = 15.0f;
    /**
     * SkySounds registers variable-range events, which the server only sends to players within 16 blocks.
     * A direct fixed-range copy (same id, so the same sounds.json entry) reaches the 64 blocks of its attenuation_distance.
     */
    private static final float SOUND_RANGE = 64.0f;
    private static final Holder<SoundEvent> CANNON_SOUND = Holder.direct(SoundEvent.createFixedRangeEvent(SkySounds.TANK_CANNON.getId(), SOUND_RANGE));

    private long lastFire = -1000;

    public TankCannon(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public void tick() {
    }

    // Fired through GroundFireMessage, never by IA's use key.
    @Override
    public void clientFire(int index) {
    }

    // IA's FireMessage entry point: ignored, so a forged packet can neither fire nor pick the direction.
    @Override
    public void fire(Vector3f direction) {
    }

    /** Server only. Fires if reloaded and a shell is available; returns whether it fired. */
    public boolean tryFire(Vector3f direction) {
        VehicleEntity vehicle = getEntity();
        if (vehicle.level().isClientSide) {
            return false;
        }
        long now = vehicle.level().getGameTime();
        if (now - lastFire < RhinoEntity.RELOAD_TICKS || !spentAmmo(AMMO, 1)) {
            return false;
        }
        lastFire = now;
        super.fire(new Vector3f(direction).normalize()); // super mutates the vector
        if (!vehicle.isSilent()) {
            vehicle.level().playSeededSound(null, vehicle.getX(), vehicle.getY(), vehicle.getZ(), CANNON_SOUND, vehicle.getSoundSource(),
                    1.0f, 0.9f + vehicle.level().getRandom().nextFloat() * 0.2f, vehicle.level().getRandom().nextLong());
        }
        return true;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, 0.0f, 2.8f, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return 0.6f;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        ShellEntity shell = new ShellEntity(SkyEntities.TANK_SHELL.get(), shooter.level());
        shell.setPos(position.x(), position.y(), position.z());
        shell.setOwner(GroundVehicleEntity.attacker(getEntity()));
        shell.setDamage(SHELL_DAMAGE);
        shell.shoot(direction.x(), direction.y(), direction.z(), SHELL_SPEED, 0.0f);
        return shell;
    }

    // BulletWeapon's own sound has the 16-block reach; tryFire plays the cannon sound instead.
    @Override
    public SoundEvent getSound() {
        return SoundEvents.EMPTY;
    }
}
