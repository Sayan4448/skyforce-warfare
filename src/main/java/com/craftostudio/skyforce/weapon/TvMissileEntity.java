package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.UUID;

/**
 * Missile flown by its pilot through the missile remote: the pilot's camera rides it and the keyboard steers it
 * (pitch, yaw, boost), F / right click detonates it, sneak lets it go (it then flies straight on).
 * <p>
 * Server authoritative. The pilot's client sends one {@link TvMissileControlMessage} per client tick (sequence
 * number + keys). The server checks the sender is this missile's pilot, rate-limits the messages, and runs one flight
 * step per accepted message, with its own collision and hit checks; it syncs the resulting steering state and the
 * last applied sequence number. The pilot's client re-bases on that state every tick and replays the inputs the server
 * has not applied yet with the very same {@link Steer} code, so its camera moves smoothly whatever the network timing.
 * Without input (lag, crash) the server flies the missile on its own after a few ticks and lets it go after 2 s.
 * Signal range {@link #SIGNAL_RANGE} blocks at most (less when the server's view or simulation distance is shorter: the
 * pilot's client must still see it, and it must still tick), {@link #LIFETIME_STEPS} steps (15 s) of flight, then a
 * harmless airburst.
 */
public class TvMissileEntity extends MissileEntity {
    private static final EntityDataAccessor<Integer> PILOT = SynchedEntityData.defineId(TvMissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> ORIENT = SynchedEntityData.defineId(TvMissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> RATES = SynchedEntityData.defineId(TvMissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> ACK = SynchedEntityData.defineId(TvMissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(TvMissileEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> RANGE = SynchedEntityData.defineId(TvMissileEntity.class, EntityDataSerializers.FLOAT);

    // Input flags (one byte per message).
    public static final int PITCH_DOWN = 1, PITCH_UP = 2, YAW_LEFT = 4, YAW_RIGHT = 8, BOOST = 16, DETONATE = 32, RELEASE = 64;
    private static final int STEER_MASK = PITCH_DOWN | PITCH_UP | YAW_LEFT | YAW_RIGHT | BOOST;
    private static final int ALL_FLAGS = STEER_MASK | DETONATE | RELEASE;
    private static final byte RELEASED = 1;

    public static final int LIFETIME_STEPS = 300;            // 15 s of flight
    private static final int MAX_AGE = LIFETIME_STEPS + 100; // ticks, whatever the input rate
    public static final float SPEED = 2.2f, BOOST_SPEED = 3.6f, LAUNCH_SPEED = 1.2f;
    private static final float ACCEL = 0.12f;
    public static final float MAX_RATE = 3.5f;              // degrees per step
    private static final float RATE_ACCEL = 0.9f, MAX_PITCH = 85.0f;
    public static final double SIGNAL_RANGE = 192.0;        // horizontal, from the pilot; see signalRange()
    /** Steps before the pilot may detonate it, or it may hit the pilot (no accidental self-kill at launch). */
    public static final int ARM_STEPS = 10;
    private static final int STALL_TICKS = 4;    // no input that long: the server flies it on its own
    private static final int RELEASE_AFTER = 40; // no input for 2 s: the pilot is gone
    private static final int MAX_QUEUE = 4, MAX_STEPS_PER_TICK = 2;
    private static final double MAX_TOKENS = 6.0;
    private static final float POWER_FACTOR = 1.25f;
    private static final float DAMAGE = 10.0f;   // direct hit, on top of the blast

    /** Steering state. The same code runs on the server (authoritative) and on the pilot's client (prediction). */
    public static final class Steer {
        public float yaw, pitch, speed, yawRate, pitchRate;

        public Steer copy() {
            Steer s = new Steer();
            s.yaw = yaw;
            s.pitch = pitch;
            s.speed = speed;
            s.yawRate = yawRate;
            s.pitchRate = pitchRate;
            return s;
        }

        /** One flight step with these keys: smooth turn rates, pitch kept off the vertical, boost. */
        public void apply(int flags) {
            float wantPitch = ((flags & PITCH_DOWN) != 0 ? MAX_RATE : 0.0f) - ((flags & PITCH_UP) != 0 ? MAX_RATE : 0.0f);
            float wantYaw = ((flags & YAW_RIGHT) != 0 ? MAX_RATE : 0.0f) - ((flags & YAW_LEFT) != 0 ? MAX_RATE : 0.0f);
            pitchRate = approach(pitchRate, wantPitch, RATE_ACCEL);
            yawRate = approach(yawRate, wantYaw, RATE_ACCEL);
            yaw += yawRate;
            pitch = Mth.clamp(pitch + pitchRate, -MAX_PITCH, MAX_PITCH);
            speed = approach(speed, (flags & BOOST) != 0 ? BOOST_SPEED : SPEED, ACCEL);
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
    @Nullable private UUID pilotId;
    private int lastSeq, ack, steps, lastInputTick;
    private double tokens = MAX_TOKENS;
    private long tokenTick;
    /** The pilot asked to detonate: done at the first step once armed (never dropped by the rate limit). */
    private boolean detonateRequested;

    /** Client: this copy is the local player's camera, moved by its prediction (weapon.client.TvMissileControl). */
    public boolean clientPiloted;

    public TvMissileEntity(EntityType<? extends TvMissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PILOT, -1);
        entityData.define(ORIENT, new Vector3f());
        entityData.define(RATES, new Vector3f());
        entityData.define(ACK, 0);
        entityData.define(STATE, (byte) 0);
        entityData.define(RANGE, (float) SIGNAL_RANGE);
    }

    /** Server: launches a missile from the player's eyes along his view; he becomes its pilot. */
    @Nullable
    public static TvMissileEntity launch(ServerPlayer player) {
        TvMissileEntity missile = SkyEntities.TV_MISSILE.get().create(player.level());
        if (missile == null) return null;
        Vec3 look = player.getViewVector(1.0f);
        Vec3 at = player.getEyePosition().add(look.scale(1.2)).subtract(0.0, missile.getBbHeight() * 0.5, 0.0);
        missile.setPos(at);
        missile.steer.yaw = player.getYRot();
        missile.steer.pitch = Mth.clamp(player.getXRot(), -MAX_PITCH, MAX_PITCH);
        missile.steer.speed = LAUNCH_SPEED;
        missile.setDeltaMovement(missile.steer.velocity());
        missile.setYRot(missile.steer.yaw);
        missile.setXRot(missile.steer.pitch);
        missile.setDamage(DAMAGE);
        missile.pilotId = player.getUUID();
        missile.entityData.set(PILOT, player.getId());
        missile.tokenTick = player.level().getGameTime();
        missile.entityData.set(RANGE, (float) serverSignalRange(player));
        WeaponRules.bindPlayer(missile, player);
        missile.sync();
        player.level().addFreshEntity(missile);
        return missile;
    }

    @Override
    protected float explosionPower() {
        return SkyConfig.MISSILE_POWER.get().floatValue() * POWER_FACTOR;
    }

    @Override
    protected int lifetime() {
        return MAX_AGE;
    }

    /** The pilot is never hit by his own missile right after launch. */
    @Override
    protected boolean canHitEntity(Entity target) {
        if (steps < ARM_STEPS && pilotId != null && pilotId.equals(target.getUUID())) return false;
        return super.canHitEntity(target);
    }

    // Rotation comes from the synced steering, not from the (quantised, projectile-convention) packet. The pilot's own
    // copy ignores the position too: it is predicted (re-based on getPositionCodec(), which the packet still updates).
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        if (!clientPiloted) setPos(x, y, z);
    }

    @Override
    public void tick() {
        if (level().isClientSide) {
            clientTick();
            return;
        }
        Entity owner = getOwner();
        if (owner != null && owner.isRemoved() || !level().hasChunkAt(blockPosition()) || getY() < level().getMinBuildHeight() - 64) {
            discard();
            return;
        }
        if (steps >= LIFETIME_STEPS || tickCount > MAX_AGE) {
            airburst();
            return;
        }
        if (!released() && lostPilot()) release();
        if (armedDetonation()) return; // even on a tick without any step (rate limit, lag)

        int ran = 0;
        while (!inputs.isEmpty() && ran < MAX_STEPS_PER_TICK) {
            int[] input = inputs.poll();
            ack = input[0];
            if (!step(input[1])) return;
            ran++;
        }
        // Flies on its own when the pilot lags (or his client never takes over after launch), and once released. Right
        // after launch it waits for his first input: his camera then starts from the launch point without a jump.
        boolean alone = released() || tickCount - lastInputTick > STALL_TICKS;
        if (ran == 0 && alone && !step(0)) return;
        sync();
    }

    /** No pilot any more: offline, dead, elsewhere, silent for 2 s, or out of signal range. */
    private boolean lostPilot() {
        ServerPlayer pilot = pilot();
        if (pilot == null || tickCount - lastInputTick > RELEASE_AFTER) return true;
        double dx = pilot.getX() - getX(), dz = pilot.getZ() - getZ();
        double range = signalRange();
        return dx * dx + dz * dz > range * range;
    }

    /**
     * Server: {@link #SIGNAL_RANGE}, cut to what the pilot's client tracks (view distance) and where entities tick
     * (simulation distance), with a chunk of margin.
     */
    private static double serverSignalRange(ServerPlayer player) {
        var list = player.server.getPlayerList();
        int chunks = Math.min(list.getViewDistance(), list.getSimulationDistance());
        return Mth.clamp((chunks - 1) * 16.0 - 8.0, 24.0, SIGNAL_RANGE);
    }

    /** Horizontal signal range from the pilot (synced). */
    public double signalRange() {
        return entityData.get(RANGE);
    }

    @Nullable
    private ServerPlayer pilot() {
        if (pilotId == null || !(level() instanceof ServerLevel server)) return null;
        ServerPlayer p = server.getServer().getPlayerList().getPlayer(pilotId);
        return p != null && p.isAlive() && p.level() == level() ? p : null;
    }

    /** Server: one flight step with these keys; false when the missile is gone (hit or detonated). */
    private boolean step(int flags) {
        if ((flags & RELEASE) != 0) release();
        if (released()) flags = 0;
        if ((flags & DETONATE) != 0) detonateRequested = true;
        if (armedDetonation()) return false;
        steer.apply(flags & STEER_MASK);
        Vec3 v = steer.velocity();
        setDeltaMovement(v);
        steps++;
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !ForgeEventFactory.onProjectileImpact(this, hit)) {
            onHit(hit);
            if (isRemoved()) return false;
        }
        setPos(getX() + v.x, getY() + v.y, getZ() + v.z);
        setYRot(steer.yaw);
        setXRot(steer.pitch);
        return true;
    }

    /** Server: detonates now if the pilot asked for it and the missile is armed (a request made earlier waits for that). */
    private boolean armedDetonation() {
        if (!detonateRequested || released() || steps < ARM_STEPS) return false;
        detonate(position().add(0.0, getBbHeight() * 0.5, 0.0));
        return true;
    }

    private void release() {
        if (released()) return;
        entityData.set(STATE, (byte) (entityData.get(STATE) | RELEASED));
        inputs.clear();
    }

    private void sync() {
        entityData.set(ORIENT, new Vector3f(steer.yaw, steer.pitch, steer.speed));
        entityData.set(RATES, new Vector3f(steer.yawRate, steer.pitchRate, steps));
        entityData.set(ACK, ack);
    }

    /**
     * Server: one input message from a client. Only this missile's pilot, while he flies it; sequence numbers must
     * increase; a token bucket allows one step per tick on average (bursts of {@link #MAX_TOKENS} after a lag spike),
     * so a client cannot fly the missile faster than the server would.
     * <p>
     * RELEASE and DETONATE need no flight step: they are honoured before the rate limit and the input queue, so a
     * dropped message cannot lose them (the client also repeats them until the missile is gone). There is no upper
     * bound on the sequence jump: after a long server stall, the backlog beyond the token burst is dropped and the next
     * messages are still accepted (V3 report: a fixed +64 window cut the pilot off for good).
     */
    public void acceptControl(ServerPlayer sender, int seq, int flags) {
        if (isRemoved() || released() || pilotId == null || !pilotId.equals(sender.getUUID())) return;
        if (!sender.isAlive() || sender.level() != level()) return;
        if (seq <= lastSeq) return; // replayed or out of order
        if ((flags & RELEASE) != 0) {
            release();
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
        inputs.add(new int[]{seq, flags & ALL_FLAGS});
    }

    // ---- client ----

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
        clientEffects(from);
    }

    /** Client: the pilot's prediction places this copy (camera) and plays its trail. */
    public void applyPrediction(Vec3 pos, Steer s) {
        Vec3 from = position();
        setDeltaMovement(s.velocity());
        setPos(pos.x, pos.y, pos.z);
        setYRot(s.yaw);
        setXRot(s.pitch);
        clientEffects(from);
    }

    private void clientEffects(Vec3 from) {
        Vec3 step = position().subtract(from);
        if (step.lengthSqr() > 1.0e-6 && step.lengthSqr() < 16.0 * 16.0) flight.update(step);
        else flight.update(getDeltaMovement());
        trail(from, position());
    }

    /** Entity id of the pilot (client view), -1 if none. */
    public int pilotEntityId() {
        return entityData.get(PILOT);
    }

    public boolean released() {
        return (entityData.get(STATE) & RELEASED) != 0;
    }

    /** Sequence number of the last input the server applied. */
    public int ackedSeq() {
        return entityData.get(ACK);
    }

    /** Flight steps done by the server so far. */
    public int syncedSteps() {
        return (int) entityData.get(RATES).z();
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
        return s;
    }
}
