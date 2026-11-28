package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.WeaponRules;
import immersive_aircraft.config.Config;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.bullet.BulletEntity;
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

/**
 * One barrel of the Hydre's twin autocannon: fast skyforce:jet_bullet tracers fed by gunpowder (1 gunpowder = 25 rounds,
 * shared by the two barrels). The two barrels fire in turn from one ammo pool, so neither can run dry while the other
 * still holds loaded rounds; the Hydre bursts the rounds that pass near an aircraft.
 */
public class FlakGun extends BuiltInGun {
    public static final int COST = 4;      // ammo units per round
    public static final int INTERVAL = 4;  // ticks between two rounds of one barrel (barrels alternate: 10 rounds/s)
    public static final float BARREL_LENGTH = GroundScale.TANK * 2.0f;
    private static final float SPEED = 5.0f;  // blocks/tick, plus the vehicle speed
    private static final float SPREAD = 0.6f;
    private static final float DAMAGE = 4.0f;
    private static final int SOUND_EVERY = 5; // cannon_burst.ogg lasts 1 s = 5 rounds of one barrel
    private static final Holder<SoundEvent> BURST_SOUND = farSound(SkySounds.CANNON_BURST, 48.0f);

    private final float barrelX;
    /** The barrel whose ammo pool this one draws from; null: this barrel holds the shared pool. */
    @Nullable private final FlakGun feeder;
    private int shots;
    @Nullable private BulletEntity lastBullet;

    /**
     * barrelX: barrel offset in the guns' space (+X = left). feeder: the barrel holding the shared ammo (null for that
     * barrel itself, which also plays the burst sound).
     */
    public FlakGun(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot, float barrelX, @Nullable FlakGun feeder) {
        super(entity, stack, mount, slot);
        this.barrelX = barrelX;
        this.feeder = feeder;
    }

    @Override
    protected int minInterval() {
        return INTERVAL - 1; // one tick of slack for network jitter
    }

    // The Hydre's entity events already draw each barrel's flash and smoke.
    @Override
    protected double muzzleResponseRange() {
        return 0.0;
    }

    @Override
    protected boolean takeAmmo() {
        return feeder != null ? feeder.takeAmmo() : spentAmmo(Config.getInstance().gunpowderAmmunition, COST);
    }

    @Override
    protected void beforeShot(long sinceLast) {
        if (sinceLast > INTERVAL * 2) {
            shots = 0; // new burst: start with the sound
        }
    }

    @Override
    protected void afterShot() {
        if (feeder == null && shots % SOUND_EVERY == 0) {
            // lighter and higher than the jet gun; volume 3 = heard over 48 blocks (cannon_burst has no attenuation_distance)
            playFar(BURST_SOUND, 3.0f, 1.15f + getEntity().level().getRandom().nextFloat() * 0.1f);
        }
        shots++;
    }

    /** Server: the round spawned by the last successful {@link #tryFire}. */
    @Nullable
    public BulletEntity lastBullet() {
        return lastBullet;
    }

    public float barrelX() {
        return barrelX;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(barrelX, 0.0f, BARREL_LENGTH, 1.0f);
    }

    @Override
    protected float getBarrelLength() {
        return GroundScale.TANK * 0.2f;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        // skyforce:jet_bullet: IA's bullet class synced every 2 ticks (smooth tracers), covered by WeaponRules
        BulletEntity bullet = new BulletEntity(SkyEntities.JET_BULLET.get(), shooter.level());
        bullet.setPos(position.x(), position.y(), position.z());
        VehicleEntity vehicle = getEntity();
        WeaponRules.bind(bullet, vehicle, vehicle.getGunner(0) instanceof Player p ? p : null);
        bullet.setDamage(DAMAGE);
        bullet.shoot(direction.x(), direction.y(), direction.z(), SPEED, SPREAD);
        lastBullet = bullet;
        return bullet;
    }

    // BulletWeapon's own sound has the 16-block reach; afterShot plays the burst sound instead.
    @Override
    public SoundEvent getSound() {
        return SoundEvents.EMPTY;
    }
}
