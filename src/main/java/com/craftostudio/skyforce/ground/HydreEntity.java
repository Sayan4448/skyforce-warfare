package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.weapon.Targeting;
import com.craftostudio.skyforce.weapon.WeaponRules;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.entity.bullet.BulletEntity;
import immersive_aircraft.entity.misc.WeaponMount;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Anti-aircraft tank: 360° turret, twin autocannon (F) whose rounds burst near aircraft, surface-to-air missiles (C)
 * that home on an automatic radar lock, H to switch to the next target in the cone, and a spinning radar.
 * <p>
 * The lock runs on the server (no client says what is locked): an aircraft or hostile flyer in a cone in front of the
 * guns, in sight, held for {@link Targeting#lockTicks} (twice as long on a stealth target). Its target and progress are
 * synced for the HUD and tones.
 */
public class HydreEntity extends TurretVehicleEntity {
    /** Entity events: a round left the left / right barrel, a missile left the left / right rail. */
    public static final byte EVENT_FLAK_LEFT = 91, EVENT_FLAK_RIGHT = 92, EVENT_SAM_LEFT = 93, EVENT_SAM_RIGHT = 94;
    public static final float MIN_ELEVATION = -5.0f, MAX_ELEVATION = 85.0f;
    private static final float TRAVERSE_SPEED = 8.0f, ELEVATION_SPEED = 5.0f; // degrees per tick

    /** Lock progress needed to lock; each tick in the cone adds LOCK_FULL / Targeting.lockTicks(target). */
    public static final int LOCK_FULL = 120;
    private static final int LOST_GRACE = 10; // ticks a lost target keeps its lock (terrain, cone edge)
    private static final int SEARCH_EVERY = 4;
    private static final int CYCLE_INTERVAL = 4; // server: minimum ticks between two next-target requests

    // Proximity fuse of the autocannon rounds
    private static final double FUSE_RADIUS = 3.5;  // blocks from the aircraft's centre, plus half its width
    private static final double BURST_RADIUS = 3.0; // splash radius
    private static final float BURST_DAMAGE = 6.0f;
    private static final int FUSE_ARM_TICKS = 3;    // ~12 blocks: never burst on top of the Hydre
    private static final int MAX_TRACKED_ROUNDS = 64;
    private static final double BURST_VISIBLE_RANGE = 160.0; // rounds fly up to ~94 blocks from the Hydre

    private static final float S = GroundScale.TANK;
    // Model pivots (V2 contract §4, x S): turret (0, 1.3, -0.2), guns (0, 1.8, 0.3) with barrels at x ±0.35 (2.0 long),
    // radar (0, 2.4, -0.9), missile rails (±1.0, 1.9, -0.3)
    private static final float TURRET_Y = S * 1.3f, TURRET_Z = S * -0.2f;
    private static final Vector3f GUNS_FROM_TURRET = new Vector3f(0.0f, S * 0.5f, S * 0.5f);
    private static final Vector3f RAILS_FROM_TURRET = new Vector3f(0.0f, S * 0.6f, S * -0.1f);
    private static final float BARREL_X = S * 0.35f;
    private static final float RADAR_SPEED = 12.0f; // degrees per tick when manned

    private static final EntityDataAccessor<Integer> LOCK_TARGET = SynchedEntityData.defineId(HydreEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOCK_PROGRESS = SynchedEntityData.defineId(HydreEntity.class, EntityDataSerializers.INT);

    /** Radar dish angle (degrees, client and server alike). */
    public float radarAngle, prevRadarAngle;
    private float radarSpeed;
    /** Ticks until the next missile is ready, as seen by clients (started by the launch event). */
    public int samReload;

    private final FlakGun[] guns;
    private final SamLauncher sam;
    private int nextBarrel;

    private record Round(BulletEntity bullet, Player gunner) {}

    // Server only
    private final List<Round> rounds = new ArrayList<>();
    private int lockId = -1, lockProgress, lostTicks;
    private long lastCycle = -1000;

    public HydreEntity(EntityType<? extends HydreEntity> type, Level level) {
        super(type, level);
        // one ammo pool for both barrels (held by the left one): neither runs dry while the other still has rounds
        FlakGun left = new FlakGun(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -3, BARREL_X, null);
        guns = new FlakGun[]{left, new FlakGun(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -4, -BARREL_X, left)};
        sam = new SamLauncher(this, ItemStack.EMPTY, new WeaponMount(new Matrix4f(), false), -5);
        updateMounts();
    }

    @Override
    public Item asItem() {
        return SkyItems.HYDRE.get();
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(LOCK_TARGET, -1);
        entityData.define(LOCK_PROGRESS, 0);
    }

    @Override
    protected float steer(float input, double forwardSpeed) {
        return getProperties().get(VehicleStat.YAW_SPEED) * input; // pivot turn, even when stopped
    }

    @Override
    protected float tiltHalfLength() {
        return S * 1.9f;
    }

    @Override
    protected float tiltHalfWidth() {
        return S * 1.2f;
    }

    @Override
    public float engineLoopPitch() {
        return 0.8f; // lighter hull than the Rhino
    }

    @Override
    protected float turretPivotY() {
        return TURRET_Y;
    }

    @Override
    protected float turretPivotZ() {
        return TURRET_Z;
    }

    @Override
    public float minElevation() {
        return MIN_ELEVATION;
    }

    @Override
    public float maxElevation() {
        return MAX_ELEVATION;
    }

    @Override
    protected float traverseSpeed() {
        return TRAVERSE_SPEED;
    }

    @Override
    protected float elevationSpeed() {
        return ELEVATION_SPEED;
    }


    @Override
    protected float recoilDecay() {
        return 0.6f;
    }

    @Override
    protected void updateMounts() {
        setMount(guns[0], GUNS_FROM_TURRET);
        setMount(guns[1], GUNS_FROM_TURRET);
        setMount(sam, RAILS_FROM_TURRET);
    }

    @Override
    public void tick() {
        super.tick();

        prevRadarAngle = radarAngle;
        boolean manned = getGunner(0) != null && getEnginePower() > 0.01f;
        radarSpeed = Mth.approach(radarSpeed, manned ? RADAR_SPEED : 0.0f, 0.4f);
        radarAngle += radarSpeed;
        if (radarAngle >= 360.0f) {
            radarAngle -= 360.0f;
            prevRadarAngle -= 360.0f;
        }
        if (samReload > 0) {
            samReload--;
        }

        if (!level().isClientSide) {
            updateLock(getGunner(0) instanceof Player p ? p : null);
            fuseRounds();
        }
    }

    // ---- triggers ----

    @Override
    protected void pullTrigger(ServerPlayer gunner, boolean primary) {
        if (primary) {
            FlakGun gun = guns[nextBarrel];
            if (gun.tryFire(aimDirection(gun))) {
                BulletEntity bullet = gun.lastBullet();
                if (bullet != null && rounds.size() < MAX_TRACKED_ROUNDS) {
                    rounds.add(new Round(bullet, gunner));
                }
                level().broadcastEntityEvent(this, nextBarrel == 0 ? EVENT_FLAK_LEFT : EVENT_FLAK_RIGHT);
                nextBarrel ^= 1;
            }
        } else {
            int side = sam.nextSide();
            if (sam.launch(aimDirection(sam), lockedTarget(gunner), gunner)) {
                level().broadcastEntityEvent(this, side > 0 ? EVENT_SAM_LEFT : EVENT_SAM_RIGHT);
            }
        }
    }

    @Override
    public int triggerInterval(boolean primary) {
        return primary ? FlakGun.INTERVAL / 2 : 10;
    }

    @Override
    public boolean triggerReady(boolean primary) {
        return primary || samReload <= 0;
    }

    @Override
    public void handleEntityEvent(byte id) {
        switch (id) {
            case EVENT_FLAK_LEFT, EVENT_FLAK_RIGHT -> {
                recoil = 1.0f;
                FlakGun gun = guns[id == EVENT_FLAK_LEFT ? 0 : 1];
                Vec3 m = muzzle(gun, gun.barrelX(), 0.0f, FlakGun.BARREL_LENGTH + S * 0.1f);
                Vector3f d = aimDirection(gun);
                level().addParticle(ParticleTypes.FLAME, m.x, m.y, m.z, d.x() * 0.15, d.y() * 0.15, d.z() * 0.15);
                level().addParticle(ParticleTypes.SMOKE, m.x, m.y, m.z, d.x() * 0.05, d.y() * 0.05 + 0.01, d.z() * 0.05);
            }
            case EVENT_SAM_LEFT, EVENT_SAM_RIGHT -> {
                samReload = SamLauncher.RELOAD_TICKS;
                float x = id == EVENT_SAM_LEFT ? SamLauncher.RAIL_X : -SamLauncher.RAIL_X;
                Vec3 m = muzzle(sam, x, 0.0f, S * -0.6f);
                Vector3f d = aimDirection(sam);
                for (int i = 0; i < 12; i++) { // back-blast
                    double s = -0.05 - random.nextDouble() * 0.2;
                    level().addParticle(ParticleTypes.CLOUD, m.x, m.y, m.z,
                            d.x() * s + random.nextGaussian() * 0.03, d.y() * s + random.nextGaussian() * 0.03, d.z() * s + random.nextGaussian() * 0.03);
                }
            }
            default -> super.handleEntityEvent(id);
        }
    }

    @Override
    protected void countAmmo() {
        setAmmo(countPowderRounds(FlakGun.COST, guns), countItems(SkyItems.MISSILE.get()));
    }

    // ---- targets ----

    /** Airborne aircraft, players gliding with an elytra and hostile flyers. Rules on who may be shot: {@link Targeting}. */
    public static boolean isAirTarget(Entity e) {
        if (e instanceof AircraftEntity) {
            return !e.onGround();
        }
        if (e instanceof Player player) {
            return player.isFallFlying();
        }
        return e instanceof Enemy && (e instanceof FlyingMob || e instanceof Blaze || e instanceof Vex
                || e instanceof WitherBoss || e instanceof EnderDragon);
    }

    private boolean isLockable(Entity e, Player gunner) {
        return isAirTarget(e) && Targeting.isTargetable(this, e, gunner);
    }

    // ---- radar lock (server) ----

    public int getLockTargetId() {
        return entityData.get(LOCK_TARGET);
    }

    public int getLockProgress() {
        return entityData.get(LOCK_PROGRESS);
    }

    public boolean isLocked() {
        return getLockTargetId() >= 0 && getLockProgress() >= LOCK_FULL;
    }

    private void updateLock(@Nullable Player gunner) {
        if (gunner == null) {
            setLock(-1, 0);
            return;
        }
        Vec3 eye = turretCenter();
        Vec3 aim = new Vec3(aimDirection(sam));
        boolean locked = lockProgress >= LOCK_FULL;
        Entity current = lockId >= 0 ? level().getEntity(lockId) : null;
        double cone = Targeting.LOCK_CONE_DEGREES * (locked ? 2.0 : 1.0);
        if (current != null && tracks(current, gunner, eye, aim, cone, locked ? 1.1 : 1.0)) {
            lostTicks = 0;
            setLock(lockId, Math.min(LOCK_FULL, lockProgress + lockStep(current)));
        } else if (current != null && current.isAlive() && ++lostTicks <= LOST_GRACE) {
            setLock(lockId, lockProgress); // hold for a moment (terrain, cone edge); a lock in progress pauses
        } else {
            lostTicks = 0;
            List<Entity> found = tickCount % SEARCH_EVERY == 0 ? targetsInCone(gunner, eye, aim) : List.of();
            setLock(found.isEmpty() ? -1 : found.get(0).getId(), 0);
        }
    }

    /** Progress per tick in the cone: a full lock takes Targeting.lockTicks (the weapon module's time, x2 when stealthy). */
    private static int lockStep(Entity target) {
        return Math.max(1, Mth.ceil(LOCK_FULL / (float) Math.max(1, Targeting.lockTicks(target))));
    }

    @Override
    public boolean cyclesTargets() {
        return true;
    }

    /**
     * Server (H): moves the radar to the next target in the cone, in the order of {@link #targetsInCone} after the
     * current one. The new target starts a fresh lock. Ignored when nothing else is in the cone, or too often.
     */
    @Override
    protected void cycleTarget(ServerPlayer gunner) {
        long now = level().getGameTime();
        if (now - lastCycle < CYCLE_INTERVAL) {
            return;
        }
        lastCycle = now;
        List<Entity> found = targetsInCone(gunner, turretCenter(), new Vec3(aimDirection(sam)));
        if (found.isEmpty()) {
            return;
        }
        int current = -1;
        for (int i = 0; i < found.size(); i++) {
            if (found.get(i).getId() == lockId) {
                current = i;
                break;
            }
        }
        Entity next = found.get((current + 1) % found.size());
        if (next.getId() != lockId) {
            lostTicks = 0;
            setLock(next.getId(), 0);
        }
    }

    private boolean tracks(Entity e, Player gunner, Vec3 eye, Vec3 aim, double coneDegrees, double rangeFactor) {
        if (!e.isAlive() || !isLockable(e, gunner)) {
            return false;
        }
        Vec3 to = Targeting.center(e).subtract(eye);
        double dist = to.length();
        if (dist < 1.0e-3 || dist > Targeting.LOCK_RANGE * rangeFactor) {
            return false;
        }
        return aim.dot(to) / dist >= Math.cos(Math.toRadians(coneDegrees)) && Targeting.hasLineOfSight(this, e);
    }

    private record Candidate(Entity entity, double score) {}

    /** Lockable targets in the cone and in sight, best first: smallest angle, closer is better. */
    private List<Entity> targetsInCone(Player gunner, Vec3 eye, Vec3 aim) {
        double reach = Targeting.LOCK_RANGE, spread = reach * Math.tan(Math.toRadians(Targeting.LOCK_CONE_DEGREES));
        AABB box = new AABB(eye, eye.add(aim.scale(reach))).inflate(spread);
        double minCos = Math.cos(Math.toRadians(Targeting.LOCK_CONE_DEGREES));
        List<Candidate> candidates = new ArrayList<>();
        for (Entity e : level().getEntities(this, box, e -> isLockable(e, gunner))) {
            Vec3 to = Targeting.center(e).subtract(eye);
            double dist = to.length();
            if (dist < 1.0e-3 || dist > reach) {
                continue;
            }
            double cos = aim.dot(to) / dist;
            if (cos < minCos || !Targeting.hasLineOfSight(this, e)) {
                continue;
            }
            candidates.add(new Candidate(e, Math.toDegrees(Math.acos(Mth.clamp(cos, -1.0, 1.0))) + dist / reach * 3.0));
        }
        candidates.sort(Comparator.comparingDouble(Candidate::score));
        List<Entity> sorted = new ArrayList<>(candidates.size());
        for (Candidate c : candidates) {
            sorted.add(c.entity());
        }
        return sorted;
    }

    private void setLock(int id, int progress) {
        lockId = id;
        lockProgress = id < 0 ? 0 : progress;
        entityData.set(LOCK_TARGET, lockId);
        entityData.set(LOCK_PROGRESS, lockProgress);
    }

    /** Server: the target a missile fired now homes on (null: no full lock, it flies straight). */
    @Nullable
    private Entity lockedTarget(Player gunner) {
        if (lockId < 0 || lockProgress < LOCK_FULL) {
            return null;
        }
        Entity target = level().getEntity(lockId);
        return target != null && target.isAlive() && isLockable(target, gunner) ? target : null;
    }

    // ---- proximity fuse (server) ----

    /** Bursts each armed round whose last move passed close to an air target the gunner may shoot. */
    private void fuseRounds() {
        if (rounds.isEmpty()) {
            return;
        }
        rounds.removeIf(r -> r.bullet().isRemoved());
        if (rounds.isEmpty()) {
            return;
        }
        AABB area = rounds.get(0).bullet().getBoundingBox();
        for (Round r : rounds) {
            area = area.minmax(r.bullet().getBoundingBox());
        }
        List<Entity> targets = level().getEntities(this, area.inflate(FUSE_RADIUS + 4.0), HydreEntity::isAirTarget);
        if (targets.isEmpty()) {
            return;
        }
        for (Iterator<Round> it = rounds.iterator(); it.hasNext(); ) {
            Round round = it.next();
            BulletEntity bullet = round.bullet();
            if (bullet.tickCount < FUSE_ARM_TICKS) {
                continue;
            }
            Vec3 a = new Vec3(bullet.xo, bullet.yo, bullet.zo), b = bullet.position();
            for (Entity target : targets) {
                if (!Targeting.isTargetable(this, target, round.gunner())) {
                    continue;
                }
                Vec3 c = Targeting.center(target);
                Vec3 closest = closestOnSegment(a, b, c);
                double r = FUSE_RADIUS + target.getBbWidth() * 0.5;
                if (closest.distanceToSqr(c) <= r * r) {
                    burst(bullet, closest, round.gunner());
                    it.remove();
                    break;
                }
            }
        }
    }

    private static Vec3 closestOnSegment(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        double k = len2 < 1.0e-9 ? 1.0 : Mth.clamp(p.subtract(a).dot(ab) / len2, 0.0, 1.0);
        return a.add(ab.scale(k));
    }

    /** Small airburst: flash, smoke, splash damage (no blocks broken), same PvP rules as the rounds themselves. */
    private void burst(BulletEntity bullet, Vec3 at, Player gunner) {
        if (level() instanceof ServerLevel server) {
            // forced, so the gunner sees bursts 30-90 blocks away (plain sendParticles stops at 32 blocks)
            FarEffects.particles(server, ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0, 0.0, BURST_VISIBLE_RANGE);
            FarEffects.particles(server, ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 8, 0.5, 0.5, 0.5, 0.02, 0.0, BURST_VISIBLE_RANGE);
            FarEffects.particles(server, ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 6, 0.4, 0.4, 0.4, 0.05, 0.0, BURST_VISIBLE_RANGE);
        }
        // volume 6: sent and heard over 96 blocks (bursts happen 30-90 blocks out); a sharp, high crack
        level().playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.NEUTRAL, 6.0f, 1.6f + random.nextFloat() * 0.3f);
        DamageSource source = damageSources().explosion(bullet, bullet.getOwner());
        AABB box = new AABB(at, at).inflate(BURST_RADIUS);
        for (Entity e : level().getEntities(bullet, box, e -> e.isAlive() && (e instanceof LivingEntity || e instanceof VehicleEntity))) {
            if (e.getRootVehicle() == getRootVehicle() || e.getVehicle() instanceof VehicleEntity || !WeaponRules.mayHarm(gunner, e)) {
                continue; // our own crew and hull; riders take it through their vehicle
            }
            AABB bb = e.getBoundingBox();
            Vec3 nearest = new Vec3(Mth.clamp(at.x, bb.minX, bb.maxX), Mth.clamp(at.y, bb.minY, bb.maxY), Mth.clamp(at.z, bb.minZ, bb.maxZ));
            double d = nearest.distanceTo(at);
            if (d <= BURST_RADIUS) {
                e.hurt(source, BURST_DAMAGE * (float) (1.0 - 0.7 * d / BURST_RADIUS));
            }
        }
        bullet.discard();
    }
}
