package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.misc.WeaponMount;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Bison main gun: the Rhino's cannon (same tank_shell ammo) with a heavier hit, a bigger blast and a longer reload. */
public class BisonCannon extends TankCannon {
    private static final float SHELL_SPEED = 3.2f;
    private static final float SHELL_DAMAGE = 24.0f; // Rhino: 15
    private static final float POWER_FACTOR = 1.5f;  // times the configured shell explosion power
    private static final Holder<SoundEvent> CANNON_SOUND = farSound(SkySounds.TANK_CANNON, 64.0f);

    public BisonCannon(BisonEntity entity) {
        super(entity, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -1);
    }

    @Override
    protected int minInterval() {
        return BisonEntity.RELOAD_TICKS;
    }

    @Override
    protected void afterShot() {
        // same sample as the Rhino, pitched down: a deeper, heavier report
        playFar(CANNON_SOUND, 1.0f, 0.7f + getEntity().level().getRandom().nextFloat() * 0.1f);
    }

    @Override
    protected Vector4f getBarrelOffset() {
        return new Vector4f(0.0f, 0.0f, BisonEntity.BARREL_LENGTH, 1.0f);
    }

    @Override
    protected Entity getBullet(Entity shooter, Vector4f position, Vector3f direction) {
        ShellEntity shell = new HeavyShell(SkyEntities.TANK_SHELL.get(), shooter.level());
        shell.setPos(position.x(), position.y(), position.z());
        if (getEntity() instanceof GroundVehicleEntity vehicle) {
            shell.bind(vehicle);
        }
        shell.setDamage(SHELL_DAMAGE);
        shell.shoot(direction.x(), direction.y(), direction.z(), SHELL_SPEED, 0.0f);
        return shell;
    }

    /**
     * Server-side subclass of the tank shell entity type: clients get a plain ShellEntity, the blast is server only.
     * shortcut: a shell saved in flight reloads as a normal shell (it lives 10 s at most); give it its own entity
     * type if the heavy shell ever needs its own look or a synced power.
     */
    private static final class HeavyShell extends ShellEntity {
        HeavyShell(EntityType<? extends ShellEntity> type, Level level) {
            super(type, level);
        }

        @Override
        protected float explosionPower() {
            return super.explosionPower() * POWER_FACTOR;
        }
    }
}
