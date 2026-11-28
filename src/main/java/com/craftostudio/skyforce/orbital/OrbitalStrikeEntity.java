package com.craftostudio.skyforce.orbital;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Clearable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Orbital strike: charge rings -> beam -> dome -> fade (timings in {@link OrbitalTimeline}).
 * The server owns damage, block destruction and sounds; clients only receive the age and radius
 * and draw everything from them (renderer and particles live in orbital.client).
 */
public class OrbitalStrikeEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_AGE = SynchedEntityData.defineId(OrbitalStrikeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(OrbitalStrikeEntity.class, EntityDataSerializers.FLOAT);
    private static final float BEAM_DAMAGE = 20f;
    private static final float DOME_DAMAGE = 100_000f;
    private static final int MIN_RADIUS = 4, MAX_RADIUS = 64;

    /** Ticks since spawn. Authoritative on the server; on clients a local counter re-synced from DATA_AGE. */
    private int age;
    @Nullable private UUID ownerId;
    @Nullable private Entity cachedOwner;
    private final SphereShellCursor breaker = new SphereShellCursor();
    private boolean breakDone;

    public OrbitalStrikeEntity(EntityType<? extends OrbitalStrikeEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Spawns a strike at {@code pos} (server side). The radius comes from the server config. */
    public static OrbitalStrikeEntity spawn(ServerLevel level, Vec3 pos, @Nullable Entity owner) {
        OrbitalStrikeEntity strike = new OrbitalStrikeEntity(SkyEntities.ORBITAL_STRIKE.get(), level);
        strike.setPos(pos.x, pos.y, pos.z);
        strike.setRadius(SkyConfig.ORBITAL_RADIUS.get());
        if (owner != null) {
            strike.ownerId = owner.getUUID();
            strike.cachedOwner = owner;
        }
        level.addFreshEntity(strike);
        return strike;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_AGE, 0);
        entityData.define(DATA_RADIUS, 22f);
    }

    public float getRadius() {
        return entityData.get(DATA_RADIUS);
    }

    private void setRadius(float radius) {
        entityData.set(DATA_RADIUS, (float) Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius)));
    }

    /** Smooth age for rendering ({@code partialTick} in 0..1). */
    public float getRenderAge(float partialTick) {
        return age + partialTick;
    }

    public int getAge() {
        return age;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        // Keep the local counter (smooth) unless it drifted, e.g. when this client started tracking mid-strike.
        if (DATA_AGE.equals(key) && level().isClientSide && Math.abs(entityData.get(DATA_AGE) - age) > 2) {
            age = entityData.get(DATA_AGE);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            age++;
            return;
        }
        ServerLevel level = (ServerLevel) level();
        Vec3 c = position();
        float radius = getRadius();

        if (age == 0) sound(level, SkySounds.ORBITAL_CHARGE.get(), c.add(0, 20, 0), 8f, 1f);
        if (age == OrbitalTimeline.CHARGE_END) sound(level, SkySounds.ORBITAL_BEAM.get(), c, 10f, 1f);
        if (age == OrbitalTimeline.BEAM_END) {
            sound(level, SkySounds.ORBITAL_DOME.get(), c, 16f, 1f);
            sound(level, SoundEvents.GENERIC_EXPLODE, c, 8f, 0.5f);
        }

        if (age >= OrbitalTimeline.BEAM_LAND && age < OrbitalTimeline.BEAM_END && (age - OrbitalTimeline.BEAM_LAND) % 5 == 0) {
            damageBeam(level, c);
        }
        if (age >= OrbitalTimeline.BEAM_END && age <= OrbitalTimeline.DOME_END + 4) {
            // +1: the front a client sees at the end of this tick
            damageDome(level, c, OrbitalTimeline.domeRadius(age + 1, radius) + 0.5f);
        }
        breakBlocks(level, OrbitalTimeline.breakFront(age, radius), (int) Math.ceil(radius));

        age++;
        entityData.set(DATA_AGE, age);
        if ((age >= OrbitalTimeline.FADE_END && breakDone) || age > OrbitalTimeline.MAX_AGE) discard();
    }

    private static void sound(ServerLevel level, SoundEvent sound, Vec3 at, float volume, float pitch) {
        // volume > 1 widens the broadcast range (16 * volume blocks)
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private DamageSource damageSource() {
        return damageSources().explosion(this, getOwner());
    }

    @Nullable
    private Entity getOwner() {
        if (ownerId == null || !(level() instanceof ServerLevel level)) return null;
        if (cachedOwner == null || cachedOwner.isRemoved()) cachedOwner = level.getEntity(ownerId);
        return cachedOwner;
    }

    /** Heavy periodic damage inside the vertical beam column, up to the sky (catches aircraft too). */
    private void damageBeam(ServerLevel level, Vec3 c) {
        float r = OrbitalTimeline.BEAM_RADIUS;
        AABB box = new AABB(c.x - r, c.y - 4, c.z - r, c.x + r, c.y + OrbitalTimeline.BEAM_TOP, c.z + r);
        DamageSource source = damageSource();
        for (Entity e : level.getEntities(this, box, OrbitalStrikeEntity::isTarget)) {
            double dx = e.getX() - c.x, dz = e.getZ() - c.z, rr = r + e.getBbWidth() / 2;
            if (dx * dx + dz * dz > rr * rr) continue;
            e.hurt(source, BEAM_DAMAGE);
            if (e instanceof LivingEntity) e.setSecondsOnFire(6);
        }
    }

    /** Kills everything touching the dome (IA vehicles break through their own hurt(), with drops per IA config). */
    private void damageDome(ServerLevel level, Vec3 c, float r) {
        DamageSource source = damageSource();
        for (Entity e : level.getEntities(this, new AABB(c, c).inflate(r), OrbitalStrikeEntity::isTarget)) {
            if (distSqToBox(c, e.getBoundingBox()) > r * r) continue;
            e.hurt(source, DOME_DAMAGE);
        }
    }

    /** Dropped items and XP survive, so loot of killed players and mobs can be recovered. */
    private static boolean isTarget(Entity e) {
        return e.isAlive() && !(e instanceof OrbitalStrikeEntity) && !(e instanceof ItemEntity) && !(e instanceof ExperienceOrb);
    }

    private static double distSqToBox(Vec3 p, AABB b) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    /** Destroys blocks shell by shell from the centre, never past {@code front}, within the per-tick budget. */
    private void breakBlocks(ServerLevel level, float front, int shells) {
        if (breakDone || front < 0) return;
        if (!SkyConfig.ORBITAL_BREAK_BLOCKS.get()) {
            breakDone = true;
            return;
        }
        int maxShell = Math.min(shells, (int) Math.ceil(front));
        BlockPos center = BlockPos.containing(position());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Player owner = getOwner() instanceof Player p ? p : null;
        BlockState air = Blocks.AIR.defaultBlockState();
        breaker.advance(maxShell, SkyConfig.ORBITAL_MAX_BLOCKS_PER_TICK.get(), (dx, dy, dz, shell) -> {
            pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
            if (!level.isLoaded(pos)) return; // also false outside the build height; never force-load chunks
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.getDestroySpeed(level, pos) < 0) return; // unbreakable: bedrock, barriers...
            if (!level.getWorldBorder().isWithinBounds(pos) || (owner != null && !level.mayInteract(owner, pos))) return;
            if (state.hasBlockEntity()) Clearable.tryClear(level.getBlockEntity(pos)); // no container drops: no dupes
            // Inner shells skip neighbour updates (their neighbours vanish too); the rim updates normally so fluids flow and sand falls.
            int flags = shell >= shells - 2 ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
            level.setBlock(pos, air, flags);
        });
        if (breaker.shell >= shells) breakDone = true;
    }

    // ---- entity plumbing ---------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean ignoreExplosion() {
        return true;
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
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        return true; // the beam is 150 blocks tall: visible as long as the entity is tracked
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = Math.max(0, tag.getInt("Age"));
        entityData.set(DATA_AGE, age);
        setRadius(tag.contains("Radius") ? tag.getFloat("Radius") : 22f);
        ownerId = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        breaker.shell = Math.max(0, tag.getInt("BreakShell"));
        breaker.column = Math.max(0, tag.getInt("BreakColumn"));
        breakDone = tag.getBoolean("BreakDone");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Age", age);
        tag.putFloat("Radius", getRadius());
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putInt("BreakShell", breaker.shell);
        tag.putInt("BreakColumn", breaker.column);
        tag.putBoolean("BreakDone", breakDone);
    }
}
