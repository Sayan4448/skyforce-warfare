package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.Entities;
import immersive_aircraft.config.Config;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.bullet.BulletEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.entity.weapon.BulletWeapon;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Built-in coaxial machine gun: fast IA bullets fed by gunpowder, like IA's rotary cannon
 * (Config gunpowderAmmunition: 1 gunpowder = 100 units = 25 rounds). Free for creative pilots.
 */
public class CoaxGun extends BulletWeapon {
    public static final int COST = 4;     // ammo units per round
    public static final int INTERVAL = 3; // ticks between rounds (client rate)
    private static final int SOUND_EVERY = 6; // the sound is a ~1 s burst: replay it every few rounds

    private long lastFire = -1000;
    private int shots;

    public CoaxGun(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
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

    /** Server only. Fires one round if the rate and gunpowder allow it. */
    public boolean tryFire(Vector3f direction) {
        VehicleEntity vehicle = getEntity();
        if (vehicle.level().isClientSide) {
            return false;
        }
        long now = vehicle.level().getGameTime();
        // one tick of slack for network jitter
        if (now - lastFire < INTERVAL - 1 || !spentAmmo(Config.getInstance().gunpowderAmmunition, COST)) {
            return false;
        }
        if (now - lastFire > INTERVAL + 2) {
            shots = 0; // new burst: start with the sound
        }
        lastFire = now;
        super.fire(new Vector3f(direction).normalize());
        shots++;
        return true;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, 0.0f, 0.8f, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return 0.3f;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        BulletEntity bullet = new BulletEntity(Entities.BULLET.get(), shooter.level());
        bullet.setPos(position.x(), position.y(), position.z());
        bullet.setOwner(GroundVehicleEntity.attacker(getEntity()));
        bullet.setDamage(Config.getInstance().rotaryCannonDamage * 0.8f);
        bullet.shoot(direction.x(), direction.y(), direction.z(), 4.0f, 1.5f);
        return bullet;
    }

    @Override
    public SoundEvent getSound() {
        return shots % SOUND_EVERY == 0 ? SkySounds.MACHINE_GUN.get() : SoundEvents.EMPTY;
    }
}
