package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.UUID;

/**
 * One MIRV warhead: released by the bus with a small push toward its point of the ring, it steers onto that point
 * ({@link #getTarget()}, on the ground) accelerating to {@link #MAX_SPEED}, glowing, with a trail, and explodes on the
 * first block, fluid or creature it meets (a {@link SpaceBlast} owned by the user, power of the remote). Released one by
 * one around the ring, the impacts chain. Fail closed: an unloaded chunk or one where entities do not tick ahead, a
 * freeze (its chunk stopped ticking for a while), the world bottom or its lifetime remove it without a blast.
 */
public class WarheadEntity extends SpaceEntity {
    public static final double MAX_SPEED = 3.4;
    private static final double ACCEL = 0.12;
    private static final double MAX_TURN = Math.toRadians(7.0);
    private static final int VISUAL_EVERY = 4;
    /** Client: trail points kept (newest first), for the renderer's ribbon. */
    public static final int TRAIL_POINTS = 24;

    private int index;
    /** Server: game time of the last tick (saved), to spot a freeze ({@link GuidedPhysics#resumedLate}). */
    private long lastTick = -1L;
    /** Client: recent positions (newest first). */
    public final ArrayDeque<Vec3> trail = new ArrayDeque<>();

    public WarheadEntity(EntityType<? extends WarheadEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 5.0f + TRAIL_POINTS * (float) MAX_SPEED * 0.5f;
    }

    @Override
    protected int maxAge() {
        return 20 * 30;
    }

    /** Server: a warhead released at {@code pos}, owned by {@code owner} (may be offline: then it is cosmetic only). */
    @Nullable
    public static WarheadEntity spawn(ServerLevel level, Vec3 pos, @Nullable UUID owner, int power, Vec3 aim, Vec3 velocity, int index) {
        WarheadEntity w = SkyEntities.MIRV_WARHEAD.get().create(level);
        if (w == null) return null;
        w.setup(pos, null, power, aim, false);
        w.ownerId = owner;
        w.index = index;
        w.setDeltaMovement(velocity);
        if (!level.addFreshEntity(w)) return null;
        w.farVisual(level, 0);
        return w;
    }

    /** The warhead blast (one of the ring). */
    public static SpaceBlast.Spec blast(float pitch) {
        return SpaceBlast.spec(MirvRemoteItem.RADIUS_AT_MAX_POWER).damage(40.0f).reach(1.3f).knockback(1.2f).fire(0.04f)
                .debris(8).style(SpaceBlast.STYLE_FIRE).sound(SkySounds.BIG_EXPLOSION.get(), 6.0f, pitch, 1.6f);
    }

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
        // Frozen in a chunk that stopped ticking, now running again (minutes or sessions later): no late blast.
        if (late || getY() < level.getMinBuildHeight() - 16) {
            fizzle(level);
            return;
        }
        Vec3 v = getDeltaMovement();
        double speed = Math.min(MAX_SPEED, v.length() + ACCEL);
        Vec3 dir = v.lengthSqr() < 1.0e-6 ? new Vec3(0.0, -1.0, 0.0) : v.normalize();
        Vec3 want = target.subtract(position());
        if (want.lengthSqr() > 1.0) dir = GuidedPhysics.turn(dir, want, MAX_TURN);
        v = dir.scale(speed);
        Vec3 from = position();
        GuidedPhysics.Hit hit = GuidedPhysics.sweep(level, this, from, from.add(v), GuidedPhysics::hittable);
        if (hit != null) {
            // Only where entities tick (a loaded chunk beyond the simulation distance does not): else fail closed.
            if (hit.unloaded() || !GuidedPhysics.ticks(level, hit.at())) fizzle(level);
            else explode(level, hit.at());
            return;
        }
        // Never into a chunk that does not tick: the warhead would freeze there and go off when it runs again.
        if (!GuidedPhysics.ticks(level, from.add(v))) {
            fizzle(level);
            return;
        }
        // Past its point (nothing solid there: a hole, the void): it goes off at the aim height.
        if (from.y + v.y <= target.y - 2.0 && from.y > target.y - 2.0) {
            explode(level, new Vec3(from.x + v.x, target.y, from.z + v.z));
            return;
        }
        setDeltaMovement(v);
        setPos(from.x + v.x, from.y + v.y, from.z + v.z);
        if (tickCount % VISUAL_EVERY == 0) farVisual(level, 0);
    }

    private void explode(ServerLevel level, Vec3 at) {
        SpaceBlast.start(level, at, getOwner(level), this, getPower(), blast(0.8f + (index % 5) * 0.06f));
        farVisual(level, SpaceVisualMessage.FLAG_END);
        discard();
    }

    /** Removed without a blast (fail closed). */
    private void fizzle(ServerLevel level) {
        level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 6, 0.3, 0.3, 0.3, 0.02);
        farVisual(level, SpaceVisualMessage.FLAG_END);
        discard();
    }

    private void farVisual(ServerLevel level, int flags) {
        SpaceVisualMessage.broadcast(level, SpaceVisualMessage.DEFAULT_RANGE, SpaceVisualMessage.MIRV, getId(), position(),
                MirvRemoteItem.warheadRadius(getPower()), getPower(), age, flags, getDeltaMovement(),
                MirvMissileEntity.visualData(MirvMissileEntity.ROLE_WARHEAD, 0, index, 0), null, 0);
    }

    // ---- client ----

    private void clientTick() {
        Vec3 p = position();
        Vec3 last = trail.peekFirst();
        if (last != null && last.distanceToSqr(p) > 32.0 * 32.0) trail.clear(); // teleport
        trail.addFirst(p);
        while (trail.size() > TRAIL_POINTS) trail.removeLast();
        Level level = level();
        level.addParticle(ParticleTypes.FLAME, true, p.x, p.y, p.z, 0.0, 0.0, 0.0);
        if (tickCount % 2 == 0) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, true, p.x, p.y + 0.3, p.z,
                    (random.nextDouble() - 0.5) * 0.05, 0.02, (random.nextDouble() - 0.5) * 0.05);
        }
    }

    /** Client: trail points, newest first (copy-free iteration). */
    public Iterator<Vec3> trailPoints() {
        return trail.iterator();
    }

    public int index() {
        return index;
    }

    // ---- save ----

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        index = Mth.clamp(tag.getInt("Index"), 0, 63);
        lastTick = tag.contains("LastTick") ? tag.getLong("LastTick") : -1L;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Index", index);
        tag.putLong("LastTick", lastTick);
    }
}
