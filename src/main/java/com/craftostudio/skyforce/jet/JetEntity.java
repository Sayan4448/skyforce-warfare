package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.jet.client.JetEffects;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.cobalt.network.NetworkHandler;
import immersive_aircraft.config.Config;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.entity.AirplaneEntity;
import immersive_aircraft.entity.misc.TrailDescriptor;
import immersive_aircraft.entity.weapon.Weapon;
import immersive_aircraft.item.upgrade.VehicleStat;
import immersive_aircraft.network.c2s.CollisionMessage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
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
 * Shared base of every skyforce jet (Faucon, Gerfaut, Marteau, Corbeau): flight model, keyboard flight controller
 * (default) and optional mouse arcade mode, short assisted take-off, forgiving collision damage, optional afterburner,
 * automatic gear, bank, control surfaces, nozzle effects.
 * Per-jet tuning comes from {@link #getJetType()} plus the jet's data/skyforce/aircraft/&lt;id&gt;.json.
 * Speeds are in blocks per tick (b/t): 1 b/t = 20 m/s = 72 km/h.
 * Flight is simulated on the pilot's client (IA design); the afterburner flag is the only extra synced state.
 * Gear, canopy, control surfaces and bank are derived on every side from synced data (position, rotation, passengers).
 */
public abstract class JetEntity extends AirplaneEntity implements Stealthy {
    private static final EntityDataAccessor<Boolean> AFTERBURNER = SynchedEntityData.defineId(JetEntity.class, EntityDataSerializers.BOOLEAN);
    private static final float DEG = Mth.DEG_TO_RAD;

    // Ground probe straight down: the gear logic needs a few blocks over its retract height, the pilot's HUD up to HUD_PROBE
    private static final double GEAR_PROBE = 12.0;
    public static final double HUD_PROBE = 256.0;
    private static final double STALL_WARNING_HEIGHT = 2.5 * JetType.SCALE;

    // Keyboard flight controller
    /** Keyboard pitch rate = JSON pitchSpeed times this (the full IA rate made one key tap worth ~10°). */
    private static final float KEYBOARD_PITCH_SCALE = 0.7f;
    /** No loops in keyboard mode: the attitude stays readable and the chase camera never flips. */
    private static final float PITCH_LIMIT = 80.0f;
    /** Nose-up rate during the take-off rotation, degrees per tick. */
    private static final float ROTATE_RATE = 2.0f;
    /** Ticks after lift-off during which the rotation continues up to rotatePitch when no pitch key is held. */
    private static final int ROTATION_HOLD_TICKS = 10;

    // Collision damage (V3-CONTRACT §3): landings, taxiing and small bumps cost nothing; above a threshold IA's damage
    // is scaled by COLLISION_FACTOR, growing with the square of the impact speed so a real crash stays dangerous.
    /** Sink speed the gear absorbs (b/t): a gear-down touchdown slower than this is free. */
    private static final double LANDING_SAFE_SINK = 0.6;
    /** Impacts below this speed (walls, ceilings, belly contact) are ignored. */
    private static final double BUMP_THRESHOLD = 0.35;
    private static final float COLLISION_FACTOR = 0.25f;
    /** Impact speed (b/t) where the damage starts doubling. */
    private static final double CRASH_KNEE = 1.2;
    /**
     * Ceiling of that speed growth (reached at ~2.1 b/t): times COLLISION_FACTOR it is x1, so a crash never costs more
     * than IA's raw amount and the doubled durability still at least halves it. 3 b/t into a wall: Faucon -57 %;
     * 5 b/t (afterburner): Faucon destroyed.
     */
    private static final double CRASH_GROWTH_CAP = 4.0;
    /** Wheels roll over one-block bumps (IA's default is 0.55): natural terrain no longer stops a take-off roll. */
    private static final float TAXI_STEP = 1.05f;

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

    // Keyboard flight controller state (controlling side only)
    private float rollInput;                            // raw keys: +1 = left (Q), as IA's x
    private float pitchInput;                           // raw keys: +1 = nose down (Z/W), -1 = nose up (S)
    private float pitchRate;                            // degrees per tick, + = nose down
    private boolean flightController;                   // last updateController: the controller owned rotation and bank
    private boolean pushHeldSinceGround;                // Z held through the take-off: ignored in the air until released
    private int rotationTicks;                          // the take-off rotation goes on just after lift-off
    private boolean ownCollisionDamage;                 // inside move(): hides IA's built-in collision damage

    protected JetEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level, true);
        setMaxUpStep(TAXI_STEP);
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
    protected float getEngineReactionSpeed() {
        return getJetType().spoolTicks;  // jets spool up in ~0.4 s instead of IA's 1 s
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
        float yaw = getYRot();
        float pitch = getXRot();
        super.updateController();  // AirplaneEntity: throttle and thrust (+ IA's direct yaw/pitch, undone below in the air)
        if (!isVehicle()) {
            flightController = false;
            return;
        }
        JetType t = getJetType();

        // Z (AZERTY forward) held on the runway is "go forward", not "dive": it never blocks the take-off, and it only
        // pitches the nose down in the air once it has been released and pressed again.
        if (pitchInput <= 0.0f) {
            pushHeldSinceGround = false;
        } else if (onGround()) {
            pushHeldSinceGround = true;
        }

        flightController = !onGround() && !isLocalArcade();
        if (flightController) {
            // Only the smoothing tail of the last ground inputs reached IA's mapping (setInputs zeroes them in the air)
            setYRot(yaw);
            setXRot(pitch);
            flyKeyboard(t);
        } else {
            pitchRate = 0.0f;
        }

        if (onGround()) {
            groundRoll(t);
        }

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

    /**
     * Keyboard flight (V3): Q/D bank toward a target bank and the wings level out again when released; the bank turns
     * the nose (coordinated turn, full bank = the JSON yaw speed); Z/S command a pitch rate that builds up and settles
     * smoothly; with no key the jet holds its attitude.
     */
    private void flyKeyboard(JetType t) {
        float maxBank = Mth.clamp(getProperties().get(VehicleStat.ROLL_FACTOR), 10.0f, 85.0f);
        float targetBank = -rollInput * maxBank * (1.0f - inWaterLevel);  // IA roll convention: negative = left wing down
        roll += Mth.clamp((targetBank - roll) * t.rollResponse, -t.rollRate, t.rollRate);
        setYRot(getYRot() + getProperties().get(VehicleStat.YAW_SPEED) * Mth.sin(roll * DEG) / Mth.sin(maxBank * DEG));

        float pitchIn = pushHeldSinceGround ? 0.0f : pitchInput;
        float targetRate = pitchIn * getProperties().get(VehicleStat.PITCH_SPEED) * KEYBOARD_PITCH_SCALE;
        pitchRate += (targetRate - pitchRate) * (Math.abs(targetRate) > Math.abs(pitchRate) ? t.pitchResponse : t.pitchRelease);
        float pitch = getXRot() + pitchRate;
        if (rotationTicks > 0) {
            rotationTicks--;
            if (pitchIn == 0.0f && pitch > -t.rotatePitch) {
                // finish the rotation: climb out at rotatePitch. A nose the pilot already raised higher (S held after
                // lift-off) is left alone: clamping it back would snap the jet and the view down in one tick.
                pitch = Math.max(pitch - ROTATE_RATE, -t.rotatePitch);
            }
        } else if (pitchIn == 0.0f) {
            pitch *= 1.0f - getProperties().getAdditive(VehicleStat.STABILIZER);  // gyroscope upgrade still levels the nose
        }
        setXRot(Mth.clamp(pitch, -PITCH_LIMIT, PITCH_LIMIT));
    }

    /**
     * Runway helpers (V3): firm acceleration at full throttle, automatic rotation at {@link JetType#rotateSpeed}
     * (at full throttle whatever the keys, or with S held at any throttle), wheels that stay on the ground otherwise
     * (no ballooning after touchdown, no hop before the rotation speed), and wheel brakes at idle.
     */
    private void groundRoll(JetType t) {
        boolean fullThrottle = getEngineTarget() >= 0.999f;
        if (fullThrottle) {
            float power = getEnginePower();
            setDeltaMovement(getDeltaMovement().add(toVec3d(getForwardDirection().mul(power * power * t.groundBoost))));
        } else if (getEngineTarget() < 0.05f && pitchInput == 0.0f) {
            setDeltaMovement(getDeltaMovement().multiply(t.groundBrake, 1.0, t.groundBrake));
        }

        double speed = getDeltaMovement().length();
        boolean rotate = speed >= t.rotateSpeed && (fullThrottle || pitchInput < 0.0f);
        if (rotate) {
            setXRot(Math.max(getXRot() - ROTATE_RATE, -t.rotatePitch));  // nose up: the jet lifts off within ~3 ticks
            rotationTicks = ROTATION_HOLD_TICKS;
        } else {
            rotationTicks = 0;
            if (getDeltaMovement().y > 0.0) {
                setDeltaMovement(getDeltaMovement().multiply(1.0, 0.0, 1.0));
            }
        }
    }

    /**
     * Called by AircraftEntity.tick (before the physics) with the input-based roll. The keyboard controller sets the
     * bank itself; everywhere else (server, other players, arcade, ground) the bank comes from the real yaw rate, the
     * inverse of the controller's coordinated turn, so everybody sees the pilot's bank.
     */
    @Override
    public void setZRot(float rot) {
        // Own yaw sample: Level.tickNonPassenger has just set yRotO = yRot, so yRotO gives no rate here.
        // This is the yaw change since the previous tick's call, the same on every side.
        float yawRate = Float.isNaN(bankYaw) ? 0.0f : Mth.wrapDegrees(getYRot() - bankYaw);
        bankYaw = getYRot();
        if (flightController && isControlledByLocalInstance()) {
            return;  // keep the controller's bank (updateController sets it this tick)
        }
        if (onGround()) {
            super.setZRot(rot);  // IA: roll * 0.9, wings level out on the runway
            return;
        }
        float yawSpeed = Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED));
        float maxBank = Mth.clamp(getProperties().get(VehicleStat.ROLL_FACTOR), 10.0f, 85.0f);
        float ratio = Mth.clamp(yawRate / yawSpeed, -1.0f, 1.0f) * Mth.sin(maxBank * DEG);
        float target = (float) Math.toDegrees(Math.asin(ratio)) * (1.0f - inWaterLevel);
        super.setZRot(Mth.lerp(getJetType().bankSmoothing, roll, target));
    }

    // --- Controls and camera (guide §9.2) -------------------------------------------------------

    /** This client's player pilots the jet. */
    public boolean isLocalPilot() {
        return level().isClientSide && getControllingPassenger() instanceof Player p && p.isLocalPlayer();
    }

    /** This client pilots the jet in the optional mouse mode (V). ControlMode is client state: never true elsewhere. */
    public boolean isLocalArcade() {
        return ControlMode.mouseAim && isLocalPilot();
    }

    @Override
    public void setInputs(float x, float y, float z) {
        // Raw keys for the keyboard controller and the runway helpers (only the local pilot passes non-zero values)
        rollInput = x;
        pitchInput = z;
        if (isLocalArcade() && getControllingPassenger() instanceof Player pilot) {
            JetType t = getJetType();
            // Steer toward the pilot's view. A pressed key still wins on its axis (W/S taxi, A/D turn in place).
            if (x == 0.0f) {
                float yawError = Mth.wrapDegrees(pilot.getYRot() - getYRot());
                float steer = onGround() ? (float) Mth.clamp(getDeltaMovement().length() / 0.3, 0.0, 1.0) : 1.0f;
                x = Mth.clamp(-yawError * t.arcadeYawGain, -1.0f, 1.0f) * steer;  // x = +1 turns left (yaw decreases)
            }
            if (z > 0.0f && pushHeldSinceGround && !onGround()) {
                z = 0.0f;  // Z still held from the take-off roll: the view steers, as in keyboard mode
            }
            if (z == 0.0f && !onGround()) {
                float pitchError = Mth.wrapDegrees(pilot.getXRot() - getXRot());
                z = Mth.clamp(pitchError * t.arcadePitchGain, -1.0f, 1.0f);  // z = +1 pitches the nose down
            }
        } else if (!onGround()) {
            // Keyboard: the flight controller turns the jet in the air; IA's direct yaw/pitch mapping gets nothing.
            // On the ground IA keeps the keys: nose-wheel steering (Q/D) and taxi push (Z/S).
            x = 0.0f;
            z = 0.0f;
        }
        super.setInputs(x, y, z);  // y (throttle on Space/Shift) untouched
    }

    @Override
    public void copyEntityData(Entity entity) {
        if (entity == getControllingPassenger() && isLocalPilot()) {
            entity.setYBodyRot(getYRot());  // free look: no ±105° clamp for the local pilot
        } else {
            super.copyEntityData(entity);
        }
    }

    /**
     * Keyboard mode chase camera: the local pilot's view turns and pitches with the jet (IA's adaptPlayerRotation is
     * off, so there is no camera roll), and the mouse looks around freely on top of it. Runs during the passenger's
     * tick, after the jet's: yRotO/xRotO are this tick's start values, and the player's own old rotation was saved just
     * before, so the view interpolates smoothly.
     */
    @Override
    public void positionRider(Entity passenger, Entity.MoveFunction positionUpdater) {
        super.positionRider(passenger, positionUpdater);
        if (!ControlMode.mouseAim && hasPassenger(passenger) && passenger == getControllingPassenger() && isLocalPilot()) {
            float yaw = Mth.wrapDegrees(getYRot() - yRotO);
            passenger.setYRot(passenger.getYRot() + yaw);
            passenger.setYHeadRot(passenger.getYHeadRot() + yaw);
            passenger.setXRot(Mth.clamp(passenger.getXRot() + Mth.wrapDegrees(getXRot() - xRotO), -90.0f, 90.0f));
        }
    }

    // --- Collision damage (V3) ---------------------------------------------------------------

    @Override
    public void move(MoverType type, Vec3 movement) {
        Vec3 before = position();
        ownCollisionDamage = true;
        try {
            super.move(type, movement);
        } finally {
            ownCollisionDamage = false;
        }
        if (level().isClientSide && isControlledByLocalInstance() && (verticalCollision || horizontalCollision)) {
            collisionDamage(movement, position().subtract(before));
        }
    }

    /** While our move() runs, IA's built-in collision check sees a fresh hit and skips its own damage message. */
    @Override
    public int getDamageWobbleTicks() {
        return ownCollisionDamage ? 10 : super.getDamageWobbleTicks();
    }

    /**
     * Pilot's client, after a blocked move: IA's CollisionMessage with our own amount.
     * - sink: downward speed the ground stopped (a step-up while taxiing is not an impact, IA counted it as one);
     * - side/ceiling: the speed into the wall or roof, on the axes that actually collided. Not the leftover of the move
     *   after contact: Entity.move clips the move at the obstacle, so that leftover depends on where the wall sat within
     *   the tick (anywhere in (0, v]) and made the same crash cost anything from nothing to everything.
     * Gear down absorbs a sink below {@link #LANDING_SAFE_SINK}; anything under {@link #BUMP_THRESHOLD} is free.
     */
    private void collisionDamage(Vec3 movement, Vec3 actual) {
        Config config = Config.getInstance();
        Vec3 blocked = movement.subtract(actual);
        if (!config.collisionDamage || blocked.length() > movement.length() + maxUpStep() + 0.05) {
            return;  // a teleport or a server correction, not an impact
        }
        double sink = verticalCollisionBelow ? Math.max(0.0, -movement.y) : 0.0;
        // Same per-axis test as Entity.move's horizontalCollision. A step-up keeps x/z, so it stays free.
        double bx = Mth.equal(movement.x, actual.x) ? 0.0 : movement.x;
        double bz = Mth.equal(movement.z, actual.z) ? 0.0 : movement.z;
        double side = horizontalCollision ? Math.hypot(bx, bz) : 0.0;
        // Roof: the climb was cut short (a step-up rises past movement.y and is not one).
        double ceiling = verticalCollision && movement.y > 0.0 && actual.y < movement.y - 1.0E-5 ? movement.y : 0.0;
        double hard = Math.sqrt(side * side + ceiling * ceiling);
        double safeSink = gear > 0.5f ? LANDING_SAFE_SINK : BUMP_THRESHOLD;
        double excess = Math.hypot(Math.max(0.0, hard - BUMP_THRESHOLD), Math.max(0.0, sink - safeSink));
        if (excess <= 0.0) {
            return;
        }
        float repeat = 1.0f - (super.getDamageWobbleTicks() + 1) / 10.0f;  // IA: a hit in the last 10 ticks softens this one
        if (repeat <= 0.0001f) {
            return;
        }
        double impact = Math.hypot(hard, sink) / CRASH_KNEE;
        double growth = Math.min(1.0 + impact * impact, CRASH_GROWTH_CAP);
        float damage = (float) (excess * growth) * config.collisionDamageMultiplier * COLLISION_FACTOR * repeat * repeat;
        NetworkHandler.sendToServer(new CollisionMessage(damage));
    }

    // --- Tick and visuals --------------------------------------------------------------------

    @Override
    public void tick() {
        boolean client = level().isClientSide;
        if (client) {
            adaptPlayerRotation = !isLocalPilot();  // the pilot's camera never rolls; keyboard mode follows the nose itself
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

        // Control surfaces from the actual rotation rates: the same on the pilot's client and everywhere else.
        float pitchCmd = Mth.clamp(Mth.wrapDegrees(getXRot() - xRotO) / Math.max(0.1f, getProperties().get(VehicleStat.PITCH_SPEED)), -1.0f, 1.0f); // + = nose down
        float yawCmd = Mth.clamp(-Mth.wrapDegrees(getYRot() - yRotO) / Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED)), -1.0f, 1.0f); // + = left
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
        return !onGround() && heightAboveGround > STALL_WARNING_HEIGHT && visualSpeed < getJetType().stallSpeed * 1.05;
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
