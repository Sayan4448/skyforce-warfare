package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceEntity;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.WormholeEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * Shared base of the invasion aliens (tripod walker, drone saucer). Server-side brain is a tiny script, no vanilla goals:
 * come out of the wormhole ({@link #home}), fight around the invasion centre ({@link #center}) for {@link #fightTicks},
 * then go back to {@link #home} (an exit wormhole opens there) and vanish.
 * <p>Rules: the owner is resolved through the player list; no online owner = every shot is cosmetic (fail closed). Every
 * hit goes through {@link SpaceBlast} ({@code start} for craters, {@code veto} + {@code targets} + {@code mayAffect} +
 * {@code hurt} for direct shots). Target scans are throttled (every {@link #SCAN_TICKS}, staggered by id).
 * No looping sound is used (ambient and shot sounds are one-shots), so nothing lingers after removal.
 */
public abstract class AlienEntity extends Monster {
    public static final int MODE_PRECISE = 0, MODE_WIDE = 1;
    /** V9, remote only: right click orders the squad already out ({@link #order}); never an invasion mode. */
    public static final int MODE_CONTROL = 2;
    /** How long an ordered squad keeps firing at an ordered point with no foe around. */
    private static final int ORDER_TICKS = 20 * 10;
    /** Flags: the owner may get the cinematic, wide mode, leaving. */
    public static final int FLAG_CINEMATIC = 1, FLAG_WIDE = 2, FLAG_LEAVING = 4;
    protected static final int SCAN_TICKS = 20;
    /** Leaving longer than this: gone anyway (stuck, or home out of reach). */
    private static final int LEAVE_TIMEOUT = 20 * 25;
    /** Hard cap on the whole visit (a lost alien removes itself). */
    private static final int MAX_AGE = 20 * 60 * 4;

    private static final EntityDataAccessor<Byte> DATA_FLAGS = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Integer> DATA_POWER = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.INT);
    /** Aim point of the current shot (heat ray / plasma bolt) and the game time it started (client visuals). */
    private static final EntityDataAccessor<Float> DATA_AIM_X = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_AIM_Y = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_AIM_Z = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_SHOT_TIME = SynchedEntityData.defineId(AlienEntity.class, EntityDataSerializers.INT);

    protected int visitAge;
    protected Vec3 home = Vec3.ZERO, center = Vec3.ZERO;
    protected int fightTicks = 20 * 50;
    protected int slot;
    private int leaveAge = -1;
    private boolean initialized, exitChecked;
    @Nullable protected LivingEntity foe;
    @Nullable private Explosion shotVeto;
    /** V9 Control mode: the entity it was sent onto, or the point to fire at (until {@link #orderUntil}). Not saved. */
    @Nullable private LivingEntity orderFoe;
    @Nullable protected Vec3 orderPoint;
    private int orderUntil;

    protected AlienEntity(EntityType<? extends AlienEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Call before {@code addFreshEntity}. {@code slot} spreads a squad (formation angle, timing). */
    public AlienEntity init(Vec3 home, Vec3 center, @Nullable UUID owner, int power, int mode, boolean cinematic,
                            int fightTicks, int slot) {
        initialized = true;
        this.home = home;
        this.center = center;
        this.fightTicks = Math.max(20, fightTicks);
        this.slot = slot;
        entityData.set(DATA_OWNER, Optional.ofNullable(owner));
        entityData.set(DATA_POWER, SpaceRemoteItem.clampPower(power));
        setFlag(FLAG_WIDE, mode == MODE_WIDE);
        setFlag(FLAG_CINEMATIC, cinematic);
        setPersistenceRequired();
        return this;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_FLAGS, (byte) 0);
        entityData.define(DATA_OWNER, Optional.empty());
        entityData.define(DATA_POWER, SpaceRemoteItem.DEFAULT_POWER);
        entityData.define(DATA_AIM_X, 0f);
        entityData.define(DATA_AIM_Y, 0f);
        entityData.define(DATA_AIM_Z, 0f);
        entityData.define(DATA_SHOT_TIME, Integer.MIN_VALUE / 2);
    }

    /**
     * V9 Control mode (server; the caller checked the owner, the range and that {@code point} ticks): the fighting area
     * moves to {@code point}; with a {@code target} the squad follows and attacks it for as long as it is a valid foe
     * (owner, PvP and protection gates unchanged), else it fires at the point for a while.
     */
    public void order(Vec3 point, @Nullable LivingEntity target) {
        center = point;
        orderFoe = target;
        orderPoint = target == null ? point : null;
        orderUntil = visitAge + ORDER_TICKS;
        foe = null; // rescanned around the new centre
    }

    // ---- synced state ----------------------------------------------------------------------------

    public boolean hasFlag(int flag) {
        return (entityData.get(DATA_FLAGS) & flag) != 0;
    }

    protected void setFlag(int flag, boolean on) {
        int f = entityData.get(DATA_FLAGS);
        entityData.set(DATA_FLAGS, (byte) (on ? f | flag : f & ~flag));
    }

    public boolean wide() {
        return hasFlag(FLAG_WIDE);
    }

    public boolean leaving() {
        return hasFlag(FLAG_LEAVING);
    }

    public int power() {
        return entityData.get(DATA_POWER);
    }

    @Nullable
    public UUID ownerId() {
        return entityData.get(DATA_OWNER).orElse(null);
    }

    public Vec3 aim() {
        return new Vec3(entityData.get(DATA_AIM_X), entityData.get(DATA_AIM_Y), entityData.get(DATA_AIM_Z));
    }

    protected void setAim(Vec3 p) {
        entityData.set(DATA_AIM_X, (float) p.x);
        entityData.set(DATA_AIM_Y, (float) p.y);
        entityData.set(DATA_AIM_Z, (float) p.z);
    }

    /** Game time the current shot started (both sides; the visuals derive their phase from it). */
    public int shotTime() {
        return entityData.get(DATA_SHOT_TIME);
    }

    protected void markShot() {
        entityData.set(DATA_SHOT_TIME, (int) level().getGameTime());
    }

    /** Cancels the current shot visuals on both sides. */
    protected void clearShot() {
        entityData.set(DATA_SHOT_TIME, Integer.MIN_VALUE / 2);
    }

    /** Ticks since the current shot started (both sides). */
    public float shotAge(float partialTick) {
        return (int) level().getGameTime() - shotTime() + partialTick;
    }

    @Nullable
    protected ServerPlayer owner(ServerLevel level) {
        UUID id = ownerId();
        return id == null ? null : level.getServer().getPlayerList().getPlayer(id);
    }

    // ---- tick ------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        setDeltaMovement(Vec3.ZERO); // pushes and knockback never move it: the script does
        if (!(level() instanceof ServerLevel level) || isRemoved() || !isAlive()) return;
        if (!initialized) { // /summon or spawn egg: no owner, invades where it stands (cosmetic)
            initialized = true;
            home = position();
            center = position();
        }
        visitAge++;
        if (visitAge > MAX_AGE) {
            discard();
            return;
        }
        if (!leaving() && visitAge >= fightTicks) {
            setFlag(FLAG_LEAVING, true);
            leaveAge = 0;
            foe = null;
        }
        if (leaving()) {
            leaveAge++;
            if (!exitChecked) {
                exitChecked = true;
                openExit(level);
            }
            if (leaveTick(level) || leaveAge > LEAVE_TIMEOUT) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, getX(), getY() + getBbHeight() * 0.5, getZ(),
                        30, getBbWidth(), getBbHeight() * 0.4, getBbWidth(), 0.4);
                discard();
            }
            return;
        }
        if (orderFoe != null) {
            // same level only: a player keeps his entity across dimensions, his position there means nothing here
            if (orderFoe.level() == level && entityTicking(orderFoe.position())) {
                center = orderFoe.position(); // the leash follows the ordered target
                if (isFoe(owner(level), orderFoe)) foe = orderFoe;
                else orderFoe = foe = null;
            } else orderFoe = foe = null;
        }
        if (visitAge > orderUntil) orderPoint = null;
        if (orderFoe == null && ((tickCount + getId()) % SCAN_TICKS == 0 || (foe != null && !foe.isAlive()))) foe = scan(level);
        fightTick(level);
    }

    /** One fighting tick (server). */
    protected abstract void fightTick(ServerLevel level);

    /** One leaving tick (server); true when it reached the exit. */
    protected abstract boolean leaveTick(ServerLevel level);

    /** Scan radius for foes. */
    protected abstract double scanRadius();

    /** Opens the exit wormhole at home, unless one is already there (the first alien of the squad to leave opens it). */
    private void openExit(ServerLevel level) {
        Vec3 gate = new Vec3(home.x, groundY(home.x, home.z) + 7.0, home.z); // same height as the way in
        if (!level.getEntitiesOfClass(WormholeEntity.class, new AABB(gate, gate).inflate(16.0)).isEmpty()) return;
        WormholeEntity hole = SkyEntities.WORMHOLE.get().create(level);
        if (hole == null) return;
        hole.setup(gate, owner(level), power(), center, false);
        hole.setYRot(yawTo(gate, center));
        level.addFreshEntity(hole);
    }

    /** Nearest foe in reach: alive living thing, not an alien, not the owner, PvP-allowed; null when none. */
    @Nullable
    protected LivingEntity scan(ServerLevel level) {
        ServerPlayer owner = owner(level);
        double r = scanRadius();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r, r * 0.5, r))) {
            if (!isFoe(owner, e)) continue;
            double d = e.distanceToSqr(this);
            if (d < bestD) {
                best = e;
                bestD = d;
            }
        }
        return best;
    }

    /** Valid target: alive, not an alien, not the owner, PvP-allowed, inside the leash. */
    protected boolean isFoe(@Nullable ServerPlayer owner, LivingEntity e) {
        if (!e.isAlive() || e instanceof AlienEntity || e instanceof ArmorStand || !SpaceBlast.isTarget(e)) return false;
        if (owner != null && (e == owner || !SpaceBlast.mayAffect(owner, e))) return false;
        // leash: never chase far away from the invaded area
        return horizontalDist(e.position(), center) < areaLeash();
    }

    /** How far from the centre the squad fights. */
    protected double areaLeash() {
        return AlienInvasionRemoteItem.areaRadius(power()) + 16.0;
    }

    /** First block hit from {@code from} toward {@code to} (or {@code to} when clear). */
    protected Vec3 clip(Vec3 from, Vec3 to) {
        HitResult hit = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
    }

    /**
     * A direct shot of {@code amount} (power-scaled by the caller) on everything within {@code radius} of {@code at}:
     * one protection veto per shot, then the shared target filter and PvP gate. No owner online = nothing is hurt.
     */
    protected void directHit(ServerLevel level, Vec3 at, float radius, float amount, boolean fire) {
        ServerPlayer owner = owner(level);
        if (owner == null) return;
        shotVeto = SpaceBlast.veto(level, this, at, radius, false, fire);
        if (shotVeto == null) return;
        for (Entity e : SpaceBlast.targets(level, shotVeto, at, radius, e -> !(e instanceof AlienEntity))) {
            if (!SpaceBlast.mayAffect(owner, e)) continue;
            if (SpaceBlast.hurt(level, fire ? SpaceBlast.Kind.FIRE : SpaceBlast.Kind.BLAST, this, e, owner, amount) && fire) {
                e.setSecondsOnFire(3);
            }
        }
        shotVeto = null;
    }

    /** Ground surface y under (x, z). */
    protected double groundY(double x, double z) {
        // never load a chunk for it (V9: an order can leave the centre in chunks that unloaded since)
        if (!level().hasChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4)) return getY();
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }

    /** Turns the body toward a point, at most {@code maxStep} degrees this tick. */
    protected void turnToward(Vec3 p, float maxStep) {
        float want = yawTo(position(), p);
        float yaw = Mth.approachDegrees(getYRot(), want, maxStep);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    public static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(-(to.x - from.x), to.z - from.z) * Mth.RAD_TO_DEG);
    }

    protected static double horizontalDist(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    protected boolean entityTicking(Vec3 p) {
        return level() instanceof ServerLevel s && s.isPositionEntityTicking(BlockPos.containing(p));
    }

    // ---- plumbing ----------------------------------------------------------------------------------

    /** Its own squad's shots never hurt it (they hit through SpaceBlast with an alien as the direct entity). */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getDirectEntity() instanceof AlienEntity) return false;
        return super.hurt(source, amount);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean onlyOpCanSetNbt() {
        return true; // owner and power decide who gets blamed and how big it is
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        return distanceSq < SpaceEntity.RENDER_RANGE * SpaceEntity.RENDER_RANGE;
    }

    @Override
    public boolean shouldDropExperience() {
        return false;
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        initialized = tag.getBoolean("AlienInit");
        visitAge = tag.getInt("VisitAge");
        leaveAge = tag.getInt("LeaveAge");
        fightTicks = Math.max(20, tag.getInt("FightTicks"));
        slot = tag.getInt("Slot");
        home = new Vec3(tag.getDouble("HomeX"), tag.getDouble("HomeY"), tag.getDouble("HomeZ"));
        center = new Vec3(tag.getDouble("CenterX"), tag.getDouble("CenterY"), tag.getDouble("CenterZ"));
        entityData.set(DATA_OWNER, Optional.ofNullable(tag.hasUUID("Owner") ? tag.getUUID("Owner") : null));
        entityData.set(DATA_POWER, SpaceRemoteItem.clampPower(tag.contains("Power") ? tag.getInt("Power") : SpaceRemoteItem.DEFAULT_POWER));
        entityData.set(DATA_FLAGS, tag.getByte("AlienFlags"));
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("AlienInit", initialized);
        tag.putInt("VisitAge", visitAge);
        tag.putInt("LeaveAge", leaveAge);
        tag.putInt("FightTicks", fightTicks);
        tag.putInt("Slot", slot);
        tag.putDouble("HomeX", home.x);
        tag.putDouble("HomeY", home.y);
        tag.putDouble("HomeZ", home.z);
        tag.putDouble("CenterX", center.x);
        tag.putDouble("CenterY", center.y);
        tag.putDouble("CenterZ", center.z);
        UUID id = ownerId();
        if (id != null) tag.putUUID("Owner", id);
        tag.putInt("Power", power());
        tag.putByte("AlienFlags", entityData.get(DATA_FLAGS));
    }
}
