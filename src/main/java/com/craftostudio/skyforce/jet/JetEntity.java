package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.jet.client.JetEffects;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.weapon.MissileEntity;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.LivingEntity;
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
 * Flight is simulated on the pilot's client (IA design); the afterburner flag and (V4) the bank are the extra synced
 * state. Gear, canopy and control surfaces are derived on every side from synced data (position, rotation, passengers).
 * <p>
 * V4: no pitch limit. Holding S flies a full loop, double-tapping Q/D flies an aileron roll. The attitude is stored
 * canonically ({@link Attitude}: |pitch| <= 90, what the server accepts); past the vertical the jet switches Euler
 * triple ({@link #flipFamily}) with its start-of-tick values and its riders, so nothing that interpolates ever jumps.
 * The camera of the local rider is built every frame by jet.client.CockpitCamera ({@link CockpitView}).
 */
public abstract class JetEntity extends AirplaneEntity implements Stealthy, CockpitView {
    private static final EntityDataAccessor<Boolean> AFTERBURNER = SynchedEntityData.defineId(JetEntity.class, EntityDataSerializers.BOOLEAN);
    /** Bank (roll, degrees, canonical triple) of the side that flies the jet: the pilot's client, or the server. */
    private static final EntityDataAccessor<Float> BANK = SynchedEntityData.defineId(JetEntity.class, EntityDataSerializers.FLOAT);
    private static final float DEG = Mth.DEG_TO_RAD;

    // Ground probe straight down: the gear logic needs a few blocks over its retract height, the pilot's HUD up to HUD_PROBE
    private static final double GEAR_PROBE = 12.0;
    public static final double HUD_PROBE = 256.0;
    private static final double STALL_WARNING_HEIGHT = 2.5 * JetType.SCALE;

    // Keyboard flight controller
    /** Keyboard pitch rate = JSON pitchSpeed times this (the full IA rate made one key tap worth ~10°). */
    private static final float KEYBOARD_PITCH_SCALE = 0.7f;
    /**
     * V4 loops: a pitch key held longer than {@link #SUSTAINED_PULL_TICKS} raises the rate to this share of pitchSpeed
     * over {@link #SUSTAINED_RAMP_TICKS}. Taps and short holds keep the V3 feel; a held S loops the Faucon in ~5 s
     * (~70 blocks high, never below 1.4 b/t; simulated). There is no pitch limit any more.
     */
    private static final float SUSTAINED_PITCH_SCALE = 1.1f;
    private static final int SUSTAINED_PULL_TICKS = 20;
    private static final int SUSTAINED_RAMP_TICKS = 20;
    /**
     * The keyboard controller works in the Euler triple whose bank is within ±90° (the pilot's head up): S always pulls
     * toward the head, through the vertical and over the top. The triple switches at |bank| = 90° ± this.
     */
    private static final float FRAME_HYSTERESIS = 10.0f;
    /** A second press of Q or D within this many ticks of the first flies a full aileron roll that way. */
    private static final int DOUBLE_TAP_TICKS = 7;
    /** V7 evasive barrel roll rate (degrees per tick): 360° in 0.75 s (V4 flew 18). */
    private static final float AILERON_ROLL_RATE = 24.0f;
    /** Peak sideways slip during the roll (blocks per tick, sine profile): about 5.7 blocks off the old line. */
    private static final double EVASIVE_SLIP = 0.6;
    /** Server: each missile locked on the jet loses its lock with this chance when the roll starts. */
    private static final float LOCK_BREAK_CHANCE = 0.5f;
    private static final double LOCK_BREAK_RANGE = 160.0;
    /** Server: at most one lock-break attempt per roll (rate limit of JetRollMessage). */
    private static final int EVASIVE_COOLDOWN = 100; // client-triggered: keep it well above one roll (security review)
    /** Mouse mode steers toward the view, whose pitch stops at ±90: it never loops. */
    private static final float ARCADE_PITCH_LIMIT = 89.0f;
    /** The pilot's client sends its bank once it moved by this much (degrees). */
    private static final float BANK_SYNC_STEP = 0.5f;
    /** Server: bank messages accepted per jet and per tick (the pilot sends at most one). */
    private static final int BANK_MESSAGES_PER_TICK = 3;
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
    // V4 loops and rolls (controlling side only)
    private boolean invertedFrame;                      // the controller flies the other Euler triple (bank past ±90)
    private boolean uprighting;                         // rolling back upright after inverted flight: no turn yet
    private int pullTicks;                              // ticks the current pitch key has been held
    private float pullSign;
    private float prevRollInput;
    private int lastTapTick = -100;
    private float lastTapSign;
    private float aileronRoll;                          // degrees of aileron roll left to fly, signed (+ = to the right)
    /** Missiles already given their lock-break chance: one roll of the dice per missile, however often the pilot rolls. */
    private final java.util.Set<java.util.UUID> rolledAgainst = new java.util.HashSet<>();
    private long lastEvasive = -1000L;                  // server: game time of the last lock-break attempt
    // V4 bank sync
    private float sentBank = Float.NaN;                 // pilot's client: last bank sent
    private int sentBankTick;
    private long bankStamp;                             // server: rate limit of the bank messages
    private int bankCount;
    private boolean remoteFlipped;                      // remote clients: interpolating the other triple of the synced attitude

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
        entityData.define(BANK, 0.0f);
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
    protected SoundEvent getEngineStartSound() {
        return SoundEvents.EMPTY;  // V7: no piston crank at start-up, the turbine loop spools up on its own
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
            canonicalize();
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
            pullTicks = 0;
            aileronRoll = 0.0f;
            invertedFrame = false;
            uprighting = false;
            if (isLocalArcade()) {
                setXRot(Mth.clamp(getXRot(), -ARCADE_PITCH_LIMIT, ARCADE_PITCH_LIMIT));
            }
        }

        if (onGround()) {
            groundRoll(t);
        }

        if (isAfterburnerActive()) {
            float power = getEnginePower();
            setDeltaMovement(getDeltaMovement().add(toVec3d(getForwardDirection().mul(power * power * t.afterburnerThrust))));
        }

        double speed = getDeltaMovement().length();
        // Canonical pitch here (flyKeyboard ends canonical): +xRot is nose down toward the ground whatever the bank,
        // so at the top of a slow loop the stall drop pulls the nose on through the loop.
        if (!onGround() && !wasTouchingWater && speed < t.stallSpeed && getXRot() < 60.0f) {
            setXRot(getXRot() + (float) (1.0 - speed / t.stallSpeed) * t.stallPitchDown);  // +xRot = nose down
        }
        if (speed > t.maxSpeed) {
            setDeltaMovement(getDeltaMovement().scale(t.maxSpeed / speed));
        }
        canonicalize();
    }

    /**
     * Keyboard flight (V3, V4 loops): Q/D bank toward a target bank and the wings level out again when released; the
     * bank turns the nose (coordinated turn, full bank = the JSON yaw speed); Z/S command a pitch rate that builds up
     * and settles smoothly, with no limit (a held S flies a loop); with no key the jet holds its attitude.
     * <p>
     * It flies the Euler triple whose bank is within ±90° (the "working frame", the pilot's head up): pitch then always
     * means toward the head or the feet, and the frame stays continuous through a loop while the canonical triple
     * flips at the vertical. Wings-level while a pitch key is held means level in that frame (along the loop), so the
     * auto-level never fights a loop. Inverted with no pitch key, the jet rolls back upright the short way (Q/D roll
     * it their way meanwhile). A double tap of Q/D flies a full aileron roll.
     */
    private void flyKeyboard(JetType t) {
        float maxBank = Mth.clamp(getProperties().get(VehicleStat.ROLL_FACTOR), 10.0f, 85.0f);
        float pitchIn = pushHeldSinceGround ? 0.0f : pitchInput;
        boolean pulling = pitchIn != 0.0f;
        pullTicks = pulling && pitchIn == pullSign ? pullTicks + 1 : pulling ? 1 : 0;
        pullSign = pitchIn;

        invertedFrame = Math.abs(Mth.wrapDegrees(roll)) > 90.0f + (invertedFrame ? -FRAME_HYSTERESIS : FRAME_HYSTERESIS);
        if (invertedFrame) {
            flipFamily();  // bank now within about ±100°
        }
        boolean recovering = invertedFrame && !pulling;  // upside down, nothing pulled: roll back upright
        if (recovering) {
            uprighting = true;
        } else if (pulling || Math.abs(roll) <= maxBank) {
            uprighting = false;  // back within a normal bank (or pulling again): turns as usual
        }

        // Roll
        boolean aileron = aileronRoll != 0.0f;
        float rollDelta;
        if (aileron) {
            rollDelta = Math.copySign(Math.min(AILERON_ROLL_RATE, Math.abs(aileronRoll)), aileronRoll);
            aileronRoll -= rollDelta;
        } else if (recovering) {
            // The canonical bank is past ±90°: the upright target only takes over once the frame switches back.
            float side = rollInput != 0.0f ? -Math.signum(rollInput) : roll >= 0.0f ? 1.0f : -1.0f;
            rollDelta = side * t.rollRate;
        } else {
            float targetBank = -rollInput * maxBank * (1.0f - inWaterLevel);  // IA roll convention: negative = left wing down
            rollDelta = Mth.clamp((targetBank - roll) * t.rollResponse, -t.rollRate, t.rollRate);
        }
        roll += rollDelta;

        // Coordinated turn, fading out near the vertical and reversing past it (lift points the other way over the top).
        // None during an aileron roll (it would wobble the heading) or while rolling back upright, until the bank is
        // back within the normal maximum (else the roll-out would swing the heading by ~35°).
        if (!aileron && !uprighting) {
            float overTheTop = Mth.clamp(3.0f * Mth.cos(getXRot() * DEG), -1.0f, 1.0f);
            setYRot(getYRot() + getProperties().get(VehicleStat.YAW_SPEED) * Mth.sin(roll * DEG) / Mth.sin(maxBank * DEG) * overTheTop);
        }

        // Pitch: rate-based, a sustained pull tightens up for loops
        float scale = KEYBOARD_PITCH_SCALE;
        if (pullTicks > SUSTAINED_PULL_TICKS) {
            float ramp = Math.min(1.0f, (pullTicks - SUSTAINED_PULL_TICKS) / (float) SUSTAINED_RAMP_TICKS);
            scale = Mth.lerp(ramp, KEYBOARD_PITCH_SCALE, SUSTAINED_PITCH_SCALE);
        }
        float targetRate = pitchIn * getProperties().get(VehicleStat.PITCH_SPEED) * scale;
        pitchRate += (targetRate - pitchRate) * (Math.abs(targetRate) > Math.abs(pitchRate) ? t.pitchResponse : t.pitchRelease);
        float pitch = getXRot() + pitchRate;
        boolean stabilize = false;
        if (rotationTicks > 0) {
            rotationTicks--;
            if (pitchIn == 0.0f && pitch > -t.rotatePitch && !invertedFrame) {
                // finish the rotation: climb out at rotatePitch. A nose the pilot already raised higher (S held after
                // lift-off) is left alone: clamping it back would snap the jet and the view down in one tick.
                pitch = Math.max(pitch - ROTATE_RATE, -t.rotatePitch);
            }
        } else {
            stabilize = pitchIn == 0.0f;
        }
        setXRot(pitch);  // IA keeps it in [-180, 180)
        canonicalize();
        if (stabilize) {
            // gyroscope upgrade still levels the nose, toward the horizon whatever the bank (canonical pitch)
            setXRot(getXRot() * (1.0f - getProperties().getAdditive(VehicleStat.STABILIZER)));
        }
    }

    /**
     * Back to the canonical triple (|pitch| <= 90, the one the server accepts) once the nose went past the vertical;
     * roll kept in [-180, 180) and yaw within a few turns, each with its start-of-tick value, so interpolation is
     * untouched.
     */
    private void canonicalize() {
        if (Math.abs(Mth.wrapDegrees(getXRot())) > 90.0f) {
            flipFamily();
        }
        normalizeRoll();
        if (Math.abs(getYRot()) > 3600.0f) {
            float shift = 360.0f * Math.round(getYRot() / 360.0f);
            setYRot(getYRot() - shift);
            yRotO -= shift;
            if (!Float.isNaN(bankYaw)) {
                bankYaw -= shift;
            }
        }
    }

    /**
     * Switches to the other Euler triple of the same attitude, (yaw + 180, 180 - pitch, roll + 180). The start-of-tick
     * values (yRotO, xRotO, prevRoll) move to that triple too, so the renderer's and the camera's plain lerps stay
     * continuous. The riders' look is a world direction (CockpitView convention) and does not change; only their seated
     * body, which copyEntityData sets to the jet's yaw, turns with the triple so its render lerp does not spin. The half
     * turn is taken toward yaw 0: inverted flight flips there and back every tick, and that keeps the yaws from creeping
     * up by 360° each time.
     */
    private void flipFamily() {
        float turn = getYRot() > 0.0f ? -180.0f : 180.0f;
        float pitch = Attitude.flipPitch(getXRot());
        float oldPitch = Attitude.flipPitch(xRotO);
        setYRot(getYRot() + turn);
        yRotO += turn;
        setXRot(pitch);
        xRotO = pitch + Mth.wrapDegrees(oldPitch - pitch);
        roll += 180.0f;
        prevRoll += 180.0f;
        normalizeRoll();
        if (!Float.isNaN(bankYaw)) {
            bankYaw += turn;
        }
        for (Entity passenger : getPassengers()) {
            if (passenger instanceof LivingEntity living) {
                living.yBodyRot += turn;
                living.yBodyRotO += turn;
            }
        }
    }

    /** Roll into [-180, 180) with prevRoll along (the per-tick roll change is unchanged). */
    private void normalizeRoll() {
        float wrapped = Mth.wrapDegrees(roll);
        if (wrapped != roll) {
            prevRoll += wrapped - roll;
            roll = wrapped;
        }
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
     * Called by AircraftEntity.tick (before the physics) with the input-based roll.
     * - Flying side (the pilot's client, or the server for an unmanned jet): the keyboard controller sets the bank
     *   itself; mouse mode and the runway use the V3 rules (bank from the real yaw rate, IA's roll * 0.9 on the ground).
     * - Every other side follows the flying side's synced bank (V4): with loops and inverted flight the bank can no
     *   longer be derived from the turn rate. The server takes it as is; remote clients ease toward it at the pace of
     *   IA's position and rotation interpolation, so roll, yaw and pitch stay in step.
     */
    @Override
    public void setZRot(float rot) {
        // Own yaw sample: Level.tickNonPassenger has just set yRotO = yRot, so yRotO gives no rate here.
        // This is the yaw change since the previous tick's call, the same on every side.
        float yawRate = Float.isNaN(bankYaw) ? 0.0f : Mth.wrapDegrees(getYRot() - bankYaw);
        bankYaw = getYRot();
        if (!isControlledByLocalInstance()) {
            float target = entityData.get(BANK) + (remoteFlipped ? 180.0f : 0.0f);
            float share = !level().isClientSide ? 1.0f : interpolationSteps > 0 ? 1.0f / interpolationSteps : 0.5f;
            super.setZRot(prevRoll + Mth.wrapDegrees(target - prevRoll) * share);
            normalizeRoll();
            return;
        }
        if (flightController) {
            return;  // keep the controller's bank (updateController sets it this tick)
        }
        if (onGround()) {
            super.setZRot(rot);  // IA: roll * 0.9, wings level out on the runway
            normalizeRoll();
            return;
        }
        float yawSpeed = Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED));
        float maxBank = Mth.clamp(getProperties().get(VehicleStat.ROLL_FACTOR), 10.0f, 85.0f);
        float ratio = Mth.clamp(yawRate / yawSpeed, -1.0f, 1.0f) * Mth.sin(maxBank * DEG);
        float target = (float) Math.toDegrees(Math.asin(ratio)) * (1.0f - inWaterLevel);
        super.setZRot(roll + Mth.wrapDegrees(target - roll) * getJetType().bankSmoothing);
        normalizeRoll();
    }

    /** Server: the pilot's bank (JetAttitudeMessage, already validated: sender = this jet's pilot, finite value). */
    void receiveBank(float bank) {
        long now = level().getGameTime();
        if (now != bankStamp) {
            bankStamp = now;
            bankCount = 0;
        }
        if (++bankCount <= BANK_MESSAGES_PER_TICK) {
            entityData.set(BANK, Mth.wrapDegrees(bank));
        }
    }

    /** Pilot's client, after the tick: send the bank once it moved (and after a while even if it barely did). */
    private void syncBank() {
        float bank = roll;
        boolean moved = Float.isNaN(sentBank) || Math.abs(Mth.wrapDegrees(bank - sentBank)) >= BANK_SYNC_STEP;
        if (moved || (bank != sentBank && tickCount - sentBankTick >= 20)) {
            sentBank = bank;
            sentBankTick = tickCount;
            NetworkHandler.sendToServer(new JetAttitudeMessage(bank));
        }
    }

    /**
     * Remote clients: IA interpolates yaw and pitch toward each packet. Past the vertical the pilot sends the other
     * Euler triple of nearly the same attitude (yaw + 180, mirrored pitch): aim at whichever triple is closer to the
     * current one, so the jet keeps flying over the top instead of spinning half a turn around; the synced bank gets
     * the same half turn (see setZRot).
     * <p>
     * Yaw and pitch alone decide (the two triples are half a turn apart in yaw). Not the synced bank: ServerEntity
     * sends the rotation packet before the entity data of the same tick, so at the flip BANK still holds the pre-flip
     * value here. Its 180° term then cancelled the yaw term and the lagging pitch picked the wrong triple at both
     * verticals of every loop: the remote jet twisted by up to ~35° for about a second.
     */
    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean interpolate) {
        super.lerpTo(x, y, z, yaw, pitch, steps, interpolate);
        float flipped = Attitude.flipPitch(pitch);
        float direct = Math.abs(Mth.wrapDegrees(yaw - getYRot())) + Math.abs(Mth.wrapDegrees(pitch - getXRot()));
        float other = Math.abs(Mth.wrapDegrees(yaw + 180.0f - getYRot())) + Math.abs(Mth.wrapDegrees(flipped - getXRot()));
        remoteFlipped = other < direct;
        if (remoteFlipped) {
            serverYRot = yaw + 180.0f;
            serverXRot = flipped;
        }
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
        if (x != 0.0f && prevRollInput == 0.0f) {
            // A fresh Q/D press: the second one within DOUBLE_TAP_TICKS flies an aileron roll that way (airborne,
            // keyboard mode). The opposite key cancels a roll in progress.
            float sign = Math.signum(x);
            if (aileronRoll != 0.0f && Math.signum(aileronRoll) == sign) {
                aileronRoll = 0.0f;  // a roll to the left is negative while Q is +1: same sign = the other key
            } else if (sign == lastTapSign && tickCount - lastTapTick <= DOUBLE_TAP_TICKS && !onGround() && !isLocalArcade()) {
                aileronRoll = -sign * 360.0f;
                lastTapTick = -100;
                if (isLocalPilot()) NetworkHandler.sendToServer(new JetRollMessage());  // the server may break missile locks
            } else {
                lastTapTick = tickCount;
                lastTapSign = sign;
            }
        }
        prevRollInput = x;
        rollInput = x;
        pitchInput = z;
        if (isLocalArcade() && getControllingPassenger() instanceof Player pilot) {
            JetType t = getJetType();
            // Steer toward the pilot's view. A pressed key still wins on its axis (W/S taxi, A/D turn in place).
            // The player's rotation is the world aim (CockpitView convention, both modes).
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
        if (level().isClientSide && entity instanceof Player player && player.isLocalPlayer()) {
            // Free look, no ±105° clamp, for the local rider (any seat): its rotation is the world look that
            // CockpitCamera writes every frame, IA's clamp would turn it against the jet's yaw.
            entity.setYBodyRot(getYRot());
        } else if (level().isClientSide && remoteFlipped && !isControlledByLocalInstance()) {
            // A remote rider's yaw is its world look, which faces the canonical yaw (the nose heading), and this client
            // flies the other triple (yaw + 180): turn the head back by that half turn instead of letting IA clamp it sideways.
            entity.setYBodyRot(getYRot());
            float relative = Mth.clamp(Mth.wrapDegrees(entity.getYRot() - getYRot() + 180.0f), -105.0f, 105.0f);
            entity.setYHeadRot(getYRot() + relative);
        } else {
            super.copyEntityData(entity);
        }
    }

    @Override
    public boolean cockpitFollows(Entity rider) {
        return !(ControlMode.mouseAim && rider == getControllingPassenger());  // mouse mode: the view is the world aim
    }

    /** The local player rides this jet (any seat). */
    private boolean hasLocalRider() {
        for (Entity passenger : getPassengers()) {
            if (passenger instanceof Player player && player.isLocalPlayer()) {
                return true;
            }
        }
        return false;
    }

    /** No pitch for IA's camera hook while CockpitCamera sets up this jet's camera (CockpitView.Window). */
    @Override
    public float getViewXRot(float partialTick) {
        return CockpitView.Window.isOpenFor(this) ? 0.0f : super.getViewXRot(partialTick);
    }

    /** No roll for IA's camera hook while CockpitCamera sets up this jet's camera (CockpitView.Window). */
    @Override
    public float getRoll(float tickDelta) {
        return CockpitView.Window.isOpenFor(this) ? 0.0f : super.getRoll(tickDelta);
    }

    // --- Collision damage (V3) ---------------------------------------------------------------

    @Override
    public void move(MoverType type, Vec3 movement) {
        Vec3 before = position();
        if (type == MoverType.SELF && aileronRoll != 0.0f && level().isClientSide && isControlledByLocalInstance()) {
            movement = movement.add(evasiveSlip(movement));
        }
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

    /**
     * V7 barrel roll: the controlling side slides sideways (horizontal, square to the flight path) on a sine profile
     * over the roll. A position offset, not velocity: IA's convertPower would bend a sideways velocity back at once.
     */
    private Vec3 evasiveSlip(Vec3 movement) {
        double h = Math.hypot(movement.x, movement.z);
        if (h < 1.0E-3) return Vec3.ZERO;
        float left = Math.abs(aileronRoll) / 360.0f;  // 1 at the start, 0 at the end
        double s = Math.copySign(EVASIVE_SLIP * Mth.sin(left * Mth.PI), aileronRoll) / h;
        return new Vec3(-movement.z * s, 0.0, movement.x * s);  // + = to the pilot's right
    }

    /**
     * Server: the pilot started a barrel roll (JetRollMessage, sender = this jet's pilot). Every missile locked on the
     * jet or one of its riders loses the lock with {@link #LOCK_BREAK_CHANCE}; it then flies on unguided.
     */
    void evasiveRoll(Player pilot) {
        long now = level().getGameTime();
        if (now - lastEvasive < EVASIVE_COOLDOWN || onGround()) return;
        lastEvasive = now;
        if (rolledAgainst.size() > 64) rolledAgainst.clear(); // shortcut: old missile ids are long gone by then
        boolean broken = false;
        for (MissileEntity m : level().getEntitiesOfClass(MissileEntity.class, getBoundingBox().inflate(LOCK_BREAK_RANGE))) {
            Entity target = m.getTarget();
            if (target != null && target.getRootVehicle() == this && rolledAgainst.add(m.getUUID()) && random.nextFloat() < LOCK_BREAK_CHANCE) {
                m.setTarget(null);
                broken = true;
            }
        }
        if (broken) {
            pilot.displayClientMessage(Component.translatableWithFallback("message.skyforce.jet.lock_broken", "Missile lock broken!")
                    .withStyle(ChatFormatting.GREEN), true);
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
            // A local rider's rotation is the world look, written every frame by CockpitCamera (keyboard flight) or
            // turned by the mouse alone (mouse mode): IA must not add the jet's yaw to it. Other clients keep IA's follow.
            adaptPlayerRotation = !hasLocalRider();
            if (!isControlledByLocalInstance() && interpolationSteps > 0) {
                // IA wraps the current pitch at ±180 (inverted flight) but not its target: keep the target on the near side
                serverXRot = getXRot() + Mth.wrapDegrees((float) serverXRot - getXRot());
            }
        }

        super.tick();

        if (!client && !(getControllingPassenger() instanceof Player)
                && Math.abs(Mth.wrapDegrees(entityData.get(BANK) - roll)) > 0.05f) {
            entityData.set(BANK, roll);  // the server flies an unmanned jet: everyone follows its bank
        }
        if (client) {
            Attitude.keepYawContinuous(this);
            if (isLocalPilot() && isControlledByLocalInstance()) {
                syncBank();
            } else {
                sentBank = Float.NaN;  // a new pilot sends again from the start
            }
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
        // In the jet's own frame, whatever Euler triple this side holds (the pilot's canonical one has roll ±180 over
        // the top of a loop, remote clients interpolate the continuous one): an Euler pitch rate is a body pitch rate
        // times the sign of cos(roll), an Euler yaw rate a body yaw rate times the sign of cos(roll)·cos(pitch), and
        // both signs come out the same in either triple. Head up (V3 flight) both are +1.
        float rollCos = Mth.cos(roll * DEG);
        float pitchSense = rollCos >= 0.0f ? 1.0f : -1.0f;
        float yawSense = rollCos * Mth.cos(getXRot() * DEG) >= 0.0f ? 1.0f : -1.0f;
        float pitchCmd = pitchSense * Mth.clamp(Mth.wrapDegrees(getXRot() - xRotO) / Math.max(0.1f, getProperties().get(VehicleStat.PITCH_SPEED)), -1.0f, 1.0f); // + = nose down
        float yawCmd = yawSense * Mth.clamp(-Mth.wrapDegrees(getYRot() - yRotO) / Math.max(0.1f, getProperties().get(VehicleStat.YAW_SPEED)), -1.0f, 1.0f); // + = left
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
