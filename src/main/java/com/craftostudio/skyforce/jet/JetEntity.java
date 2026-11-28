package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.jet.client.JetEffects;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.entity.AirplaneEntity;
import immersive_aircraft.entity.misc.TrailDescriptor;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.List;

/**
 * Shared base of every skyforce jet (Faucon, Gerfaut, Marteau, Corbeau): flight model, mouse arcade / keyboard
 * controls, optional afterburner, automatic gear, bank-to-turn, control surfaces, nozzle effects.
 * Per-jet tuning comes from {@link #getJetType()} plus the jet's data/skyforce/aircraft/&lt;id&gt;.json.
 * Speeds are in blocks per tick (b/t): 1 b/t = 20 m/s = 72 km/h.
 * Flight is simulated on the pilot's client (IA design); the afterburner flag is the only extra synced state.
 * Gear, canopy, control surfaces and bank are derived on every side from synced data (position, rotation, passengers).
 */
public abstract class JetEntity extends AirplaneEntity implements Stealthy {
    private static final EntityDataAccessor<Boolean> AFTERBURNER = SynchedEntityData.defineId(JetEntity.class, EntityDataSerializers.BOOLEAN);

    // Ground probe straight down: the gear logic needs a few blocks, the pilot's HUD reads up to HUD_PROBE
    private static final double GEAR_PROBE = 8.0;
    public static final double HUD_PROBE = 256.0;

    // Visual state, computed on clients each tick (renderer and HUD read it)
    public float gear = 1.0f, prevGear = 1.0f;          // 1 = down
    public float canopy, prevCanopy;                    // 1 = open
    public float elevatorLeft, prevElevatorLeft;        // degrees, + = trailing edge up
    public float elevatorRight, prevElevatorRight;
    public float rudder, prevRudder;                    // degrees, + = trailing edge right
    public double heightAboveGround;                    // blocks down to a collider or fluid, = probe range when none
    public double visualSpeed;                         // b/t, from position delta: valid for remote jets too
    private boolean gearDownTarget = true;
    private boolean wasAfterburner;
    private float bankYaw = Float.NaN;                  // yaw at the previous setZRot call

    protected JetEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level, true);
    }

    /**
     * This jet's tuning. Subclasses return a static constant: it may be read before their own fields exist.
     */
    public abstract JetType getJetType();

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(AFTERBURNER, false);
    }

    @Override
    public double getZoom() {
        return getJetType().zoom;  // added to the vanilla 4-block third-person distance
    }

    @Override
    protected SoundEvent getEngineSound() {
        return SoundEvents.EMPTY;  // JetEngineSound plays a continuous loop instead of IA's one-shots
    }

    @Override
    protected float getInputInterpolationSteps() {
        return 4.0f;  // called from the super constructor: constant only
    }

    @Override
    public boolean isStealthy() {
        return getJetType().stealthy;
    }

    // --- Afterburner -------------------------------------------------------------------------

    public boolean hasAfterburner() {
        return getJetType().hasAfterburner();
    }

    /** The pilot holds the afterburner key (synced). Always false on jets without an afterburner. */
    public boolean isAfterburnerOn() {
        return entityData.get(AFTERBURNER);
    }

    public void setAfterburner(boolean on) {
        entityData.set(AFTERBURNER, on && hasAfterburner());
    }

    /** Requested, full throttle and a spooled-up engine: drives thrust, fuel, flame and sound alike. */
    public boolean isAfterburnerActive() {
        return hasAfterburner() && isAfterburnerOn() && getEngineTarget() > 0.9f && getEnginePower() > 0.5f;
    }

    @Override
    public float getFuelConsumption() {
        return super.getFuelConsumption() * (isAfterburnerActive() ? getJetType().afterburnerFuelFactor : 1.0f);
    }

    @Override
    public void fireWeapon(int slot, int index, Vector3f direction) {
        // IA's FireMessage trusts the client: ignore slots and indices that do not exist
        List<Weapon> list = getWeapons().get(slot);
        if (list != null && index >= 0 && index < list.size()) {
            super.fireWeapon(slot, index, direction);
        }
    }

    // --- Flight model ------------------------------------------------------------------------

    @Override
    protected float getGravity() {
        // Lift grows with the square of the horizontal speed and fully cancels gravity at the stall speed.
        // shortcut: fixed -0.04 base, ignores Ad Astra per-planet gravity; read VehicleEntity's value if that matters.
        Vector3f direction = getForwardDirection();
        float speed = (float) getDeltaMovement().length() * (1.0f - Math.abs(direction.y()));
        float lift = speed / getJetType().stallSpeed;
        return Math.max(0.0f, 1.0f - lift * lift) * -0.04f;
    }

    @Override
    protected void updateVelocity() {
        super.updateVelocity();
        if (!onGround() && gear > 0.0f) {
            setDeltaMovement(getDeltaMovement().scale(1.0 - getJetType().gearDrag * gear));
        }
    }

    @Override
    protected void updateController() {
        super.updateController();
        if (!isVehicle()) {
            return;
        }
        JetType t = getJetType();

        if (isAfterburnerActive()) {
            float power = getEnginePower();
            setDeltaMovement(getDeltaMovement().add(toVec3d(getForwardDirection().mul(power * power * t.afterburnerThrust))));
        }

        double speed = getDeltaMovement().length();
        if (!onGround() && !wasTouchingWater && speed < t.stallSpeed && getXRot() < 60.0f) {
            setXRot(getXRot() + (float) (1.0 - speed / t.stallSpeed) * t.stallPitchDown);  // +xRot = nose down
        }
        if (speed > t.maxSpeed) {
            setDeltaMovement(getDeltaMovement().scale(t.maxSpeed / speed));
        }
    }

    /** Called by AircraftEntity.tick with the input-based roll: bank from the real yaw rate instead, so remote clients see it too. */
    @Override
    public void setZRot(float rot) {
        // Own yaw sample: Level.tickNonPassenger has just set yRotO = yRot, so yRotO gives no rate here.
        // This is the yaw change since the previous tick's call, the same on every side.
        float yawRate = Float.isNaN(bankYaw) ? 0.0f : Mth.wrapDegrees(getYRot() - bankYaw);
        bankYaw = getYRot();
        if (onGround()) {
            super.setZRot(rot);  // wings level out on the runway
            return;
        }
        float yawSpeed = Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED));
        float target = Mth.clamp(yawRate / yawSpeed, -1.2f, 1.2f) * getProperties().get(VehicleStat.ROLL_FACTOR) * (1.0f - inWaterLevel);
        super.setZRot(Mth.lerp(getJetType().bankSmoothing, roll, target));
    }

    // --- Mouse arcade controls (guide §9.2) --------------------------------------------------

    /** This client pilots the jet in mouse mode. ControlMode is client state, so the server and other clients never match. */
    public boolean isLocalArcade() {
        return level().isClientSide && ControlMode.mouseAim && getControllingPassenger() instanceof Player p && p.isLocalPlayer();
    }

    @Override
    public void setInputs(float x, float y, float z) {
        if (isLocalArcade() && getControllingPassenger() instanceof Player pilot) {
            JetType t = getJetType();
            // Steer toward the pilot's view. A pressed key still wins on its axis (W/S taxi, A/D turn in place).
            if (x == 0.0f) {
                float yawError = Mth.wrapDegrees(pilot.getYRot() - getYRot());
                float steer = onGround() ? (float) Mth.clamp(getDeltaMovement().length() / 0.3, 0.0, 1.0) : 1.0f;
                x = Mth.clamp(-yawError * t.arcadeYawGain, -1.0f, 1.0f) * steer;  // x = +1 turns left (yaw decreases)
            }
            if (z == 0.0f && !onGround()) {
                float pitchError = Mth.wrapDegrees(pilot.getXRot() - getXRot());
                z = Mth.clamp(pitchError * t.arcadePitchGain, -1.0f, 1.0f);  // z = +1 pitches the nose down
            }
        }
        super.setInputs(x, y, z);  // y (throttle on Space/Shift) untouched
    }

    @Override
    public void copyEntityData(Entity entity) {
        if (isLocalArcade() && entity == getControllingPassenger()) {
            entity.setYBodyRot(getYRot());  // free look in arcade: no ±105° clamp
        } else {
            super.copyEntityData(entity);
        }
    }

    // --- Tick and visuals --------------------------------------------------------------------

    @Override
    public void tick() {
        boolean client = level().isClientSide;
        if (client) {
            adaptPlayerRotation = !isLocalArcade();  // arcade: the camera does not turn or roll with the jet
        }

        super.tick();

        if (client) {
            tickVisuals();
            boolean afterburner = isAfterburnerActive();
            if (afterburner && !wasAfterburner) {
                JetType t = getJetType();
                level().playLocalSound(getX(), getY() + t.nozzleY(), getZ(), SkySounds.JET_AFTERBURNER.get(), getSoundSource(),
                        t.afterburnerVolume, 0.9f + random.nextFloat() * 0.2f, false);
            }
            wasAfterburner = afterburner;
            emitNozzleParticles();
        } else if (isAfterburnerOn() && !(getControllingPassenger() instanceof Player)) {
            setAfterburner(false);
        }
    }

    /**
     * Runs after super.tick(): xo/yo/zo, yRotO, xRotO and prevRoll hold the start-of-tick values (setOldPosAndRot runs
     * just before tick) and position/rotation/roll the new ones, so the deltas are this tick's motion on every client.
     */
    private void tickVisuals() {
        JetType t = getJetType();
        double moved = Math.sqrt(distanceToSqr(xo, yo, zo));
        visualSpeed += (moved - visualSpeed) * 0.5;

        if (tickCount % 2 == 0) {
            // Only the pilot's client needs the long probe (HUD altitude); remote jets just drive their gear.
            heightAboveGround = probeGround(isControlledByLocalInstance() ? HUD_PROBE : GEAR_PROBE);
        }
        if (gearDownTarget) {
            if (!onGround() && heightAboveGround > t.gearUpHeight && visualSpeed > t.gearUpSpeed) {
                gearDownTarget = false;
            }
        } else if (onGround() || heightAboveGround < t.gearDownHeight || visualSpeed < t.gearDownSpeed) {
            gearDownTarget = true;
        }
        prevGear = gear;
        gear = gearDownTarget ? Math.min(1.0f, gear + 0.06f) : Math.max(0.0f, gear - 0.04f);

        prevCanopy = canopy;
        canopy = isVehicle() ? Math.max(0.0f, canopy - 0.05f) : Math.min(1.0f, canopy + 0.03f);

        // Control surfaces: the pilot sees his inputs, everybody else sees the actual rotation rates.
        float pitchCmd; // + = nose down
        float yawCmd;   // + = left
        if (isControlledByLocalInstance()) {
            pitchCmd = pressingInterpolatedZ.getSmooth();
            yawCmd = pressingInterpolatedX.getSmooth();
        } else {
            pitchCmd = Mth.clamp(Mth.wrapDegrees(getXRot() - xRotO) / Math.max(0.1f, getProperties().get(VehicleStat.PITCH_SPEED)), -1.0f, 1.0f);
            yawCmd = Mth.clamp(-Mth.wrapDegrees(getYRot() - yRotO) / Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED)), -1.0f, 1.0f);
        }
        float rollCmd = Mth.clamp((roll - prevRoll) / 4.0f, -1.0f, 1.0f);  // + = rolling right

        // Elevators (elevons on a flying wing): pitch plus differential roll, like tailerons.
        prevElevatorLeft = elevatorLeft;
        prevElevatorRight = elevatorRight;
        prevRudder = rudder;
        elevatorLeft += (-pitchCmd * t.elevatorPitchDeg - rollCmd * t.elevatorRollDeg - elevatorLeft) * 0.35f;
        elevatorRight += (-pitchCmd * t.elevatorPitchDeg + rollCmd * t.elevatorRollDeg - elevatorRight) * 0.35f;
        if (t.hasRudder) {
            rudder += (-yawCmd * t.rudderDeg - rudder) * 0.35f;
        }
    }

    /** Blocks from the jet's origin down to the first collider or fluid; {@code range} when nothing is within range. */
    private double probeGround(double range) {
        Vec3 from = position().add(0.0, 0.5, 0.0);
        BlockHitResult hit = level().clip(new ClipContext(from, from.subtract(0.0, range, 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, this));
        return hit.getType() == HitResult.Type.MISS ? range : Math.max(0.0, from.y - hit.getLocation().y - 0.5);
    }

    public boolean isGearDown() {
        return gearDownTarget;
    }

    /** Client-side stall warning for the HUD. */
    public boolean isStalling() {
        return !onGround() && heightAboveGround > 2.5 && visualSpeed < getJetType().stallSpeed * 1.05;
    }

    private void emitNozzleParticles() {
        float power = getEnginePower();
        if (power < 0.05f || !isWithinParticleRange()) {
            return;
        }
        JetType t = getJetType();
        Matrix4f transform = getVehicleTransform();
        Vector3f back = transformVector(0.0f, 0.0f, -1.0f);
        boolean afterburner = isAfterburnerActive();

        for (int i = 0; i < t.nozzles.size(); i++) {
            Vec3 n = t.nozzles.get(i);
            Vector4f nozzle = transformPosition(transform, (float) n.x, (float) n.y, (float) n.z);

            // Heat smoke, thinner at full power
            if (random.nextFloat() < 0.6f - 0.4f * power) {
                level().addParticle(ParticleTypes.SMOKE, nozzle.x(), nozzle.y(), nozzle.z(),
                        back.x() * 0.1, back.y() * 0.1 + 0.02, back.z() * 0.1);
            }

            if (afterburner) {
                // Client-only class, reached only from the client branch of tick(): never loaded on a dedicated server.
                JetEffects.afterburnerFlames(this, random, nozzle, back, i, t.nozzles.size());
            }
        }
    }

    /** Wingtip vortices only at high speed or when pulling hard. AircraftEntity clamps the result to 0..1. */
    @Override
    protected float getBaseTrailWidth(Matrix4f transform, int index, TrailDescriptor trail) {
        // Both elevators at full pitch deflection = 1 (Faucon: 2 x 20°)
        float pull = Math.abs(elevatorLeft + elevatorRight) / (2.0f * Math.max(1.0f, getJetType().elevatorPitchDeg));
        return (float) ((visualSpeed - 2.2) / 1.5) + pull * (float) Math.min(1.0, visualSpeed / 2.0);
    }
}
