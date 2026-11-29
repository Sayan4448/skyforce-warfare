package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Giant three-legged walker (original design after the public-domain war machine of H.G. Wells' 1898 novel): walks
 * out of the wormhole, strides around the invaded area and fires its heat ray, then walks back into the wormhole.
 * <p>Heat ray cycle: {@link #CHARGE_TICKS} of charge (the head tracks the foe), then {@link #FIRE_TICKS} of fire, one
 * {@link SpaceBlast} pulse every {@link #PULSE_TICKS} where the ray meets the first block. Precise mode: the ray holds on
 * the foe and drills (each pulse clips deeper into the fresh crater; small deep craters). Wide mode: the ray sweeps
 * sideways across the foe's position (wider, shallow craters). The legs are animated client-side from the distance
 * walked ({@link #stride}).
 */
public class AlienTripodEntity extends AlienEntity {
    public static final int CHARGE_TICKS = 30, FIRE_TICKS = 24, PULSE_TICKS = 6;
    /** Height of the head (ray origin) above the feet, in blocks. */
    public static final float HEAD_HEIGHT = 12.0f;
    private static final double WALK_SPEED = 0.16, RAY_RANGE = 72.0;
    private static final int REST_PRECISE = 50, REST_WIDE = 40;

    /** Client: blocks walked (drives the gait) and its previous value for interpolation. */
    public float stride, strideO;
    /** Client: smoothed walking speed in blocks per tick (gait amplitude). */
    public float speed, speedO;

    private int rayTick = -1, rest = 40;
    private Vec3 rayAim = Vec3.ZERO, sweep = Vec3.ZERO, waypoint;
    private int stepSound;

    public AlienTripodEntity(EntityType<? extends AlienTripodEntity> type, Level level) {
        super(type, level);
        xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 320.0).add(Attributes.ARMOR, 10.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.FOLLOW_RANGE, 64.0);
    }

    /** Head (ray origin) at the current position. */
    public Vec3 head(float partialTick) {
        float yaw = Mth.rotLerp(partialTick, yRotO, getYRot()) * Mth.DEG_TO_RAD;
        Vec3 p = getPosition(partialTick);
        return new Vec3(p.x - Mth.sin(yaw) * 1.6, p.y + HEAD_HEIGHT, p.z + Mth.cos(yaw) * 1.6);
    }

    /** 0 = no ray, (0, 1) = charging, 1 = firing; from the synced shot start (both sides). */
    public float rayPhase(float partialTick) {
        float t = shotAge(partialTick);
        if (t < 0 || t > CHARGE_TICKS + FIRE_TICKS) return 0f;
        return t >= CHARGE_TICKS ? 1f : Math.max(0.001f, t / CHARGE_TICKS);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            strideO = stride;
            speedO = speed;
            float moved = (float) Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
            stride += moved;
            speed = Mth.lerp(0.2f, speed, moved);
        }
    }

    @Override
    protected double scanRadius() {
        return 56.0;
    }

    @Override
    protected void fightTick(ServerLevel level) {
        Vec3 goal = goal(level);
        boolean firing = rayTick >= 0;
        walkToward(level, goal, firing ? WALK_SPEED * 0.35 : WALK_SPEED, 4.0);
        if (foe != null) turnToward(foe.position(), firing ? 1.5f : 3.0f);
        if (firing) rayTick(level);
        else if (--rest <= 0 && foe != null && head(1f).distanceTo(foe.getEyePosition()) < RAY_RANGE) startRay(level);
    }

    @Override
    protected boolean leaveTick(ServerLevel level) {
        if (rayTick >= 0) {
            rayTick = -1;
            clearShot();
        }
        walkToward(level, home, WALK_SPEED * 1.2, 0.0);
        return horizontalDist(position(), home) < 2.5;
    }

    /** Keep ~22 blocks from the foe (out of its reach, in ray range); no foe = wander inside the area. */
    private Vec3 goal(ServerLevel level) {
        if (foe != null) {
            Vec3 away = position().subtract(foe.position());
            Vec3 flat = new Vec3(away.x, 0, away.z);
            if (flat.lengthSqr() < 1.0e-4) flat = new Vec3(1, 0, 0);
            return foe.position().add(flat.normalize().scale(22.0));
        }
        if (waypoint == null || horizontalDist(position(), waypoint) < 3.0 || tickCount % 200 == 0) {
            double r = AlienInvasionRemoteItem.areaRadius(power()) * 0.7;
            double a = random.nextDouble() * Math.PI * 2.0;
            waypoint = center.add(Math.cos(a) * r * random.nextDouble(), 0, Math.sin(a) * r * random.nextDouble());
        }
        return waypoint;
    }

    /** Strides toward {@code goal} (stops within {@code near}), feet on the ground, inside the leash, only where entities tick. */
    private void walkToward(ServerLevel level, Vec3 goal, double speed, double near) {
        Vec3 flat = new Vec3(goal.x - getX(), 0, goal.z - getZ());
        double dist = flat.length();
        Vec3 next = position();
        if (dist > near && dist > 1.0e-3) {
            next = next.add(flat.scale(Math.min(speed, dist - near) / dist));
            if (!leaving() && horizontalDist(next, center) > areaLeash()) next = position();
            if (foe == null || leaving()) turnToward(goal, 2.5f);
        }
        if (!entityTicking(next)) next = position();
        double ground = groundY(next.x, next.z);
        double y = Mth.lerp(0.15, getY(), ground); // the long legs soak up the bumps
        setPos(next.x, y, next.z);
        if (next.distanceToSqr(xo, next.y, zo) > 1.0e-4 && ++stepSound % 18 == 0) {
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_GOLEM_STEP, SoundSource.HOSTILE, 3.0f, 0.4f);
        }
    }

    private void startRay(ServerLevel level) {
        rayTick = 0;
        rayAim = foe.getEyePosition();
        Vec3 dir = rayAim.subtract(head(1f));
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        double half = AlienInvasionRemoteItem.areaRadius(power()) * 0.35;
        sweep = side.lengthSqr() < 1.0e-6 ? Vec3.ZERO : side.normalize().scale(half);
        markShot();
        setAim(clip(head(1f), rayAim));
        sound(level, head(1f), SkySounds.ORBITAL_CHARGE.get(), 4.0f, 1.2f);
    }

    private void rayTick(ServerLevel level) {
        rayTick++;
        if (rayTick < CHARGE_TICKS) {
            if (foe != null && foe.isAlive()) rayAim = foe.getEyePosition(); // the head tracks while charging
            setAim(clip(head(1f), rayAim));
            return;
        }
        int f = rayTick - CHARGE_TICKS;
        if (f == 0) sound(level, head(1f), SkySounds.MOTHERSHIP_BEAM.get(), 5.0f, 1.4f);
        Vec3 point = rayAim;
        if (wide()) point = point.add(sweep.scale(f / (double) FIRE_TICKS * 2.0 - 1.0));
        Vec3 from = head(1f);
        Vec3 dir = point.subtract(from);
        if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0, -1, 0);
        Vec3 hit = clip(from, from.add(dir.normalize().scale(RAY_RANGE)));
        if (foe != null && foe.isAlive()) hit = foe.getBoundingBox().inflate(0.5).clip(from, hit).orElse(hit); // stops on the foe
        setAim(hit);
        if (f % 2 == 0) level.sendParticles(ParticleTypes.FLAME, hit.x, hit.y + 0.3, hit.z, 4, 0.6, 0.3, 0.6, 0.02);
        if (f % PULSE_TICKS == 0) pulse(level, hit);
        if (f >= FIRE_TICKS) {
            rayTick = -1;
            rest = wide() ? REST_WIDE : REST_PRECISE;
        }
    }

    /** One heat-ray impact: a small crater through every SpaceBlast gate (cosmetic without an online owner). */
    private void pulse(ServerLevel level, Vec3 hit) {
        ServerPlayer owner = owner(level);
        boolean precise = !wide();
        SpaceBlast.start(level, hit, owner, this, power(), SpaceBlast.spec(precise ? 4.5f : 6.5f)
                .style(SpaceBlast.STYLE_FIRE)
                .kind(SpaceBlast.Kind.FIRE)
                .damage(precise ? 30.0f : 20.0f)
                .reach(precise ? 1.4f : 1.2f)
                .knockback(0.6f)
                .squash(precise ? 0.6f : 2.2f) // deep shaft vs wide shallow scar
                .grow(4)
                .fire(precise ? 0.05f : 0.12f)
                .sound(SkySounds.PLASMA_IMPACT.get(), 3.0f, 1.1f, 0.6f));
    }

    private static void sound(ServerLevel level, Vec3 p, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, p.x, p.y, p.z, sound, SoundSource.HOSTILE, volume, pitch);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        rayTick = -1;
        clearShot();
        if (level() instanceof ServerLevel level) {
            // cosmetic only (no owner): the wreck goes up in a fireball
            SpaceBlast.start(level, position().add(0, HEAD_HEIGHT * 0.8, 0), null, this, power(),
                    SpaceBlast.spec(10.0f).noBlocks().style(SpaceBlast.STYLE_ALIEN).sound(SkySounds.BIG_EXPLOSION.get(), 6.0f, 0.8f, 2.0f));
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.CONDUIT_AMBIENT_SHORT;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 160;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.GENERIC_EXPLODE;
    }

    @Override
    protected float getSoundVolume() {
        return 4.0f;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = getBoundingBox().inflate(6.0, 2.0, 6.0);
        return shotTime() > Integer.MIN_VALUE / 4 ? box.minmax(new AABB(aim(), aim()).inflate(3.0)) : box;
    }
}
