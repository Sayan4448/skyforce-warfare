package com.craftostudio.skyforce.space;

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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Shared base of the V5 space-weapon entities (plasma ball, meteor, black hole, mothership, cruise missile, MIRV and its
 * warheads). It only carries the plumbing every one of them needs; the module owners write the behaviour in their
 * subclass (override {@link #tick()} and call {@code super.tick()} first).
 * <ul>
 * <li>owner = a player UUID, resolved through the player list ({@link #getOwner}); null = fail closed (no damage, no block
 * work: use {@link SpaceBlast}, which already enforces it);</li>
 * <li>power level 1-5 (synced to clients through {@link #DATA_POWER}), the target point, the "user may get the cinematic"
 * flag, and an age counter (both sides, saved);</li>
 * <li>never hurt, pushed, picked nor exploded; huge render culling box ({@link #cullRadius()}) and a 512-block render
 * distance, so giant models do not vanish when their centre leaves the screen;</li>
 * <li>a safety lifetime ({@link #maxAge()}): a stuck entity removes itself;</li>
 * <li>NBT editing (spawn eggs, /summon with data) is op-only: owner and power decide who gets blamed and how big it is.</li>
 * </ul>
 * Entities only tick where the server simulates entities: spawn them inside {@code RemoteTargeting.serverRange}, and send
 * far visuals with {@link SpaceVisualMessage} (entity tracking is limited by the server view distance).
 */
public abstract class SpaceEntity extends Entity {
    /** Render distance for the giant visuals (the far visual message reaches the same distance). */
    public static final double RENDER_RANGE = 512.0;
    protected static final EntityDataAccessor<Integer> DATA_POWER =
            SynchedEntityData.defineId(SpaceEntity.class, EntityDataSerializers.INT);

    /** Ticks since spawn (both sides; saved on the server). */
    protected int age;
    @Nullable protected UUID ownerId;
    /** Aimed point (block hit) or, for the cruise missile, the launch direction end point. */
    protected Vec3 target = Vec3.ZERO;
    /** The user is outside the blast zone: he may get the cinematic (his client config still decides). */
    protected boolean cinematic;

    protected SpaceEntity(EntityType<? extends SpaceEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Sets the shared fields before {@code level.addFreshEntity(entity)}. Returns the entity. */
    public <T extends SpaceEntity> T setup(Vec3 pos, @Nullable ServerPlayer owner, int power, Vec3 target, boolean cinematic) {
        setPos(pos.x, pos.y, pos.z);
        this.ownerId = owner == null ? null : owner.getUUID();
        setPower(power);
        this.target = target;
        this.cinematic = cinematic;
        @SuppressWarnings("unchecked") T self = (T) this;
        return self;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_POWER, SpaceRemoteItem.DEFAULT_POWER);
    }

    public int getPower() {
        return entityData.get(DATA_POWER);
    }

    public void setPower(int power) {
        entityData.set(DATA_POWER, Mth.clamp(power, SpaceRemoteItem.MIN_POWER, SpaceRemoteItem.MAX_POWER));
    }

    public int getAge() {
        return age;
    }

    public Vec3 getTarget() {
        return target;
    }

    @Nullable
    public UUID getOwnerId() {
        return ownerId;
    }

    /** True if {@code player} launched it. */
    public boolean isOwnedBy(@Nullable Entity player) {
        return player != null && ownerId != null && ownerId.equals(player.getUUID());
    }

    public boolean cinematicAllowed() {
        return cinematic;
    }

    /** Online owner, or null (offline, unknown): everything that hurts or breaks then fails closed. Server only. */
    @Nullable
    public ServerPlayer getOwner(ServerLevel level) {
        return ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
    }

    /** Half-size of the visual (model, trails, disk...) in blocks, for render culling. */
    protected abstract float cullRadius();

    /** Safety lifetime in ticks: the entity removes itself after that (server). */
    protected int maxAge() {
        return 20 * 60 * 5;
    }

    @Override
    public void tick() {
        super.tick();
        age++;
        if (!level().isClientSide && age > maxAge()) discard();
    }

    // ---- plumbing ------------------------------------------------------------------------------

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(Math.max(1.0f, cullRadius()));
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        return distanceSq < RENDER_RANGE * RENDER_RANGE;
    }

    @Override
    public boolean onlyOpCanSetNbt() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean ignoreExplosion() {
        return true; // also keeps it out of SpaceBlast damage and push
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
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = Math.max(0, tag.getInt("Age"));
        setPower(tag.contains("Power") ? tag.getInt("Power") : SpaceRemoteItem.DEFAULT_POWER);
        ownerId = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        target = new Vec3(tag.getDouble("TargetX"), tag.getDouble("TargetY"), tag.getDouble("TargetZ"));
        cinematic = tag.getBoolean("Cinematic");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Age", age);
        tag.putInt("Power", getPower());
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putDouble("TargetX", target.x);
        tag.putDouble("TargetY", target.y);
        tag.putDouble("TargetZ", target.z);
        tag.putBoolean("Cinematic", cinematic);
    }
}
