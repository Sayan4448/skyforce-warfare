package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.util.FarEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * What a special bomb does after impact: one entity per bomb, holding its {@link BombType} (synced), its age and its
 * owner. The server runs the type's {@link BombBehavior} (damage, block work, lingering zone) and sends the
 * {@link BombVisualMessage} that clients draw from (far beyond entity tracking); the entity itself has no model.
 * <p>
 * Safety (same as the orbital strike): the owner is an online player resolved by UUID each tick; one explosion-start
 * veto for the whole bomb, asked at impact; no owner or a veto = visuals only ("disarmed", saved).
 */
public class BombEffectEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_TYPE = SynchedEntityData.defineId(BombEffectEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_RADIUS = SynchedEntityData.defineId(BombEffectEntity.class, EntityDataSerializers.FLOAT);
    /** Safety cap: nothing lingers longer than this, whatever happens to its block work. */
    private static final int MAX_AGE = 20 * 60 * 3;
    private static final int VISUAL_REFRESH = 40;

    private int age;
    @Nullable private UUID ownerId;
    private boolean disarmed;
    @Nullable private Explosion explosion;
    /** Direction the bomb was falling (bunker buster drill), unit. */
    private Vec3 direction = new Vec3(0.0, -1.0, 0.0);
    /** Second phase (deep blast, implosion...): age it started, -1 before; and where. */
    private int phaseStart = -1;
    private Vec3 phasePos = Vec3.ZERO;
    @Nullable private BombBehavior behavior;

    public BombEffectEntity(EntityType<? extends BombEffectEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /**
     * Server: starts the effect of a bomb at {@code pos}.
     * @param velocity the bomb's last velocity (bunker buster drill direction)
     * @param cause the bomb (unused for now, kept for kill credit extensions)
     */
    public static BombEffectEntity spawn(ServerLevel level, Vec3 pos, BombType type, @Nullable ServerPlayer owner, Vec3 velocity,
                                         @Nullable Entity cause) {
        BombEffectEntity fx = new BombEffectEntity(SkyEntities.BOMB_EFFECT.get(), level);
        fx.setPos(pos.x, pos.y, pos.z);
        fx.entityData.set(DATA_TYPE, type.ordinal());
        fx.entityData.set(DATA_RADIUS, SkyConfig.scaled(type == BombType.NUKE ? nukeRadius() : type.radius())); // V5: explosionScale
        if (owner != null) fx.ownerId = owner.getUUID();
        if (velocity.lengthSqr() > 1.0e-6) fx.direction = velocity.normalize();
        fx.phasePos = pos;
        level.addFreshEntity(fx);
        return fx;
    }

    private static float nukeRadius() {
        try {
            return SkyConfig.NUKE_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            return BombType.NUKE.radius();
        }
    }

    /** Owner/radius NBT decides who gets blamed and how big it blows: only ops may set it (spawn eggs, item NBT). */
    @Override
    public boolean onlyOpCanSetNbt() {
        return true;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(DATA_TYPE, 0);
        entityData.define(DATA_RADIUS, 10.0f);
    }

    public BombType getBombType() {
        BombType type = BombType.byOrdinal(entityData.get(DATA_TYPE));
        return type != null ? type : BombType.NUKE;
    }

    public float getRadius() {
        return entityData.get(DATA_RADIUS);
    }

    public int getAge() {
        return age;
    }

    boolean isDisarmed() {
        return disarmed;
    }

    Vec3 direction() {
        return direction;
    }

    private BombBehavior behavior() {
        if (behavior == null) behavior = BombBehavior.create(this);
        return behavior;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            age++;
            return;
        }
        ServerLevel level = (ServerLevel) level();
        ServerPlayer owner = ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
        BombBehavior b = behavior();
        if (age == 0 || age % VISUAL_REFRESH == 0) sendVisual(level);
        b.tick(level, owner, age);
        age++;
        if (b.finished(age) || age > MAX_AGE) discard();
    }

    // ---- helpers for the behaviours -----------------------------------------------------------

    /**
     * The bomb's explosion once it may act, else null. Asked once (at the first call, i.e. impact): no online owner or
     * a protection veto disarms the bomb for good. Later calls also fail closed when the owner went offline.
     */
    @Nullable
    Explosion armed(ServerLevel level, @Nullable ServerPlayer owner) {
        if (disarmed) return null;
        if (owner == null) {
            disarmed = true;
            explosion = null;
            return null;
        }
        if (explosion == null) {
            // KEEP when the config forbids block damage, so mods that only guard terrain can still allow the damage.
            Explosion.BlockInteraction blocks = BombRules.blocksAllowed() ? Explosion.BlockInteraction.DESTROY : Explosion.BlockInteraction.KEEP;
            Explosion candidate = new Explosion(level, this, getX(), getY(), getZ(), getRadius(), false, blocks);
            if (ForgeEventFactory.onExplosionStart(level, candidate)) {
                disarmed = true;
                return null;
            }
            explosion = candidate;
        }
        return explosion;
    }

    /** Starts the second phase (deep blast, implosion) at {@code pos} and tells the clients. */
    void startPhase(ServerLevel level, Vec3 pos) {
        if (phaseStart >= 0) return;
        phaseStart = age;
        phasePos = pos;
        sendVisual(level);
    }

    boolean inPhase() {
        return phaseStart >= 0;
    }

    int phaseAge() {
        return phaseStart < 0 ? -1 : age - phaseStart;
    }

    private void sendVisual(ServerLevel level) {
        int flags = behavior().visualFlags();
        new BombVisualMessage(getId(), getBombType(), position(), getRadius(), age, flags, phaseAge(), phasePos).broadcast(level);
    }

    /** A sound at the effect: normal for players near, a fixed-range copy for those up to {@code farRange} blocks. */
    void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch, double farRange) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
        double near = 16.0 * Math.max(1.0f, volume);
        if (farRange > near) {
            FarEffects.sound(level, FarEffects.fixedRange(sound.getLocation(), (float) farRange), SoundSource.BLOCKS,
                    at.x, at.y, at.z, volume, pitch, near, farRange);
        }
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
    public boolean isPickable() {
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
        return false; // no model: clients draw the effect from BombVisualMessage
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        BombType type = BombType.byOrdinal(tag.getInt("Type"));
        entityData.set(DATA_TYPE, (type != null ? type : BombType.SMOKE).ordinal());
        entityData.set(DATA_RADIUS, tag.contains("Radius") ? Math.max(1.0f, Math.min(128.0f, tag.getFloat("Radius"))) : 10.0f);
        age = Math.max(0, tag.getInt("Age"));
        ownerId = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        disarmed = tag.getBoolean("Disarmed");
        if (tag.contains("DirY")) {
            Vec3 d = new Vec3(tag.getDouble("DirX"), tag.getDouble("DirY"), tag.getDouble("DirZ"));
            if (d.lengthSqr() > 1.0e-6) direction = d.normalize();
        }
        phaseStart = tag.contains("PhaseStart") ? tag.getInt("PhaseStart") : -1;
        phasePos = tag.contains("PhaseY") ? new Vec3(tag.getDouble("PhaseX"), tag.getDouble("PhaseY"), tag.getDouble("PhaseZ")) : position();
        behavior = null;
        behavior().load(tag);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Type", getBombType().ordinal());
        tag.putFloat("Radius", getRadius());
        tag.putInt("Age", age);
        if (ownerId != null) tag.putUUID("Owner", ownerId);
        tag.putBoolean("Disarmed", disarmed);
        tag.putDouble("DirX", direction.x);
        tag.putDouble("DirY", direction.y);
        tag.putDouble("DirZ", direction.z);
        tag.putInt("PhaseStart", phaseStart);
        tag.putDouble("PhaseX", phasePos.x);
        tag.putDouble("PhaseY", phasePos.y);
        tag.putDouble("PhaseZ", phasePos.z);
        behavior().save(tag);
    }
}
