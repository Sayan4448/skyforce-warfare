package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.util.SkyExplosions;
import immersive_aircraft.entity.EngineVehicle;
import immersive_aircraft.entity.bullet.BulletEntity;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Air-to-air / air-to-ground missile. Homes on a synced target by proportional navigation (gain {@link #NAV_GAIN},
 * turn rate capped at {@link #MAX_TURN_DEGREES} per tick), falls back to pure pursuit when the target is behind or
 * moving away, can be decoyed by flares, explodes on impact or when it passes within {@link #PROXIMITY} blocks of its
 * target. Steered on both sides; the server is authoritative and syncs its exact velocity (the vanilla motion packet
 * clamps each axis to 3.9 b/t, slower than this missile).
 */
public class MissileEntity extends BulletEntity {
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Vector3f> VELOCITY = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.VECTOR3);

    private static final int LIFETIME = 160;            // 8 s
    private static final int ARM_TICKS = 4;             // fly straight to clear the launcher
    public static final double MAX_SPEED = 5.0;         // blocks/tick
    private static final double ACCEL = 0.25;
    public static final double NAV_GAIN = 3.0;
    public static final double MAX_TURN_DEGREES = 8.0;
    private static final double MAX_TURN = Math.toRadians(MAX_TURN_DEGREES);
    private static final double PURSUIT_ANGLE = Math.toRadians(70.0); // beyond this off-boresight, PN gives up
    public static final double PROXIMITY = 3.0;
    private static final double DECOY_RANGE = 20.0;
    private static final float DECOY_CHANCE = 0.55f;    // per flare seen ahead
    private static final double MAX_TARGET_SPEED = 8.0; // blocks/tick; a bigger jump is a teleport, not motion

    public final FlightDir flight = new FlightDir();
    private final IntOpenHashSet seenFlares = new IntOpenHashSet();

    // Target velocity measured from our own samples of its position, the same way on both sides. Vanilla xo/yo/zo
    // cannot be used: on the server a client-driven vehicle or a player is moved between ticks, so xo == position.
    private int leadTargetId = -1;
    @Nullable private Vec3 leadLast;
    private Vec3 leadVelocity = Vec3.ZERO;

    public MissileEntity(EntityType<? extends MissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TARGET, -1);
        entityData.define(VELOCITY, new Vector3f());
    }

    public void setTarget(@Nullable Entity target) {
        entityData.set(TARGET, target == null ? -1 : target.getId());
    }

    @Nullable
    public Entity getTarget() {
        int id = entityData.get(TARGET);
        Entity e = id < 0 ? null : level().getEntity(id);
        return e != null && e.isAlive() ? e : null;
    }

    @Override
    protected float getInertia() {
        return 1.0f;
    }

    @Override
    protected boolean shouldBurn() {
        return false;
    }

    // The vanilla trail spawns half a block above the projectile: use a particle that pops out of water at once.
    @Override
    protected ParticleOptions getTrailParticle() {
        return ParticleTypes.BUBBLE;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    /** Ticks before a harmless airburst. */
    protected int lifetime() {
        return LIFETIME;
    }

    /** Explosion power on impact or proximity. */
    protected float explosionPower() {
        return SkyConfig.MISSILE_POWER.get().floatValue();
    }

    // Projectile.lerpMotion also turns the entity (projectile yaw convention) on the first motion packet: velocity only.
    @Override
    public void lerpMotion(double x, double y, double z) {
        setDeltaMovement(x, y, z);
    }

    @Override
    public void tick() {
        if (!level().isClientSide && tickCount > lifetime()) {
            airburst();
            return;
        }
        if (level().isClientSide) {
            Vector3f v = entityData.get(VELOCITY);
            if (v.lengthSquared() > 1.0e-6f) setDeltaMovement(v.x(), v.y(), v.z()); // exact server velocity
        }
        steer();
        super.tick();
        if (isRemoved()) return;
        if (level().isClientSide) {
            flight.update(getDeltaMovement());
            trail(new Vec3(xo, yo, zo), position());
            warnTarget();
        } else {
            Vec3 v = getDeltaMovement();
            entityData.set(VELOCITY, new Vector3f((float) v.x, (float) v.y, (float) v.z));
            checkDecoys();
            proximityFuse();
        }
    }

    /** Proportional navigation toward the target (pursuit when PN has nothing to work with), then accelerate. */
    protected void steer() {
        Vec3 velocity = getDeltaMovement();
        double speed = velocity.length();
        if (speed < 1.0e-3) return; // client copy before its first motion packet
        Vec3 dir = velocity.scale(1.0 / speed);

        Entity tracked = getTarget();
        trackTarget(tracked);
        Entity target = tickCount >= ARM_TICKS ? tracked : null;
        if (target != null) {
            Vec3 r = Targeting.center(target).subtract(position().add(0.0, getBbHeight() * 0.5, 0.0));
            double dist = r.length();
            if (dist > 1.0e-3) {
                Vec3 los = r.scale(1.0 / dist);
                Vec3 relative = leadVelocity.subtract(velocity);
                double closing = -relative.dot(los);
                Vec3 want;
                if (closing <= 0.2 || Math.acos(Mth.clamp(dir.dot(los), -1.0, 1.0)) > PURSUIT_ANGLE) {
                    want = los;
                } else {
                    // LOS rotation rate (rad/tick) and the PN command a = N * Vc * (omega x los), in blocks/tick^2.
                    Vec3 omega = r.cross(relative).scale(1.0 / (dist * dist));
                    Vec3 accel = omega.cross(los).scale(NAV_GAIN * closing);
                    want = velocity.add(accel);
                }
                dir = turn(dir, want, MAX_TURN);
            }
        }
        speed = speed < MAX_SPEED ? Math.min(MAX_SPEED, speed + ACCEL) : Math.max(MAX_SPEED, speed - ACCEL);
        setDeltaMovement(dir.scale(speed));
    }

    /** Unit {@code dir} turned toward {@code want} by at most {@code maxAngle} radians. */
    protected static Vec3 turn(Vec3 dir, Vec3 want, double maxAngle) {
        if (want.lengthSqr() < 1.0e-9) return dir;
        want = want.normalize();
        double cos = Mth.clamp(dir.dot(want), -1.0, 1.0);
        if (Math.acos(cos) <= maxAngle) return want;
        Vec3 perp = want.subtract(dir.scale(cos));
        if (perp.lengthSqr() < 1.0e-8) perp = Math.abs(dir.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
        return dir.scale(Math.cos(maxAngle)).add(perp.normalize().scale(Math.sin(maxAngle))).normalize();
    }

    /** Samples the target once per tick and smooths its velocity; resets when the target changes. */
    private void trackTarget(@Nullable Entity target) {
        if (target == null) {
            leadTargetId = -1;
            leadLast = null;
            leadVelocity = Vec3.ZERO;
            return;
        }
        Vec3 c = Targeting.center(target);
        if (target.getId() != leadTargetId || leadLast == null) {
            leadTargetId = target.getId();
            leadVelocity = Vec3.ZERO;
        } else {
            Vec3 step = c.subtract(leadLast);
            leadVelocity = step.lengthSqr() > MAX_TARGET_SPEED * MAX_TARGET_SPEED ? Vec3.ZERO : leadVelocity.lerp(step, 0.5);
        }
        leadLast = c;
    }

    /** Server: each flare ahead of the missile gets one chance to steal it. */
    private void checkDecoys() {
        Entity target = getTarget();
        if (target == null || target instanceof FlareEntity) return;
        Vec3 dir = getDeltaMovement().normalize();
        for (FlareEntity flare : level().getEntitiesOfClass(FlareEntity.class, getBoundingBox().inflate(DECOY_RANGE))) {
            Vec3 to = flare.position().subtract(position());
            double d = to.length();
            if (d > DECOY_RANGE || d < 1.0e-3 || dir.dot(to) / d < 0.5) continue; // within 60 deg ahead
            if (!seenFlares.add(flare.getId())) continue;
            if (random.nextFloat() < DECOY_CHANCE) {
                setTarget(flare);
                return;
            }
        }
    }

    /**
     * Server: detonate if the missile passed within PROXIMITY (plus the target's half width) of the target during the
     * last tick, measured on the relative motion of both (a 5 b/t missile and a 3 b/t jet close 8 blocks per tick).
     */
    private void proximityFuse() {
        if (tickCount < ARM_TICKS) return;
        Entity target = getTarget();
        if (target == null) return;
        Vec3 c1 = Targeting.center(target);
        Vec3 c0 = c1.subtract(leadVelocity);
        double h = getBbHeight() * 0.5;
        Vec3 a = new Vec3(xo, yo + h, zo).subtract(c0);  // relative position at the start of the tick
        Vec3 b = position().add(0.0, h, 0.0).subtract(c1); // and now
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        double k = len2 < 1.0e-9 ? 1.0 : Mth.clamp(-a.dot(ab) / len2, 0.0, 1.0);
        Vec3 closest = a.add(ab.scale(k));
        double r = PROXIMITY + target.getBbWidth() * 0.5;
        if (closest.lengthSqr() <= r * r) {
            if (target instanceof FlareEntity) target.discard();
            detonate(new Vec3(xo, yo, zo).lerp(position(), k));
        }
    }

    @Override
    protected void onHit(HitResult result) {
        if (level().isClientSide || isRemoved()) return; // the server decides, clients just see the explosion
        Vec3 at = result.getLocation();
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, explosionPower());
        super.onHit(result); // direct-hit damage, then discard
    }

    /** Server: explodes here and disappears. */
    protected void detonate(Vec3 at) {
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, explosionPower());
        discard();
    }

    /** Server: out of fuel, self-destruct in the air without damage. */
    protected void airburst() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 1, 0.0, 0.0, 0.0, 0.0);
            server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 10, 0.4, 0.4, 0.4, 0.02);
        }
        discard();
    }

    /** Client: flame at the nozzle and a dense smoke trail that fills the gap since the last tick. */
    protected void trail(Vec3 from, Vec3 to) {
        Vec3 d = flight.get(1.0f);
        if (d == null) return;
        double h = getBbHeight() * 0.5;
        Vec3 tail = to.add(0.0, h, 0.0).subtract(d.scale(0.7));
        Vec3 prevTail = from.add(0.0, h, 0.0).subtract(d.scale(0.7));
        if (prevTail.distanceToSqr(tail) > 16.0 * 16.0) prevTail = tail; // teleport, not a trail
        level().addParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z, -d.x * 0.08, -d.y * 0.08, -d.z * 0.08);
        for (int i = 0; i < 4; i++) {
            Vec3 p = prevTail.lerp(tail, i / 4.0);
            level().addParticle(ParticleTypes.CLOUD, true, p.x, p.y, p.z,
                    (random.nextDouble() - 0.5) * 0.02, 0.01, (random.nextDouble() - 0.5) * 0.02);
        }
    }

    /** Client: light IA's MSL warning on the targeted vehicle (its pilot hears and sees it). */
    private void warnTarget() {
        Entity target = getTarget();
        if (target != null && !(target instanceof FlareEntity) && target.getRootVehicle() instanceof EngineVehicle vehicle) {
            vehicle.mslWarning = Math.max(vehicle.mslWarning, 5);
        }
    }
}
