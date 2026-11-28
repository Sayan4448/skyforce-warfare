package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.entity.weapon.BulletWeapon;
import immersive_aircraft.network.s2c.FireResponse;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.RegistryObject;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Base of the guns built into ground vehicles (negative slot, not in IA's weapon list, drawn by the vehicle model).
 * They fire only through {@link GroundFireMessage} -> {@link #tryFire}: IA's own entry points are no-ops, so a forged IA
 * FireMessage can neither fire them nor choose the direction. Rate and ammo are checked here, on the server.
 */
public abstract class BuiltInGun extends BulletWeapon {
    /** IA's FireResponse only spawns unforced particles, which clients drop past 32 blocks: send it no farther. */
    protected static final double MUZZLE_RESPONSE_RANGE = 48.0;

    private long lastFire = -1000;

    protected BuiltInGun(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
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

    /** Minimum server ticks between two shots of this gun. */
    protected abstract int minInterval();

    /** Takes the ammo of one shot (always succeeds for a creative pilot); false when empty. */
    protected abstract boolean takeAmmo();

    /** Just before a shot, with the ticks since the previous one. */
    protected void beforeShot(long sinceLast) {
    }

    /** Just after a shot. */
    protected void afterShot() {
    }

    /**
     * Distance within which players get IA's FireResponse (small muzzle flame and smoke); 0 = never, for a gun whose
     * vehicle draws its own muzzle effects through entity events.
     */
    protected double muzzleResponseRange() {
        return MUZZLE_RESPONSE_RANGE;
    }

    /** Server only. Fires if the rate and the ammo allow it; returns whether it fired. */
    public boolean tryFire(Vector3f direction) {
        VehicleEntity vehicle = getEntity();
        if (vehicle.level().isClientSide) {
            return false;
        }
        long now = vehicle.level().getGameTime();
        if (now - lastFire < minInterval() || !takeAmmo()) {
            return false;
        }
        beforeShot(now - lastFire);
        lastFire = now;
        spawn(new Vector3f(direction).normalize());
        afterShot();
        return true;
    }

    /**
     * BulletWeapon.fire's maths (same spawn point, speed and vehicle speed), without its FireResponse to every player of
     * the dimension and without a sound packet when the gun's sound is empty.
     */
    private void spawn(Vector3f direction) {
        VehicleEntity vehicle = getEntity();
        Vector4f position = getBarrelOffset();
        position.mul(getMount().transform());
        position.mul(vehicle.getVehicleTransform());
        float barrelLength = getBarrelLength();
        position.add(direction.x() * barrelLength, direction.y() * barrelLength, direction.z() * barrelLength, 0.0f);
        Vec3 speed = vehicle.getSpeedVector();
        for (int i = 0; i < getBulletCount(); i++) {
            Entity bullet = getBullet(vehicle, position, direction);
            bullet.setDeltaMovement(bullet.getDeltaMovement().add(speed));
            vehicle.level().addFreshEntity(bullet);
        }

        double range = muzzleResponseRange();
        if (range > 0.0 && vehicle.level() instanceof ServerLevel server) {
            Vector3f velocity = new Vector3f(direction).mul(0.25f).add((float) speed.x, (float) speed.y, (float) speed.z);
            FireResponse response = new FireResponse(position, velocity);
            double range2 = range * range;
            for (ServerPlayer player : server.players()) {
                if (player.distanceToSqr(position.x(), position.y(), position.z()) <= range2) {
                    NetworkHandler.sendToPlayer(response, player);
                }
            }
        }

        SoundEvent sound = getSound();
        if (sound != SoundEvents.EMPTY) {
            vehicle.playSound(sound, 1.0f, 0.9f + vehicle.level().getRandom().nextFloat() * 0.2f);
        }
    }

    /**
     * A copy of a SkySounds event with a fixed range. SkySounds registers variable-range events, which the server only
     * sends within 16 blocks at volume 1; the copy has the same id, so the client still plays the sounds.json entry.
     */
    protected static Holder<SoundEvent> farSound(RegistryObject<SoundEvent> event, float range) {
        return FarEffects.fixedRange(event.getId(), range);
    }

    /**
     * Server: plays a sound at the vehicle for everyone within the sound's range. On clients the sound fades over
     * max(volume, 1) x its attenuation_distance (gain never goes above 1), so a volume above 1 only widens the fade.
     */
    protected void playFar(Holder<SoundEvent> sound, float volume, float pitch) {
        VehicleEntity vehicle = getEntity();
        if (!vehicle.isSilent()) {
            vehicle.level().playSeededSound(null, vehicle.getX(), vehicle.getY(), vehicle.getZ(), sound, vehicle.getSoundSource(),
                    volume, pitch, vehicle.level().getRandom().nextLong());
        }
    }
}
