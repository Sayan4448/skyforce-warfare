package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.util.FarEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * ICBM of the MIRV remote. Server timeline:
 * <ol>
 * <li>{@link #IGNITION} ({@link #IGNITION_TICKS} ticks) on its pad beside the user: smoke billowing, flame;</li>
 * <li>{@link #ASCENT}: straight up, accelerating, a long smoke column behind it, until {@link #exitY} (above the build
 * height): it leaves the sky;</li>
 * <li>{@link #SPACE} ({@link #SPACE_TICKS} ticks, hidden): moved above the target (both points tick: the target was
 * checked by the remote, and the straight line is never walked);</li>
 * <li>{@link #REENTRY}: the bus falls back nose down, glowing, to {@link #SPLIT_HEIGHT} above the target;</li>
 * <li>{@link #SPLIT}: it slows down and releases its {@code 4 + 2 x power} warheads one every {@link #RELEASE_EVERY}
 * ticks, each aimed at its own point of the ring (in order around the ring: the explosions chain), then burns up.</li>
 * </ol>
 * The missile itself never hurts nor breaks anything; each warhead ({@link WarheadEntity}) is a SpaceBlast owned by the
 * user. Far visuals ({@link SpaceVisualMessage#MIRV}) every few ticks; saved with the world and resumed after a reload.
 * Frozen while the server runs (its area stopped ticking: the user left) it is removed harmlessly when it runs again.
 */
public class MirvMissileEntity extends SpaceEntity {
    private static final EntityDataAccessor<Byte> PHASE = SynchedEntityData.defineId(MirvMissileEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> RELEASED = SynchedEntityData.defineId(MirvMissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COUNT = SynchedEntityData.defineId(MirvMissileEntity.class, EntityDataSerializers.INT);

    public static final int IGNITION = 0, ASCENT = 1, SPACE = 2, REENTRY = 3, SPLIT = 4;
    public static final int IGNITION_TICKS = 30, SPACE_TICKS = 24, RELEASE_EVERY = 3, BURNOUT_AFTER = 24;
    public static final double ASCENT_ACCEL = 0.06, ASCENT_MAX = 4.5, REENTRY_SPEED = 4.0;
    /** Bus separation height above the target (Create ICBM / MissileCraft: 120-160). */
    public static final double SPLIT_HEIGHT = 130.0;
    /** Above the build height by this much, the missile has left the sky. */
    private static final double EXIT_ABOVE_TOP = 48.0;
    private static final int VISUAL_EVERY = 4;
    /** A ring point that does not tick is pulled in by 1/8 of the ring at a time (down to the target itself). */
    private static final int RING_PULL_STEPS = 8;

    // Visual data bits (SpaceVisualMessage#data) of the MIRV kind
    public static final int ROLE_MISSILE = 0, ROLE_WARHEAD = 1;

    // ---- server state (saved) ----
    private int phaseTicks;
    private Vec3 pad = Vec3.ZERO;
    private double vy;
    private double exitY = 400.0, splitY = 200.0;
    private float ringPhase;
    private float ring = 12.0f;
    /** Game time of the last server tick, to spot a freeze ({@link GuidedPhysics#resumedLate}). */
    private long lastTick = -1L;

    public MirvMissileEntity(EntityType<? extends MirvMissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(PHASE, (byte) IGNITION);
        entityData.define(RELEASED, 0);
        entityData.define(COUNT, 6);
    }

    @Override
    protected float cullRadius() {
        return 10.0f;
    }

    /** Server: a new ICBM on {@code pad}, aimed at {@code target}, owned by {@code user}; null if it could not spawn. */
    @Nullable
    public static MirvMissileEntity launch(ServerLevel level, ServerPlayer user, Vec3 pad, Vec3 target, int power, boolean cinematic) {
        MirvMissileEntity m = SkyEntities.MIRV_MISSILE.get().create(level);
        if (m == null) return null;
        m.setup(pad, user, power, target, cinematic);
        m.pad = pad;
        m.exitY = Math.max(pad.y + 160.0, level.getMaxBuildHeight() + EXIT_ABOVE_TOP);
        m.splitY = Mth.clamp(target.y + SPLIT_HEIGHT, target.y + 40.0, m.exitY - 60.0);
        m.ringPhase = level.random.nextFloat() * Mth.TWO_PI;
        m.ring = MirvRemoteItem.ringRadius(m.getPower());
        m.entityData.set(COUNT, MirvRemoteItem.warheads(m.getPower()));
        m.setYRot(0.0f);
        m.setXRot(-90.0f);
        if (!level.addFreshEntity(m)) return null;
        m.farVisual(level, 0, user.getUUID(), SpaceVisualMessage.FLAG_USER | (cinematic ? SpaceVisualMessage.FLAG_CINEMATIC : 0));
        return m;
    }

    public int phase() {
        return entityData.get(PHASE);
    }

    public int released() {
        return entityData.get(RELEASED);
    }

    public int count() {
        return entityData.get(COUNT);
    }

    private void setPhase(ServerLevel level, int phase) {
        entityData.set(PHASE, (byte) phase);
        phaseTicks = 0;
        farVisual(level, 0, null, 0);
    }

    // ---- tick ----

    @Override
    public void tick() {
        super.tick();
        if (isRemoved()) return;
        if (level().isClientSide) {
            clientTick();
            return;
        }
        ServerLevel level = (ServerLevel) level();
        long now = level.getGameTime();
        boolean late = GuidedPhysics.resumedLate(lastTick, now);
        lastTick = now;
        if (late) {
            // Frozen where entities stopped ticking (its user left) and running again much later: the strike is off,
            // it must not release warheads minutes or sessions after the launch.
            level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 12, 0.8, 0.8, 0.8, 0.03);
            farVisual(level, SpaceVisualMessage.FLAG_END, null, 0);
            discard();
            return;
        }
        switch (phase()) {
            case IGNITION -> {
                setDeltaMovement(Vec3.ZERO);
                if (phaseTicks % 2 == 0) {
                    level.sendParticles(ParticleTypes.LARGE_SMOKE, pad.x, pad.y + 0.5, pad.z, 6, 1.6, 0.2, 1.6, 0.06);
                }
                if (++phaseTicks >= IGNITION_TICKS) setPhase(level, ASCENT);
            }
            case ASCENT -> {
                vy = Math.min(ASCENT_MAX, vy + ASCENT_ACCEL);
                shift(0.0, vy, 0.0);
                phaseTicks++;
                if (getY() >= exitY) setPhase(level, SPACE);
            }
            case SPACE -> {
                setDeltaMovement(Vec3.ZERO);
                if (phaseTicks == SPACE_TICKS / 2) {
                    // Out of sight: across in one go, but only into an area that ticks (else it would freeze there,
                    // or be moved into an unloaded chunk): wait up here until the target area runs again.
                    if (!level.isPositionEntityTicking(BlockPos.containing(target.x, target.y, target.z))) return;
                    setPos(target.x, exitY, target.z);
                }
                if (++phaseTicks >= SPACE_TICKS) {
                    setPos(target.x, exitY, target.z);
                    setPhase(level, REENTRY);
                    level.playSound(null, target.x, target.y + 60.0, target.z, SkySounds.METEOR_ENTRY.get(), SoundSource.BLOCKS, 8.0f, 1.3f);
                    FarEffects.sound(level, FarEffects.fixedRange(SkySounds.METEOR_ENTRY.get().getLocation(), 512.0f),
                            SoundSource.BLOCKS, target.x, target.y + 60.0, target.z, 1.5f, 1.3f, 128.0, 512.0);
                }
            }
            case REENTRY -> {
                vy = -REENTRY_SPEED;
                double next = getY() + vy;
                if (next <= splitY) {
                    setPos(getX(), splitY, getZ());
                    setDeltaMovement(new Vec3(0.0, -1.0, 0.0));
                    vy = -1.0;
                    setPhase(level, SPLIT);
                    level.playSound(null, getX(), getY(), getZ(), SkySounds.MIRV_SPLIT.get(), SoundSource.BLOCKS, 10.0f, 1.0f);
                    FarEffects.sound(level, FarEffects.fixedRange(SkySounds.MIRV_SPLIT.get().getLocation(), 512.0f),
                            SoundSource.BLOCKS, getX(), getY(), getZ(), 2.0f, 1.0f, 160.0, 512.0);
                    level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 3, 1.0, 1.0, 1.0, 0.0);
                    FarEffects.particles(level, ParticleTypes.FLASH, getX(), getY(), getZ(), 1, 0.0, 0.0, 0.0, 0.0, 0.0, 512.0);
                } else {
                    shift(0.0, vy, 0.0);
                    phaseTicks++;
                }
            }
            case SPLIT -> split(level);
            default -> discard();
        }
        if (!isRemoved() && tickCount % VISUAL_EVERY == 0) farVisual(level, 0, null, 0);
    }

    private void shift(double dx, double dy, double dz) {
        setDeltaMovement(dx, dy, dz);
        setPos(getX() + dx, getY() + dy, getZ() + dz);
    }

    /** Slows down and releases the warheads one by one around the ring, then burns up. */
    private void split(ServerLevel level) {
        vy = vy + (-0.35 - vy) * 0.15;
        shift(0.0, vy, 0.0);
        int count = count(), released = released();
        if (released < count && phaseTicks % RELEASE_EVERY == 0) {
            release(level, released, count);
            entityData.set(RELEASED, released + 1);
        }
        phaseTicks++;
        if (released >= count && phaseTicks > count * RELEASE_EVERY + BURNOUT_AFTER) {
            level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 2, 0.8, 0.8, 0.8, 0.0);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 20, 1.0, 1.0, 1.0, 0.04);
            farVisual(level, SpaceVisualMessage.FLAG_END, null, 0);
            discard();
        }
    }

    /**
     * One warhead, aimed at point {@code index} of the ring (index order = around the ring). A ring point where entities
     * do not tick (the ring can reach past the simulation distance) is pulled toward the target until it does: the
     * warhead would stop there (it never flies into such a chunk) and every warhead must still land.
     */
    private void release(ServerLevel level, int index, int count) {
        double angle = ringPhase + index * Mth.TWO_PI / count;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        double r = ring;
        for (int step = RING_PULL_STEPS; step > 0; step--) {
            r = ring * step / RING_PULL_STEPS;
            if (GuidedPhysics.ticks(level, new Vec3(target.x + cos * r, target.y, target.z + sin * r))) break;
            r = 0.0;
        }
        double ax = target.x + cos * r, az = target.z + sin * r;
        Vec3 aim = new Vec3(ax, GuidedPhysics.groundY(level, ax, az, target.y), az);
        Vec3 from = position().add(0.0, -1.5, 0.0);
        Vec3 side = new Vec3(ax - from.x, 0.0, az - from.z);
        side = side.lengthSqr() < 1.0e-4 ? Vec3.ZERO : side.normalize();
        Vec3 velocity = side.scale(0.7).add(0.0, -0.9 + vy, 0.0);
        WarheadEntity.spawn(level, from, ownerId, getPower(), aim, velocity, index);
        level.sendParticles(ParticleTypes.POOF, from.x, from.y, from.z, 8, 0.3, 0.3, 0.3, 0.05);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 4.0f, 0.6f);
    }

    /**
     * Far visual: position, velocity, phase and warheads released (players beyond entity tracking draw it); the user
     * (may be null) gets {@code userFlags} on top of {@code flags}.
     */
    private void farVisual(ServerLevel level, int flags, @Nullable UUID user, int userFlags) {
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.MIRV, getId(), position(),
                MirvRemoteItem.zoneRadius(getPower()), getPower(), age, flags, getDeltaMovement(),
                visualData(ROLE_MISSILE, phase(), released(), count()), user, userFlags);
    }

    /** {@link SpaceVisualMessage#data()} of a MIRV visual: role (bits 0-1), phase (2-5), released (6-11), count (12-17). */
    public static int visualData(int role, int phase, int released, int count) {
        return (role & 3) | ((phase & 15) << 2) | (Mth.clamp(released, 0, 63) << 6) | (Mth.clamp(count, 0, 63) << 12);
    }

    // ---- client ----

    /** Client: ignition smoke on the pad, the smoke column of the climb, re-entry sparks. */
    private void clientTick() {
        Level level = level();
        int phase = phase();
        double x = getX(), y = getY(), z = getZ();
        if (phase == IGNITION) {
            for (int i = 0; i < 3; i++) {
                double a = random.nextDouble() * Mth.TWO_PI, r = 1.0 + random.nextDouble() * 2.5;
                level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x + Math.cos(a) * r, y + 0.3, z + Math.sin(a) * r,
                        Math.cos(a) * 0.06, 0.02, Math.sin(a) * 0.06);
            }
            level.addParticle(ParticleTypes.FLAME, true, x, y + 0.3, z, 0.0, -0.05, 0.0);
            if (tickCount % 3 == 0) level.addParticle(ParticleTypes.LAVA, x, y + 0.3, z, 0.0, 0.0, 0.0);
        } else if (phase == ASCENT) {
            ascentTrail(level, this, xo, yo, zo, x, y, z);
        } else if (phase == REENTRY) {
            level.addParticle(ParticleTypes.FLAME, true, x, y - 1.0, z, (random.nextDouble() - 0.5) * 0.2, 0.3, (random.nextDouble() - 0.5) * 0.2);
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, x, y + 2.0, z, 0.0, 0.1, 0.0);
        }
    }

    /** Client: flame at the nozzle and the long-lasting smoke column filling the gap since the last tick. */
    public static void ascentTrail(Level level, @Nullable SpaceEntity e, double x0, double y0, double z0, double x, double y, double z) {
        var random = level.random;
        level.addParticle(ParticleTypes.FLAME, true, x, y - 0.5, z, (random.nextDouble() - 0.5) * 0.1, -0.4, (random.nextDouble() - 0.5) * 0.1);
        level.addParticle(ParticleTypes.FLAME, true, x, y - 1.0, z, (random.nextDouble() - 0.5) * 0.15, -0.6, (random.nextDouble() - 0.5) * 0.15);
        double dy = y - y0;
        if (Math.abs(dy) > 16.0) y0 = y; // teleport, not a trail
        int puffs = 3;
        for (int i = 0; i < puffs; i++) {
            double k = i / (double) puffs;
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, Mth.lerp(k, x0, x) + (random.nextDouble() - 0.5) * 0.6,
                    Mth.lerp(k, y0, y) - 1.5, Mth.lerp(k, z0, z) + (random.nextDouble() - 0.5) * 0.6,
                    (random.nextDouble() - 0.5) * 0.02, 0.01, (random.nextDouble() - 0.5) * 0.02);
        }
        level.addParticle(ParticleTypes.LARGE_SMOKE, true, x, y - 2.0, z, (random.nextDouble() - 0.5) * 0.1, -0.1, (random.nextDouble() - 0.5) * 0.1);
    }

    // ---- save ----

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(PHASE, (byte) Mth.clamp(tag.getInt("Phase"), IGNITION, SPLIT));
        phaseTicks = Math.max(0, tag.getInt("PhaseTicks"));
        pad = new Vec3(tag.getDouble("PadX"), tag.getDouble("PadY"), tag.getDouble("PadZ"));
        vy = Mth.clamp(tag.getDouble("VY"), -REENTRY_SPEED, ASCENT_MAX);
        exitY = tag.getDouble("ExitY");
        splitY = tag.getDouble("SplitY");
        if (!(exitY > splitY)) {
            exitY = getY() + 160.0;
            splitY = target.y + SPLIT_HEIGHT;
        }
        ringPhase = tag.getFloat("RingPhase");
        ring = Mth.clamp(tag.getFloat("Ring"), 4.0f, MirvRemoteItem.MAX_RING);
        entityData.set(COUNT, Mth.clamp(tag.getInt("Count"), 1, 63));
        entityData.set(RELEASED, Mth.clamp(tag.getInt("Released"), 0, 63));
        lastTick = tag.contains("LastTick") ? tag.getLong("LastTick") : -1L;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Phase", phase());
        tag.putInt("PhaseTicks", phaseTicks);
        tag.putDouble("PadX", pad.x);
        tag.putDouble("PadY", pad.y);
        tag.putDouble("PadZ", pad.z);
        tag.putDouble("VY", vy);
        tag.putDouble("ExitY", exitY);
        tag.putDouble("SplitY", splitY);
        tag.putFloat("RingPhase", ringPhase);
        tag.putFloat("Ring", ring);
        tag.putInt("Count", count());
        tag.putInt("Released", released());
        tag.putLong("LastTick", lastTick);
    }
}
