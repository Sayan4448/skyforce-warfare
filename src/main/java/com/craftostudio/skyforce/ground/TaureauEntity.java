package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Self-propelled howitzer: 360° turret, barrel elevation 0..+60°, ballistic shells (F, 100-tick reload,
 * ~200 blocks at 45°). Holding C zooms the view (client only); the HUD predicts the impact.
 */
public class TaureauEntity extends TurretVehicleEntity {
    public static final float MIN_ELEVATION = 0.0f, MAX_ELEVATION = 60.0f;
    private static final float TRAVERSE_SPEED = 3.0f, ELEVATION_SPEED = 1.5f; // degrees per tick, a heavy gun

    private static final float S = GroundScale.TANK;
    // Model pivots (V2 contract §4, x S): turret (0, 1.4, -0.8), barrel (0, 1.9, 0.4), 4.2 long -> muzzle (0, 1.9, 4.6) at 0°
    private static final float TURRET_Y = S * 1.4f, TURRET_Z = S * -0.8f;
    private static final Vector3f BARREL_FROM_TURRET = new Vector3f(0.0f, S * 0.5f, S * 1.2f);

    /** Shells in flight: a shell that stops ticking (outside the simulation distance) is finished at once. */
    private static final int STALL_TICKS = 3, MAX_TRACKED_SHELLS = 16;

    /**
     * Steepest launch in the world. The hull can tilt the barrel to 85°, and a shell launched above ~82.7° is slower than
     * IA's discard speed at its apex (2.5 x cos θ < 0.32 blocks/tick): it would vanish in mid-air.
     */
    private static final float MAX_LAUNCH_PITCH = 80.0f;

    private static final class Flight {
        final ArtilleryShellEntity shell;
        int lastTickCount, stalled;

        Flight(ArtilleryShellEntity shell) {
            this.shell = shell;
            this.lastTickCount = shell.tickCount;
        }
    }

    private final Howitzer howitzer;
    private final List<Flight> flights = new ArrayList<>(); // server only

    public TaureauEntity(EntityType<? extends TaureauEntity> type, Level level) {
        super(type, level);
        howitzer = new Howitzer(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -6);
        updateMounts();
    }

    @Override
    public Item asItem() {
        return SkyItems.TAUREAU.get();
    }

    @Override
    protected float steer(float input, double forwardSpeed) {
        return getProperties().get(VehicleStat.YAW_SPEED) * input; // pivot turn, even when stopped
    }

    @Override
    protected float tiltHalfLength() {
        return S * 2.1f;
    }

    @Override
    protected float tiltHalfWidth() {
        return S * 1.3f;
    }

    @Override
    public float engineLoopTopSpeed() {
        return 0.3f;
    }

    @Override
    public float engineLoopPitch() {
        return 0.6f; // heaviest hull: deepest engine
    }

    @Override
    public double getZoom() {
        return S * 5.0;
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
    protected float recoilDecay() {
        return 0.88f; // the long barrel slides back slowly
    }

    @Override
    protected void updateMounts() {
        setMount(howitzer, BARREL_FROM_TURRET);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            trackFlights();
        }
    }

    @Override
    protected void pullTrigger(ServerPlayer gunner, boolean primary) {
        if (primary && howitzer.tryFire(launchDirection())) {
            level().broadcastEntityEvent(this, EVENT_MAIN_GUN);
            ArtilleryShellEntity shell = howitzer.lastShell();
            if (shell != null && flights.size() < MAX_TRACKED_SHELLS) {
                flights.add(new Flight(shell));
            }
        }
    }

    @Override
    public int triggerInterval(boolean primary) {
        return primary ? 10 : 0; // C zooms
    }

    @Override
    public boolean triggerReady(boolean primary) {
        return reload <= 0;
    }

    @Override
    public boolean zoomsOnSecondary() {
        return true;
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_MAIN_GUN) {
            recoil = 1.0f;
            reload = Howitzer.RELOAD_TICKS;
            blastEffects(muzzle(howitzer, 0.0f, 0.0f, Howitzer.BARREL_LENGTH + S * 0.3f), aimDirection(howitzer), 1.8f, S * 3.0);
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    protected void countAmmo() {
        setAmmo(countItems(SkyItems.ARTILLERY_SHELL.get()), 0);
    }

    /** Server: finishes the flights of shells that stopped ticking (see {@link ArtilleryShellEntity#fastForward}). */
    private void trackFlights() {
        flights.removeIf(f -> {
            if (f.shell.isRemoved()) {
                return true;
            }
            if (f.shell.tickCount != f.lastTickCount) {
                f.lastTickCount = f.shell.tickCount;
                f.stalled = 0;
                return false;
            }
            if (++f.stalled < STALL_TICKS) {
                return false;
            }
            f.shell.fastForward();
            return true;
        });
    }

    /** The direction a shell leaves in: the barrel's, its world pitch capped at {@link #MAX_LAUNCH_PITCH}. */
    private Vector3f launchDirection() {
        Vector3f d = aimDirection(howitzer);
        float maxY = Mth.sin(MAX_LAUNCH_PITCH * Mth.DEG_TO_RAD);
        float h = Mth.sqrt(d.x() * d.x() + d.z() * d.z());
        if (d.y() > maxY && h > 1.0e-4f) {
            float k = Mth.cos(MAX_LAUNCH_PITCH * Mth.DEG_TO_RAD) / h;
            d.set(d.x() * k, maxY, d.z() * k);
        }
        return d;
    }

    /**
     * Client HUD: where a shell fired now would land (same direction, spawn point, speed and physics as a real shot);
     * null when it would never land (IA drops it at the top of its arc, e.g. near-vertical while reversing).
     */
    @Nullable
    public ArtilleryShellEntity.Impact predictImpact() {
        Vector3f d = launchDirection();
        Vec3 start = muzzle(howitzer, 0.0f, 0.0f, Howitzer.BARREL_LENGTH)
                .add(d.x() * Howitzer.SPAWN_PAST_MUZZLE, d.y() * Howitzer.SPAWN_PAST_MUZZLE, d.z() * Howitzer.SPAWN_PAST_MUZZLE);
        Vec3 velocity = new Vec3(d.x(), d.y(), d.z()).scale(ArtilleryShellEntity.MUZZLE_SPEED).add(getSpeedVector());
        ArtilleryShellEntity.Impact impact = ArtilleryShellEntity.predict(level(), start, velocity, ArtilleryShellEntity.MAX_AGE, this, false);
        return impact.dropped() ? null : impact;
    }
}
