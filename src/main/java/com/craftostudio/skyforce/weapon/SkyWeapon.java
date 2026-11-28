package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.entity.weapon.BulletWeapon;
import immersive_aircraft.network.s2c.FireResponse;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Base of every skyforce vehicle weapon.
 * Client: fires only when our input handler armed it this tick (IA's single use key would otherwise fire everything),
 * and sends {@link SkyFireMessage}, never IA's FireMessage.
 * Server: only {@link #serverFire} shoots, after SkyFireMessage checked the gunner; it re-checks cooldown, ammo and
 * direction. IA's {@link #fire} entry point (reached by any passenger with a forged FireMessage) does nothing.
 */
public abstract class SkyWeapon extends BulletWeapon {
    /**
     * Mounted weapon models are drawn at this scale (V3: x1.5). Barrel geometry is written in model units and goes
     * through {@link #modelPoint} / {@link #modelLength}, so it follows the model.
     */
    public static final float MODEL_SCALE = 1.5f;

    private long armedTick = Long.MIN_VALUE;
    private long lastServerShot = Long.MIN_VALUE / 2;
    protected int clientCooldown;

    protected SkyWeapon(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    /** Ticks between two shots of this weapon instance. */
    public abstract int getCooldown();

    /**
     * Control group (primary fire key, selected secondary, flares key). Not abstract, so subclasses written against the V1
     * API (ground vehicle weapons, other modules) still compile: the default {@link WeaponGroup#NONE} is never fired by
     * the skyforce air input handler. Ground vehicles keep IA's single use key and do not need a group.
     */
    public WeaponGroup group() {
        return WeaponGroup.NONE;
    }

    /** Server: pitch of the firing sound. */
    protected float soundPitch() {
        return 0.9f + getEntity().level().random.nextFloat() * 0.2f;
    }

    /**
     * Server: a validated fire request from the weapon's gunner.
     * @param direction the client's unit aim direction, or null if it sent garbage
     */
    public abstract void serverFire(ServerPlayer gunner, @Nullable Vector3f direction);

    /** IA's FireMessage entry point: ignored, skyforce weapons only fire through {@link SkyFireMessage}. */
    @Override
    public final void fire(Vector3f direction) {
    }

    /** Remaining client cooldown, 0 (ready) .. 1, for the HUD. */
    public float getCooldownProgress() {
        return clientCooldown <= 0 ? 0.0f : Math.min(1.0f, clientCooldown / (float) getCooldown());
    }

    @Override
    public void tick() {
        if (clientCooldown > 0) clientCooldown--;
    }

    /** Client: called by the skyforce input handler right before {@link #clientFire(int)}. */
    public void arm() {
        armedTick = getEntity().level().getGameTime();
    }

    // Ground vehicles keep IA's default single-key behaviour (the ground module owns their input).
    protected boolean isArmed() {
        return armedTick == getEntity().level().getGameTime() || getEntity() instanceof GroundVehicleEntity;
    }

    @Override
    public void clientFire(int index) {
        if (!isArmed() || clientCooldown > 0) return;
        clientCooldown = getCooldown();
        NetworkHandler.sendToServer(new SkyFireMessage(getEntity().getId(), getSlot(), index, aimDirection()));
    }

    /** A point of the weapon model (mount space, model units) scaled like the model. */
    protected static Vector4f modelPoint(float x, float y, float z) {
        return new Vector4f(x * MODEL_SCALE, y * MODEL_SCALE, z * MODEL_SCALE, 1.0f);
    }

    /** A length of the weapon model (model units) scaled like the model. */
    protected static float modelLength(float length) {
        return length * MODEL_SCALE;
    }

    /** Unit vector given in mount space, in world space. */
    protected Vector3f mountToWorld(float x, float y, float z) {
        Vector3f d = new Vector3f(x, y, z);
        d.mul(new Matrix3f(getMount().transform()));
        d.mul(getEntity().getVehicleNormalTransform());
        return d.normalize();
    }

    /** Direction sent with the fire message (mount forward by default). */
    protected Vector3f aimDirection() {
        return mountToWorld(0.0f, 0.0f, 1.0f);
    }

    /** Server rate gate, with 2 ticks of slack for network jitter. */
    protected boolean serverReady() {
        long now = getEntity().level().getGameTime();
        if (now - lastServerShot < getCooldown() - 2) return false;
        lastServerShot = now;
        return true;
    }

    /** The client's direction if sane and close to the server's own estimate, else the server's. */
    protected static Vector3f trusted(@Nullable Vector3f client, Vector3f server, float maxDegrees) {
        if (client == null || !Float.isFinite(client.x()) || !Float.isFinite(client.y()) || !Float.isFinite(client.z())
                || client.lengthSquared() < 1.0e-6f) {
            return server;
        }
        Vector3f c = new Vector3f(client).normalize();
        return c.dot(server) >= (float) Math.cos(Math.toRadians(maxDegrees)) ? c : server;
    }

    /**
     * Server: spawns projectiles at the barrel like {@link BulletWeapon#fire}, owned by the gunner (see
     * {@link WeaponRules}), and sends the muzzle flash only to players tracking the vehicle (IA sends it to the whole level).
     */
    protected void spawn(@Nullable ServerPlayer gunner, Vector3f direction, int count, boolean muzzleFlash, @Nullable SoundEvent sound, float volume) {
        VehicleEntity vehicle = getEntity();
        Vector4f position = getBarrelOffset();
        position.mul(getMount().transform());
        position.mul(vehicle.getVehicleTransform());
        float length = getBarrelLength();
        position.add(direction.x() * length, direction.y() * length, direction.z() * length, 0.0f);

        Vec3 speed = vehicle.getSpeedVector();
        for (int i = 0; i < count; i++) {
            Entity bullet = getBullet(vehicle, position, direction);
            if (bullet == null) continue;
            WeaponRules.bind(bullet, vehicle, gunner);
            bullet.setDeltaMovement(bullet.getDeltaMovement().add(speed));
            vehicle.level().addFreshEntity(bullet);
        }

        if (muzzleFlash) {
            Vector3f flash = new Vector3f(direction).mul(0.25f).add((float) speed.x, (float) speed.y, (float) speed.z);
            NetworkHandler.sendToTrackingPlayers(new FireResponse(position, flash), vehicle);
        }
        if (sound != null) {
            vehicle.playSound(sound, volume, soundPitch());
        }
    }
}
