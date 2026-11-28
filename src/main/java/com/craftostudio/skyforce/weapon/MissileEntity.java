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

/**
 * Air-to-air / air-to-ground missile. Homes on a synced target with a limited turn rate (steered on both sides,
 * the server is authoritative), can be decoyed by flares, explodes on impact or within 2 blocks of its target.
 */
public class MissileEntity extends BulletEntity {
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.INT);

    private static final int LIFETIME = 160;            // 8 s
    private static final int ARM_TICKS = 4;             // fly straight to clear the launcher
    private static final double MAX_SPEED = 3.8;        // blocks/tick
    private static final double ACCEL = 0.12;
    private static final double TURN_RATE = Math.toRadians(6.0);
    private static final double PROXIMITY = 2.0;
    private static final double DECOY_RANGE = 20.0;
    private static final float DECOY_CHANCE = 0.55f;    // per flare seen ahead

    public final FlightDir flight = new FlightDir();
    private final IntOpenHashSet seenFlares = new IntOpenHashSet();

    public MissileEntity(EntityType<? extends MissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(TARGET, -1);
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

    @Override
    public void tick() {
        if (!level().isClientSide && tickCount > LIFETIME) {
            airburst();
            return;
        }
        steer();
        super.tick();
        if (isRemoved()) return;
        if (level().isClientSide) {
            flight.update(getDeltaMovement());
            trail();
            warnTarget();
        } else {
            checkDecoys();
            proximityFuse();
        }
    }

    private void steer() {
        Vec3 velocity = getDeltaMovement();
        double speed = velocity.length();
        if (speed < 1.0e-3) return; // client copy before its first motion packet
        Vec3 dir = velocity.scale(1.0 / speed);

        Entity target = tickCount >= ARM_TICKS ? getTarget() : null;
        if (target != null) {
            // Lead pursuit: aim where the target will be when we get there.
            Vec3 aim = Targeting.center(target);
            double eta = Math.min(aim.distanceTo(position()) / Math.max(speed, 0.5), 30.0);
            aim = aim.add(target.position().subtract(target.xo, target.yo, target.zo).scale(eta));
            Vec3 want = aim.subtract(position());
            if (want.lengthSqr() > 1.0e-6) {
                want = want.normalize();
                double cos = Mth.clamp(dir.dot(want), -1.0, 1.0);
                if (Math.acos(cos) <= TURN_RATE) {
                    dir = want;
                } else {
                    Vec3 perp = want.subtract(dir.scale(cos));
                    if (perp.lengthSqr() < 1.0e-8) perp = new Vec3(0.0, 1.0, 0.0);
                    dir = dir.scale(Math.cos(TURN_RATE)).add(perp.normalize().scale(Math.sin(TURN_RATE))).normalize();
                }
            }
        }
        speed = speed < MAX_SPEED ? Math.min(MAX_SPEED, speed + ACCEL) : Math.max(MAX_SPEED, speed - ACCEL);
        setDeltaMovement(dir.scale(speed));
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

    /** Server: detonate if the last move passed within PROXIMITY of the target. */
    private void proximityFuse() {
        if (tickCount < ARM_TICKS) return;
        Entity target = getTarget();
        if (target == null) return;
        Vec3 c = Targeting.center(target);
        Vec3 a = new Vec3(xo, yo, zo);
        Vec3 ab = position().subtract(a);
        double len2 = ab.lengthSqr();
        double k = len2 < 1.0e-9 ? 1.0 : Mth.clamp(c.subtract(a).dot(ab) / len2, 0.0, 1.0);
        Vec3 closest = a.add(ab.scale(k));
        double r = PROXIMITY + target.getBbWidth() * 0.5;
        if (closest.distanceToSqr(c) <= r * r) {
            if (target instanceof FlareEntity) target.discard();
            detonate(closest);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        if (level().isClientSide || isRemoved()) return; // the server decides, clients just see the explosion
        Vec3 at = result.getLocation();
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, SkyConfig.MISSILE_POWER.get().floatValue());
        super.onHit(result); // direct-hit damage, then discard
    }

    private void detonate(Vec3 at) {
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, SkyConfig.MISSILE_POWER.get().floatValue());
        discard();
    }

    /** Server: out of fuel, self-destruct in the air without damage. */
    private void airburst() {
        if (level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.EXPLOSION, getX(), getY(), getZ(), 1, 0.0, 0.0, 0.0, 0.0);
            server.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY(), getZ(), 10, 0.4, 0.4, 0.4, 0.02);
        }
        discard();
    }

    /** Client: flame at the nozzle and a dense smoke trail that fills the gap of a fast missile. */
    private void trail() {
        Vec3 d = flight.get(1.0f);
        if (d == null) return;
        double h = getBbHeight() * 0.5;
        Vec3 tail = position().add(0.0, h, 0.0).subtract(d.scale(0.7));
        Vec3 prevTail = new Vec3(xo, yo + h, zo).subtract(d.scale(0.7));
        level().addParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z, -d.x * 0.08, -d.y * 0.08, -d.z * 0.08);
        for (int i = 0; i < 3; i++) {
            Vec3 p = prevTail.lerp(tail, i / 3.0);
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
