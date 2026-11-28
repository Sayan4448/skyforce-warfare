package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Map;

/**
 * Rocket pod (FRONT, secondary fire key C when selected): a ripple salvo of {@link #SALVO} unguided rockets, one every
 * {@link #RIPPLE} ticks from the six tubes in turn, {@link #COOLDOWN} ticks between salvos. 1 skyforce:rocket = 1 rocket.
 * <p>
 * Server: a validated fire request starts the salvo; the weapon's own server tick fires the rest, and stops when the
 * ammo runs out or the gunner is no longer this weapon's gunner. The first rocket follows the client's (checked) aim,
 * the next ones the mount axis at their own launch time.
 */
public class RocketPod extends SkyWeapon {
    private static final Map<String, Integer> AMMO = Map.of("skyforce:rocket", 1);
    public static final int COOLDOWN = 40;
    public static final int SALVO = 6;
    private static final int RIPPLE = 2;
    private static final float SPEED = 4.0f;   // blocks/tick, plus the vehicle speed
    private static final float SPREAD = 1.2f;
    private static final float DAMAGE = 6.0f;  // direct hit, on top of the blast
    // Tube centres (x, y) on the pod face, mount space.
    private static final float[][] TUBES = {{0.1f, 0.06f}, {-0.1f, -0.06f}, {0.0f, 0.12f}, {0.0f, -0.12f}, {-0.1f, 0.06f}, {0.1f, -0.06f}};

    private int salvoLeft;
    private int tube;
    private long nextShot;
    @Nullable private ServerPlayer salvoGunner;
    @Nullable private Vector3f firstDirection;

    public RocketPod(VehicleEntity entity, ItemStack stack, WeaponMount mount, int slot) {
        super(entity, stack, mount, slot);
    }

    @Override
    public int getCooldown() {
        return COOLDOWN;
    }

    @Override
    public WeaponGroup group() {
        return WeaponGroup.ROCKETS;
    }

    @Override
    public SoundEvent getSound() {
        return SkySounds.MISSILE_LAUNCH.get();
    }

    @Override
    protected float soundPitch() {
        return 1.4f + getEntity().level().random.nextFloat() * 0.2f;
    }

    @Override
    protected Vector4f getBarrelOffset() {
        float[] t = TUBES[tube];
        return modelPoint(t[0], -0.25f + t[1], 0.5f);
    }

    @Override
    protected float getBarrelLength() {
        return modelLength(0.3f);
    }

    @Override
    public void serverFire(ServerPlayer gunner, @Nullable Vector3f direction) {
        if (salvoLeft > 0 || !serverReady()) return;
        salvoGunner = gunner;
        salvoLeft = SALVO;
        tube = 0;
        firstDirection = trusted(direction, aimDirection(), 20.0f);
        fireOne(getEntity().level().getGameTime());
    }

    @Override
    public void tick() {
        super.tick();
        if (salvoLeft > 0 && !getEntity().level().isClientSide) {
            long now = getEntity().level().getGameTime();
            if (now >= nextShot) fireOne(now);
        }
    }

    private void fireOne(long now) {
        ServerPlayer gunner = salvoGunner;
        VehicleEntity vehicle = getEntity();
        boolean manned = gunner != null && gunner.isAlive() && !vehicle.isRemoved() && vehicle.getGunner(getGunnerOffset()) == gunner
                && !com.craftostudio.skyforce.bombs.EmpEffect.isDisabled(vehicle); // an EMP mid-salvo stops the ripple
        if (!manned || !spentAmmo(AMMO, 1)) {
            endSalvo();
            return;
        }
        Vector3f dir = firstDirection != null ? firstDirection : aimDirection();
        firstDirection = null;
        spawn(gunner, dir, 1, true, getSound(), 1.3f);
        tube = (tube + 1) % TUBES.length;
        if (--salvoLeft <= 0) endSalvo();
        else nextShot = now + RIPPLE;
    }

    private void endSalvo() {
        salvoLeft = 0;
        salvoGunner = null;
        firstDirection = null;
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        RocketEntity rocket = SkyEntities.ROCKET.get().create(shooter.level());
        if (rocket == null) return null;
        rocket.setPos(position.x(), position.y(), position.z());
        rocket.setDamage(DAMAGE);
        rocket.shoot(direction.x(), direction.y(), direction.z(), SPEED, SPREAD);
        return rocket;
    }
}
