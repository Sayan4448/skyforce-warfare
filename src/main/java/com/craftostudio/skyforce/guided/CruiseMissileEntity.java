package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.util.FarEffects;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Big cruise missile flown by its owner from its nose camera (cruise_missile_remote). Launched from the pilot's eyes,
 * nose at least {@link #LAUNCH_PITCH} up: a {@link #BOOSTER_STEPS}-step booster phase (faster, half turn rate, big
 * flame), then cruise. Keyboard: forward / back pitch, left / right yaw, jump = boost (fuel {@link #BOOST_FUEL} steps,
 * faster but turns less), F or right click detonates (once armed after {@link #ARM_STEPS} steps), sneak aborts (harmless
 * self-destruct). The warhead is a {@link SpaceBlast} sized by the power level.
 * <p>
 * Same netcode as weapon.TvMissileEntity (V3/V4 fixes kept): the pilot's client sends one {@link CruiseControlMessage}
 * per client tick (sequence number + keys); the server checks the sender is this missile's pilot, rate-limits with a
 * token bucket, runs one flight step per accepted input with its own collision checks, and syncs the steering state and
 * the last applied sequence number; the pilot's client replays the inputs the server has not applied yet with the same
 * {@link Steer} code (smooth camera). DETONATE / ABORT are sticky (repeated by the client) and honoured before the rate
 * limit. Fail closed: no input for 2 s, pilot offline / dead / elsewhere, out of signal range, unloaded chunk ahead,
 * fuel out ({@link #LIFETIME_STEPS}) or a hit before arming = harmless self-destruct, never an explosion.
 * One piloted missile per player. Not saved with the world (a piloted flight cannot resume after a reload).
 */
public class CruiseMissileEntity extends SpaceEntity {
    private static final EntityDataAccessor<Integer> PILOT = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> ORIENT = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> RATES = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> FUEL = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> ACK = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RANGE = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(CruiseMissileEntity.class, EntityDataSerializers.BYTE);

    // Input flags (one byte per message).
    public static final int PITCH_DOWN = 1, PITCH_UP = 2, YAW_LEFT = 4, YAW_RIGHT = 8, BOOST = 16, DETONATE = 32, ABORT = 64;
    private static final int STEER_MASK = PITCH_DOWN | PITCH_UP | YAW_LEFT | YAW_RIGHT | BOOST;
    public static final int ALL_FLAGS = STEER_MASK | DETONATE | ABORT;
    /** {@link #STATE} bits: the last server step was boosting. */
    private static final byte STATE_BOOSTING = 1;

    public static final int LIFETIME_STEPS = 900;              // 45 s of flight
    public static final int BOOSTER_STEPS = 30;                // 1.5 s of booster after launch
    public static final int ARM_STEPS = 12;                    // ~20 blocks: no detonation and no hit before that
    public static final float BOOST_FUEL = 120.0f;             // steps of boost (6 s)
    public static final float CRUISE_SPEED = 2.4f, BOOSTER_SPEED = 3.2f, BOOST_SPEED = 4.4f, LAUNCH_SPEED = 1.0f;
    public static final float MAX_RATE = 3.0f, BOOST_RATE = 1.6f, BOOSTER_RATE = 1.5f; // degrees per step
    private static final float RATE_ACCEL = 0.6f, MAX_PITCH = 80.0f;
    /** The nose starts at least this far up (pitch < 0 = up): the booster climbs clear of the pilot and the ground. */
    public static final float LAUNCH_PITCH = -20.0f;
    /** Horizontal signal range from the pilot, at most; see {@link #serverSignalRange}. */
    public static final double SIGNAL_RANGE = 256.0;
    /** Half the model length: flame and smoke come out here. */
    public static final double TAIL = 1.8;
    private static final int STALL_TICKS = 4;    // no input that long: the server flies it on its own
    private static final int LOST_AFTER = 40;    // no input for 2 s: the pilot is gone
    private static final int MAX_QUEUE = 4, MAX_STEPS_PER_TICK = 2;
    private static final double MAX_TOKENS = 6.0;
    private static final int VISUAL_EVERY = 5;

    /** One piloted cruise missile per player (server). */
    private static final Map<UUID, CruiseMissileEntity> ACTIVE = new HashMap<>();

    /** Steering state. The same code runs on the server (authoritative) and on the pilot's client (prediction). */
    public static final class Steer {
        public float yaw, pitch, speed, yawRate, pitchRate, fuel;
        public int steps;

        public Steer copy() {
            Steer s = new Steer();
            s.yaw = yaw;
            s.pitch = pitch;
            s.speed = speed;
            s.yawRate = yawRate;
            s.pitchRate = pitchRate;
            s.fuel = fuel;
            s.steps = steps;
            return s;
        }

        public boolean booster() {
            return steps < BOOSTER_STEPS;
        }

        /** Whether these keys boost on the next step (fuel left, booster gone). */
        public boolean boosts(int flags) {
            return !booster() && (flags & BOOST) != 0 && fuel > 0.0f;
        }

        /** One flight step with these keys: smooth turn rates, pitch kept off the vertical, booster then cruise / boost. */
        public void apply(int flags) {
            boolean booster = booster();
            boolean boosting = boosts(flags);
            float rate = booster ? BOOSTER_RATE : boosting ? BOOST_RATE : MAX_RATE;
            float wantPitch = ((flags & PITCH_DOWN) != 0 ? rate : 0.0f) - ((flags & PITCH_UP) != 0 ? rate : 0.0f);
            float wantYaw = ((flags & YAW_RIGHT) != 0 ? rate : 0.0f) - ((flags & YAW_LEFT) != 0 ? rate : 0.0f);
            pitchRate = approach(pitchRate, wantPitch, RATE_ACCEL);
            yawRate = approach(yawRate, wantYaw, RATE_ACCEL);
            yaw += yawRate;
            pitch = Mth.clamp(pitch + pitchRate, -MAX_PITCH, MAX_PITCH);
            float want = booster ? BOOSTER_SPEED : boosting ? BOOST_SPEED : CRUISE_SPEED;
            speed = approach(speed, want, booster ? 0.12f : boosting ? 0.1f : 0.06f);
            if (boosting) fuel = Math.max(0.0f, fuel - 1.0f);
            steps++;
        }

        /** Velocity in blocks/step (view convention: yaw 0 = south, pitch > 0 = nose down). */
        public Vec3 velocity() {
            return Vec3.directionFromRotation(pitch, yaw).scale(speed);
        }

        private static float approach(float value, float target, float step) {
            return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
        }
    }

    // ---- server ----
    private final Steer steer = new Steer();
    private final ArrayDeque<int[]> inputs = new ArrayDeque<>(); // {seq, flags}
    private int lastSeq, ack, lastInputTick;
    private double tokens = MAX_TOKENS;
    private long tokenTick;
    /** Sticky one-shot commands from the pilot: honoured in tick(), never dropped by the rate limit. */
    private boolean detonateRequested, abortRequested;
    private boolean boostedLast;

    // ---- client ----
    /** Client: this copy is the local player's camera, moved by its prediction (guided.client.CruiseMissileControl). */
    public boolean clientPiloted;
    /** Client: last synced step count seen (booster separation puff). */
    private int clientStepsSeen = -1;

    public CruiseMissileEntity(EntityType<? extends CruiseMissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PILOT, -1);
        entityData.define(ORIENT, new Vector3f());
        entityData.define(RATES, new Vector3f());
        entityData.define(FUEL, BOOST_FUEL);
        entityData.define(ACK, 0);
        entityData.define(RANGE, (float) SIGNAL_RANGE);
        entityData.define(STATE, (byte) 0);
    }

    @Override
    protected float cullRadius() {
        return 6.0f;
    }

    @Override
    protected int maxAge() {
        return LIFETIME_STEPS + 200; // ticks, whatever the input rate
    }

    /** Piloted flights do not survive a save / reload (the camera, inputs and pilot are gone). */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    // ---- launch ----

    /** The cruise missile this player flies now (server), or null. */
    @Nullable
    public static CruiseMissileEntity pilotedBy(ServerPlayer player) {
        CruiseMissileEntity m = ACTIVE.get(player.getUUID());
        if (m != null && m.isRemoved()) {
            ACTIVE.remove(player.getUUID());
            return null;
        }
        return m;
    }

    /**
     * Server: launches a missile from the pilot's eyes along his view, nose at least {@link #LAUNCH_PITCH} up; he becomes
     * its pilot. Null when it cannot start (the first metres ahead are blocked: aim at the open sky).
     */
    @Nullable
    public static CruiseMissileEntity launch(ServerLevel level, ServerPlayer pilot, int power) {
        CruiseMissileEntity m = SkyEntities.CRUISE_MISSILE.get().create(level);
        if (m == null) return null;
        float yaw = pilot.getYRot();
        float pitch = Math.min(Mth.clamp(pilot.getXRot(), -MAX_PITCH, MAX_PITCH), LAUNCH_PITCH);
        Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
        Vec3 nose = pilot.getEyePosition().add(dir.scale(1.6));
        Vec3 at = nose.subtract(0.0, m.getBbHeight() * 0.5, 0.0);
        m.setup(at, pilot, power, nose.add(dir.scale(16.0)), true);
        // Clear launch tube: the booster must not hit a wall or a ceiling right away.
        GuidedPhysics.Hit blocked = GuidedPhysics.sweep(level, m, pilot.getEyePosition(), nose.add(dir.scale(4.0)),
                e -> e != pilot && GuidedPhysics.hittable(e));
        if (blocked != null) return null;
        m.steer.yaw = yaw;
        m.steer.pitch = pitch;
        m.steer.speed = LAUNCH_SPEED;
        m.steer.fuel = BOOST_FUEL;
        m.setDeltaMovement(m.steer.velocity());
        m.setYRot(yaw);
        m.setXRot(pitch);
        m.entityData.set(PILOT, pilot.getId());
        m.entityData.set(RANGE, (float) serverSignalRange(pilot));
        m.tokenTick = level.getGameTime();
        m.sync();
        if (!level.addFreshEntity(m)) return null;
        ACTIVE.put(pilot.getUUID(), m);
        return m;
    }

    /**
     * {@link #SIGNAL_RANGE}, cut to what the pilot's client tracks (view distance) and where entities tick (simulation
     * distance), with a chunk of margin (the camera needs the entity, the entity needs to tick).
     */
    private static double serverSignalRange(ServerPlayer player) {
        var list = player.server.getPlayerList();
        return signalRange(list.getViewDistance(), list.getSimulationDistance());
    }

    /**
     * Signal range for these server view and simulation distances (chunks). The pilot's client only has the entity and
     * the terrain within the view distance, so no missile can be flown farther: 136 blocks at 10/10 (default dedicated
     * server), 168 at 12/12 (default singleplayer), {@link #SIGNAL_RANGE} from 18 chunks. Shown by the remote tooltip.
     */
    public static double signalRange(int viewChunks, int simulationChunks) {
        int chunks = Math.min(viewChunks, simulationChunks);
        return Mth.clamp((chunks - 1) * 16.0 - 8.0, 24.0, SIGNAL_RANGE);
    }

    /** Horizontal signal range from the pilot (synced). */
    public double signalRange() {
        return entityData.get(RANGE);
    }

    // ---- server tick ----

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;
        if (level().isClientSide) {
            clientTick();
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (!level.hasChunkAt(blockPosition()) || getY() < level.getMinBuildHeight() - 32) {
            end(level, CruiseViewMessage.SIGNAL_LOST);
            return;
        }
        if (abortRequested) {
            end(level, CruiseViewMessage.ABORTED);
            return;
        }
        if (steer.steps >= LIFETIME_STEPS) {
            end(level, CruiseViewMessage.OUT_OF_FUEL);
            return;
        }
        ServerPlayer pilot = pilot(level);
        if (pilot == null || lostSignal(pilot)) {
            end(level, CruiseViewMessage.SIGNAL_LOST);
            return;
        }
        if (armedDetonation(level)) return; // even on a tick without any step (rate limit, lag)

        int ran = 0;
        while (!inputs.isEmpty() && ran < MAX_STEPS_PER_TICK) {
            int[] input = inputs.poll();
            ack = input[0];
            if (!step(level, input[1])) return;
            ran++;
        }
        // Flies on its own when the pilot lags. Right after launch it waits for his first input: his camera then starts
        // from the launch point without a jump.
        if (ran == 0 && tickCount - lastInputTick > STALL_TICKS && !step(level, 0)) return;
        sync();
        if (tickCount % VISUAL_EVERY == 0) farVisual(level, 0);
    }

    @Nullable
    private ServerPlayer pilot(ServerLevel level) {
        ServerPlayer p = getOwner(level);
        return p != null && p.isAlive() && p.level() == level && !p.isPassenger() ? p : null;
    }

    /** Silent for 2 s, or out of signal range (horizontal). */
    private boolean lostSignal(ServerPlayer pilot) {
        if (tickCount - lastInputTick > LOST_AFTER) return true;
        double dx = pilot.getX() - getX(), dz = pilot.getZ() - getZ();
        double range = signalRange();
        return dx * dx + dz * dz > range * range;
    }

    private Vec3 center() {
        return position().add(0.0, getBbHeight() * 0.5, 0.0);
    }

    /** Server: one flight step with these keys; false when the missile is gone. */
    private boolean step(ServerLevel level, int flags) {
        if ((flags & ABORT) != 0) {
            end(level, CruiseViewMessage.ABORTED);
            return false;
        }
        if ((flags & DETONATE) != 0) detonateRequested = true;
        if (armedDetonation(level)) return false;
        boolean boosting = steer.boosts(flags);
        steer.apply(flags & STEER_MASK);
        Vec3 v = steer.velocity();
        Vec3 from = center();
        GuidedPhysics.Hit hit = GuidedPhysics.sweep(level, this, from, from.add(v), this::canHit);
        if (hit != null) {
            if (hit.unloaded()) end(level, CruiseViewMessage.SIGNAL_LOST);
            else if (!armed()) end(level, CruiseViewMessage.DUD); // not armed yet: no warhead
            else detonate(level, hit.at());
            return false;
        }
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        setDeltaMovement(v);
        setYRot(steer.yaw);
        setXRot(steer.pitch);
        if (boosting && !boostedLast) {
            level.playSound(null, getX(), getY(), getZ(), SkySounds.CRUISE_BOOST.get(), SoundSource.PLAYERS, 3.0f, 1.1f);
        }
        boostedLast = boosting;
        return true;
    }

    /** The pilot is never hit by his own missile before it is armed; space entities and spectators are never hit. */
    private boolean canHit(Entity e) {
        if (!GuidedPhysics.hittable(e)) return false;
        return armed() || !isOwnedBy(e);
    }

    /** Server: far enough from the launch point for the warhead to go off. */
    private boolean armed() {
        return steer.steps >= ARM_STEPS;
    }

    /** Server: detonates now if the pilot asked for it and the missile is armed (a request made earlier waits for that). */
    private boolean armedDetonation(ServerLevel level) {
        if (!detonateRequested || !armed()) return false;
        detonate(level, center());
        return true;
    }

    /** The warhead (power level and EXPLOSION_SCALE). */
    public static SpaceBlast.Spec warhead() {
        return SpaceBlast.spec(CruiseMissileRemoteItem.RADIUS_AT_MAX_POWER).damage(50.0f).reach(1.4f).knockback(1.4f)
                .fire(0.05f).debris(24).style(SpaceBlast.STYLE_FIRE)
                .sound(SkySounds.BIG_EXPLOSION.get(), 8.0f, 0.85f, 2.0f);
    }

    /** Server: the warhead goes off here (owner = the pilot; nothing is hurt or broken without him online). */
    private void detonate(ServerLevel level, Vec3 at) {
        SpaceBlast blast = SpaceBlast.start(level, at, getOwner(level), this, getPower(), warhead());
        ServerPlayer pilot = getOwner(level);
        if (pilot != null) {
            // The impact view only for a pilot outside the blast zone (V4 contract section 3).
            boolean view = cinematic && !SpaceRemoteItem.withinDanger(pilot.position(), at, blast.radius());
            NetworkHandler.sendToPlayer(new CruiseViewMessage(getId(), CruiseViewMessage.IMPACT, at, blast.radius(),
                    view, getDeltaMovement()), pilot);
        }
        farVisual(level, SpaceVisualMessage.FLAG_END);
        discard();
    }

    /** Server: harmless self-destruct in the air (abort, lost signal, fuel out, dud): smoke and a pop, no damage. */
    private void end(ServerLevel level, int reason) {
        Vec3 c = center();
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 2, 0.4, 0.4, 0.4, 0.0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 16, 0.6, 0.6, 0.6, 0.03);
        FarEffects.particles(level, ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0, 32.0, 256.0);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 3.0f, 0.6f);
        ServerPlayer pilot = getOwner(level);
        if (pilot != null) {
            NetworkHandler.sendToPlayer(new CruiseViewMessage(getId(), reason, c, 0.0f, false, getDeltaMovement()), pilot);
        }
        farVisual(level, SpaceVisualMessage.FLAG_END);
        discard();
    }

    /** Far visual for players beyond entity tracking: position, velocity, booster / boost state. */
    private void farVisual(ServerLevel level, int flags) {
        int data = (steer.booster() ? 1 : 0) | (boostedLast ? 2 : 0);
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.CRUISE_MISSILE, getId(),
                center(), CruiseMissileRemoteItem.radiusFor(getPower()), getPower(), age, flags, getDeltaMovement(), data, null, 0);
    }

    private void sync() {
        entityData.set(ORIENT, new Vector3f(steer.yaw, steer.pitch, steer.speed));
        entityData.set(RATES, new Vector3f(steer.yawRate, steer.pitchRate, steer.steps));
        entityData.set(FUEL, steer.fuel);
        entityData.set(ACK, ack);
        entityData.set(STATE, boostedLast ? STATE_BOOSTING : 0);
    }

    /**
     * Server: one input message from a client. Only this missile's pilot; sequence numbers must increase; a token
     * bucket allows one step per tick on average (bursts of {@link #MAX_TOKENS} after a lag spike), so a client cannot fly
     * the missile faster than the server would. ABORT and DETONATE are recorded before the rate limit and the queue (the
     * client also repeats them until the missile is gone), so a dropped message cannot lose them. No upper bound on the
     * sequence jump (V4 fix: a fixed window cut the pilot off for good after a server stall).
     */
    public void acceptControl(ServerPlayer sender, int seq, int flags) {
        if (isRemoved() || ownerId == null || !ownerId.equals(sender.getUUID())) return;
        if (!sender.isAlive() || sender.level() != level()) return;
        if (seq <= lastSeq) return; // replayed or out of order
        flags &= ALL_FLAGS;
        if ((flags & ABORT) != 0) {
            abortRequested = true; // acted on in tick()
            return;
        }
        if ((flags & DETONATE) != 0) detonateRequested = true; // acted on in tick(), once armed
        long now = level().getGameTime();
        tokens = Math.min(MAX_TOKENS, tokens + Math.max(0L, now - tokenTick));
        tokenTick = now;
        if (tokens < 1.0) return;
        tokens -= 1.0;
        lastSeq = seq;
        lastInputTick = tickCount;
        if (inputs.size() >= MAX_QUEUE) inputs.poll(); // keep the newest: bounded latency
        inputs.add(new int[]{seq, flags});
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (!level().isClientSide && ownerId != null) ACTIVE.remove(ownerId, this);
    }

    // ---- client ----

    // Rotation comes from the synced steering, not from the packet. The pilot's own copy ignores the position too: it is
    // predicted (re-based on getPositionCodec(), which the packet still updates).
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        if (!clientPiloted) setPos(x, y, z);
    }

    @Override
    public void lerpMotion(double x, double y, double z) {
        setDeltaMovement(x, y, z);
    }

    /** Client: observers fly it one tick ahead with the synced steering (the next move packet corrects it). */
    private void clientTick() {
        if (clientPiloted) return; // moved after the entity tick by the pilot's prediction
        Vec3 from = position();
        Steer s = syncedSteer();
        Vec3 v = s.velocity();
        setDeltaMovement(v);
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        setYRot(s.yaw);
        setXRot(s.pitch);
        clientEffects(from, s, syncedBoosting());
    }

    /** Client: the pilot's prediction places this copy (camera) and plays its trail. */
    public void applyPrediction(Vec3 pos, Steer s, boolean boosting) {
        Vec3 from = position();
        setDeltaMovement(s.velocity());
        setPos(pos.x, pos.y, pos.z);
        setYRot(s.yaw);
        setXRot(s.pitch);
        clientEffects(from, s, boosting);
    }

    /** Client: flame and smoke from the tail filling the gap since the last tick; booster separation puff. */
    private void clientEffects(Vec3 from, Steer s, boolean boosting) {
        Vec3 d = Vec3.directionFromRotation(s.pitch, s.yaw);
        double h = getBbHeight() * 0.5;
        Vec3 tail = position().add(0.0, h, 0.0).subtract(d.scale(TAIL));
        Vec3 prevTail = from.add(0.0, h, 0.0).subtract(d.scale(TAIL));
        if (prevTail.distanceToSqr(tail) > 16.0 * 16.0) prevTail = tail; // teleport, not a trail
        Level level = level();
        boolean booster = s.booster();
        level.addParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z, -d.x * 0.1, -d.y * 0.1, -d.z * 0.1);
        if (booster || boosting) {
            level.addParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z,
                    -d.x * 0.25 + (random.nextDouble() - 0.5) * 0.05, -d.y * 0.25, -d.z * 0.25 + (random.nextDouble() - 0.5) * 0.05);
            level.addParticle(ParticleTypes.SMALL_FLAME, true, tail.x, tail.y, tail.z, -d.x * 0.15, -d.y * 0.15, -d.z * 0.15);
        }
        int puffs = booster ? 5 : boosting ? 4 : 3;
        for (int i = 0; i < puffs; i++) {
            Vec3 p = prevTail.lerp(tail, i / (double) puffs);
            level.addParticle(booster ? ParticleTypes.LARGE_SMOKE : ParticleTypes.CLOUD, true, p.x, p.y, p.z,
                    (random.nextDouble() - 0.5) * 0.03, 0.01, (random.nextDouble() - 0.5) * 0.03);
        }
        if (booster && (tickCount & 1) == 0) {
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, tail.x, tail.y, tail.z, 0.0, 0.02, 0.0);
        }
        // Booster burnt out: a puff where it drops off.
        if (clientStepsSeen >= 0 && clientStepsSeen < BOOSTER_STEPS && s.steps >= BOOSTER_STEPS) {
            for (int i = 0; i < 12; i++) {
                level.addParticle(ParticleTypes.POOF, true, tail.x, tail.y, tail.z,
                        (random.nextDouble() - 0.5) * 0.3, (random.nextDouble() - 0.5) * 0.3, (random.nextDouble() - 0.5) * 0.3);
            }
            level.addParticle(ParticleTypes.EXPLOSION, true, tail.x, tail.y, tail.z, 0.0, 0.0, 0.0);
        }
        clientStepsSeen = s.steps;
    }

    /** Render direction (nose), interpolated. */
    public Vec3 renderDirection(float partialTick) {
        return calculateViewVector(getViewXRot(partialTick), getViewYRot(partialTick));
    }

    /** Entity id of the pilot (client view), -1 if none. */
    public int pilotEntityId() {
        return entityData.get(PILOT);
    }

    /** Sequence number of the last input the server applied. */
    public int ackedSeq() {
        return entityData.get(ACK);
    }

    public boolean syncedBoosting() {
        return (entityData.get(STATE) & STATE_BOOSTING) != 0;
    }

    /** The server's steering state after its last step. */
    public Steer syncedSteer() {
        Vector3f o = entityData.get(ORIENT), r = entityData.get(RATES);
        Steer s = new Steer();
        s.yaw = o.x();
        s.pitch = o.y();
        s.speed = o.z();
        s.yawRate = r.x();
        s.pitchRate = r.y();
        s.steps = (int) r.z();
        s.fuel = entityData.get(FUEL);
        return s;
    }
}
