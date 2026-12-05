package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Main battle tank: pivot steering, 360° turret that follows the gunner's view, built-in cannon (F) and coaxial
 * machine gun (C). One crew member drives and shoots.
 */
public class RhinoEntity extends TurretVehicleEntity {
    /** Entity event: the main gun fired (recoil, flash, smoke on every tracking client). */
    public static final byte EVENT_CANNON = EVENT_MAIN_GUN;
    public static final int RELOAD_TICKS = 60;
    public static final float MIN_ELEVATION = -10.0f, MAX_ELEVATION = 20.0f;
    private static final float TRAVERSE_SPEED = 6.0f, ELEVATION_SPEED = 3.0f; // degrees per tick

    private static final float S = GroundScale.TANK;
    // Model pivots (V1 contract §4, x S): turret (0, 1.35, -0.2), barrel (0, 1.75, 0.7), mg (-0.5, 2.05, -0.5)
    private static final float TURRET_Y = S * 1.35f, TURRET_Z = S * -0.2f;
    private static final Vector3f BARREL_FROM_TURRET = new Vector3f(0.0f, S * 0.4f, S * 0.9f);
    private static final Vector3f MG_FROM_TURRET = new Vector3f(S * -0.5f, S * 0.7f, S * -0.3f);
    /** Barrel pivot to muzzle (V1: 2.8, muzzle (0, 1.75, 3.5) at rest). */
    public static final float BARREL_LENGTH = S * 2.8f;

    private final TankCannon cannon;
    private final CoaxGun coax;

    public RhinoEntity(EntityType<? extends RhinoEntity> type, Level level) {
        super(type, level);
        cannon = createCannon();
        coax = new CoaxGun(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -2);
        updateMounts();
    }

    /** Main gun (called from the constructor: must not read subclass fields). */
    protected TankCannon createCannon() {
        return new TankCannon(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -1);
    }

    /** Ticks between two main gun shots (HUD ring and bar). */
    public int reloadTicks() {
        return RELOAD_TICKS;
    }

    /** Barrel pivot to muzzle. */
    public float barrelLength() {
        return BARREL_LENGTH;
    }

    @Override
    public Item asItem() {
        return SkyItems.RHINO.get();
    }

    @Override
    protected float steer(float input, double forwardSpeed) {
        return getProperties().get(VehicleStat.YAW_SPEED) * input; // pivot turn, even when stopped
    }

    @Override
    protected float tiltHalfLength() {
        return S * 1.9f;
    }

    @Override
    protected float tiltHalfWidth() {
        return S * 1.25f;
    }

    @Override
    protected float turretPivotY() {
        return TURRET_Y;
    }

    @Override
    protected float turretPivotZ() {
        return TURRET_Z;
    }

    @Override
    public float minElevation() {
        return MIN_ELEVATION;
    }

    @Override
    public float maxElevation() {
        return MAX_ELEVATION;
    }

    @Override
    protected float traverseSpeed() {
        return TRAVERSE_SPEED;
    }

    @Override
    protected float elevationSpeed() {
        return ELEVATION_SPEED;
    }


    @Override
    protected void updateMounts() {
        setMount(cannon, BARREL_FROM_TURRET);
        setMount(coax, MG_FROM_TURRET);
    }

    @Override
    protected void pullTrigger(ServerPlayer gunner, boolean mainGun) {
        if (mainGun) {
            if (cannon.tryFire(aimDirection(cannon))) {
                level().broadcastEntityEvent(this, EVENT_CANNON);
            }
        } else {
            coax.tryFire(aimDirection(coax));
        }
    }

    @Override
    public int triggerInterval(boolean primary) {
        return primary ? 10 : CoaxGun.INTERVAL;
    }

    @Override
    public boolean triggerReady(boolean primary) {
        return !primary || reload <= 0;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_CANNON) {
            recoil = 1.0f;
            reload = reloadTicks();
            blastEffects(muzzle(cannon, 0.0f, 0.0f, barrelLength() + S * 0.2f), aimDirection(cannon), 1.0f, S * 2.0);
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    protected void countAmmo() {
        setAmmo(countItems(SkyItems.TANK_SHELL.get()), countPowderRounds(CoaxGun.COST, coax));
    }

    public int getShells() {
        return getPrimaryAmmo();
    }

    public int getRounds() {
        return getSecondaryAmmo();
    }
}
