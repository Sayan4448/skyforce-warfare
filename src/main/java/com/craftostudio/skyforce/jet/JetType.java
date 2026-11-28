package com.craftostudio.skyforce.jet;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Per-jet tuning that the shared {@link JetEntity} code reads. Base flight stats (engine speed, friction, turn rates,
 * durability, fuel...) live in data/skyforce/aircraft/&lt;id&gt;.json; this holds what IA's JSON cannot express.
 * Speeds in blocks per tick (1 b/t = 72 km/h), heights in blocks, angles in degrees.
 * V3: every length is at model scale {@link #SCALE} (the V1/V2 models were scaled up by 1.5 so the pilot fits inside).
 * The builder defaults are the Faucon's V3 values, so {@code builder("faucon").build()} is the Faucon.
 * Common code: no client classes.
 */
public final class JetType {
    /** V3 model scale of the jets (V3-CONTRACT §0): every V1/V2 coordinate times this. */
    public static final double SCALE = 1.5;

    /** Entity, model ({@code assets/skyforce/objects/<id>.bbmodel}) and JSON id. */
    public final String id;

    // Flight model
    /** Below this speed the wings stop carrying the jet: gravity comes back and the nose drops. */
    public final float stallSpeed;
    /** Extra thrust per tick at full power with the afterburner lit; 0 = this jet has no afterburner. */
    public final float afterburnerThrust;
    public final float afterburnerFuelFactor;
    /** Hard speed cap. Dedicated servers reject vehicle moves above ~10 b/t. */
    public final float maxSpeed;
    /** Velocity lost per tick with the gear fully down, in the air. */
    public final float gearDrag;
    /** Nose drop per tick at zero speed when stalled. */
    public final float stallPitchDown;
    /** How fast the bank seen by others (derived from the turn rate) follows it (0..1 per tick). Higher = snappier. */
    public final float bankSmoothing;
    /** Mouse arcade: input per degree of error between the view and the nose. */
    public final float arcadeYawGain;
    public final float arcadePitchGain;
    /** Engine spool time constant in ticks (IA's default is 20): the power follows the throttle this fast. */
    public final float spoolTicks;

    // Take-off and landing (V3)
    /** Rotation speed: from here, at full throttle (or with S held) the nose lifts on its own and the jet takes off. */
    public final float rotateSpeed;
    /** Nose-up attitude the rotation aims for, in degrees. */
    public final float rotatePitch;
    /** Extra forward acceleration per tick on the runway at full throttle (times power²): a short, firm take-off roll. */
    public final float groundBoost;
    /** Wheel brakes per tick when rolling with the throttle at idle and no taxi key: the jet stops after touchdown. */
    public final float groundBrake;

    // Keyboard flight controller (V3): Q/D bank toward a target, released = wings level; the bank turns the nose
    /** Fraction of the remaining bank error closed per tick. */
    public final float rollResponse;
    /** Maximum roll rate in degrees per tick. */
    public final float rollRate;
    /** Fraction of the pitch-rate error closed per tick while the rate builds up, and while it settles back. */
    public final float pitchResponse;
    public final float pitchRelease;

    // Landing gear automation (hysteresis), heights above the ground
    public final double gearUpHeight;
    public final double gearUpSpeed;
    public final double gearDownHeight;
    public final double gearDownSpeed;

    // Visuals and sound
    /** Nozzle exits in vehicle space (+X = pilot's left, +Z = nose): heat smoke and afterburner flame licks. */
    public final List<Vec3> nozzles;
    public final boolean hasRudder;
    /** Elevator (or elevon) deflection at full pitch command, and the extra differential at full roll rate. */
    public final float elevatorPitchDeg;
    public final float elevatorRollDeg;
    public final float rudderDeg;
    /** Multipliers on the shared engine loop. */
    public final float soundPitch;
    public final float soundVolume;
    /** Volume > 1 only widens the hearing range of the afterburner ignition sound (16 * volume blocks). */
    public final float afterburnerVolume;
    /** Extra third-person camera distance (added to the vanilla 4 blocks). */
    public final double zoom;
    public final float shadowRadius;
    /** Length in blocks of the afterburner flame mesh at scale 1, from its group pivot (the nozzle) to the tip. */
    public final float flameModelLength;
    /** The afterburner group holds several flames side by side: do not scale it in X (it would shift them). */
    public final boolean multiFlame;

    /** Radar and missile lock-on against this jet take {@link Stealthy#LOCK_TIME_FACTOR} times longer. */
    public final boolean stealthy;

    private JetType(Builder b) {
        id = b.id;
        stallSpeed = b.stallSpeed;
        afterburnerThrust = b.afterburnerThrust;
        afterburnerFuelFactor = b.afterburnerFuelFactor;
        maxSpeed = b.maxSpeed;
        gearDrag = b.gearDrag;
        stallPitchDown = b.stallPitchDown;
        bankSmoothing = b.bankSmoothing;
        arcadeYawGain = b.arcadeYawGain;
        arcadePitchGain = b.arcadePitchGain;
        spoolTicks = b.spoolTicks;
        rotateSpeed = b.rotateSpeed;
        rotatePitch = b.rotatePitch;
        groundBoost = b.groundBoost;
        groundBrake = b.groundBrake;
        rollResponse = b.rollResponse;
        rollRate = b.rollRate;
        pitchResponse = b.pitchResponse;
        pitchRelease = b.pitchRelease;
        gearUpHeight = b.gearUpHeight;
        gearUpSpeed = b.gearUpSpeed;
        gearDownHeight = b.gearDownHeight;
        gearDownSpeed = b.gearDownSpeed;
        nozzles = List.copyOf(b.nozzles);
        hasRudder = b.hasRudder;
        elevatorPitchDeg = b.elevatorPitchDeg;
        elevatorRollDeg = b.elevatorRollDeg;
        rudderDeg = b.rudderDeg;
        soundPitch = b.soundPitch;
        soundVolume = b.soundVolume;
        afterburnerVolume = b.afterburnerVolume;
        zoom = b.zoom;
        shadowRadius = b.shadowRadius;
        flameModelLength = b.flameModelLength;
        multiFlame = b.multiFlame;
        stealthy = b.stealthy;
    }

    public boolean hasAfterburner() {
        return afterburnerThrust > 0.0f;
    }

    /** Height of the nozzles (mean), for sounds emitted at the tail. */
    public float nozzleY() {
        double sum = 0.0;
        for (Vec3 n : nozzles) {
            sum += n.y;
        }
        return nozzles.isEmpty() ? (float) SCALE : (float) (sum / nozzles.size());
    }

    public static Builder builder(String id) {
        return new Builder(id);
    }

    /** A V1/V2 model-space point at the V3 scale. */
    public static Vec3 scaled(double x, double y, double z) {
        return new Vec3(x * SCALE, y * SCALE, z * SCALE);
    }

    /** Defaults = Faucon V3. Lengths already at {@link #SCALE}. */
    public static final class Builder {
        private final String id;
        private float stallSpeed = 0.9f;
        private float afterburnerThrust = 0.016f;
        private float afterburnerFuelFactor = 3.0f;
        private float maxSpeed = 7.0f;
        private float gearDrag = 0.0015f;
        private float stallPitchDown = 1.5f;
        private float bankSmoothing = 0.2f;
        private float arcadeYawGain = 1.0f / 30.0f;   // step-tested on the Faucon: no overshoot
        private float arcadePitchGain = 1.0f / 35.0f;
        private float spoolTicks = 8.0f;
        private float rotateSpeed = 0.85f;
        private float rotatePitch = 9.0f;
        private float groundBoost = 0.016f;
        private float groundBrake = 0.985f;
        private float rollResponse = 0.16f;
        private float rollRate = 5.0f;
        private float pitchResponse = 0.22f;
        private float pitchRelease = 0.35f;
        private double gearUpHeight = 4.5 * SCALE;
        private double gearUpSpeed = 1.0;
        private double gearDownHeight = 4.0 * SCALE;
        private double gearDownSpeed = 0.9;
        private List<Vec3> nozzles = List.of(scaled(0.0, 1.0, -3.7));
        private boolean hasRudder = true;
        private float elevatorPitchDeg = 20.0f;
        private float elevatorRollDeg = 10.0f;
        private float rudderDeg = 18.0f;
        private float soundPitch = 1.0f;
        private float soundVolume = 1.0f;
        private float afterburnerVolume = 4.0f;
        private double zoom = 8.0 * SCALE;
        private float shadowRadius = (float) (2.0 * SCALE);
        private float flameModelLength = (float) (26.6 / 16.0 * SCALE);
        private boolean multiFlame = false;
        private boolean stealthy = false;

        private Builder(String id) {
            this.id = id;
        }

        public Builder stallSpeed(float v) { stallSpeed = v; return this; }
        /** No afterburner: no thrust, no flame, no ignition sound, the key does nothing. */
        public Builder noAfterburner() { afterburnerThrust = 0.0f; return this; }
        public Builder afterburner(float thrust, float fuelFactor) { afterburnerThrust = thrust; afterburnerFuelFactor = fuelFactor; return this; }
        public Builder maxSpeed(float v) { maxSpeed = v; return this; }
        public Builder gearDrag(float v) { gearDrag = v; return this; }
        public Builder stallPitchDown(float v) { stallPitchDown = v; return this; }
        public Builder bankSmoothing(float v) { bankSmoothing = v; return this; }
        public Builder arcadeGains(float yaw, float pitch) { arcadeYawGain = yaw; arcadePitchGain = pitch; return this; }
        public Builder spoolTicks(float v) { spoolTicks = v; return this; }
        public Builder takeOff(float rotateSpeed, float rotatePitch, float groundBoost) {
            this.rotateSpeed = rotateSpeed; this.rotatePitch = rotatePitch; this.groundBoost = groundBoost; return this;
        }
        public Builder groundBrake(float v) { groundBrake = v; return this; }
        public Builder roll(float response, float maxRate) { rollResponse = response; rollRate = maxRate; return this; }
        public Builder pitch(float response, float release) { pitchResponse = response; pitchRelease = release; return this; }
        public Builder gearUp(double height, double speed) { gearUpHeight = height; gearUpSpeed = speed; return this; }
        public Builder gearDown(double height, double speed) { gearDownHeight = height; gearDownSpeed = speed; return this; }
        public Builder nozzles(Vec3... v) { nozzles = List.of(v); return this; }
        public Builder noRudder() { hasRudder = false; return this; }
        public Builder elevators(float pitchDeg, float rollDeg) { elevatorPitchDeg = pitchDeg; elevatorRollDeg = rollDeg; return this; }
        public Builder rudderDeg(float v) { rudderDeg = v; return this; }
        public Builder sound(float pitch, float volume) { soundPitch = pitch; soundVolume = volume; return this; }
        public Builder afterburnerVolume(float v) { afterburnerVolume = v; return this; }
        public Builder zoom(double v) { zoom = v; return this; }
        public Builder shadowRadius(float v) { shadowRadius = v; return this; }
        public Builder flameModelLength(float blocks) { flameModelLength = blocks; return this; }
        public Builder multiFlame() { multiFlame = true; return this; }
        public Builder stealthy() { stealthy = true; return this; }

        public JetType build() {
            return new JetType(this);
        }
    }
}
