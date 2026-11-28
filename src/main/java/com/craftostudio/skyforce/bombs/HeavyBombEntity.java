package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.weapon.FallingOrdnance;
import com.craftostudio.skyforce.weapon.WeaponRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A falling special bomb (keeps the bomber's speed, nose along the velocity, whistles while it falls). Its synced
 * {@link BombType} picks the model and, at the first contact, the {@link BombEffectEntity} that does the work.
 * Extends {@link FallingOrdnance}, so {@link WeaponRules} applies the gunner's PvP rules to its direct hits.
 */
public class HeavyBombEntity extends FallingOrdnance {
    private static final EntityDataAccessor<Integer> TYPE = SynchedEntityData.defineId(HeavyBombEntity.class, EntityDataSerializers.INT);

    public HeavyBombEntity(EntityType<? extends HeavyBombEntity> type, Level level) {
        super(type, level);
    }

    /**
     * Shared API (bomb racks, the airstrike plane): spawns a falling bomb. Owner = player responsible (his PvP rules,
     * protections and kill credit apply); a creative owner is only remembered as the gunner, like every skyforce store.
     */
    public static HeavyBombEntity drop(ServerLevel level, Vec3 pos, Vec3 velocity, BombType type, @Nullable ServerPlayer owner) {
        HeavyBombEntity bomb = new HeavyBombEntity(SkyEntities.HEAVY_BOMB.get(), level);
        bomb.setBombType(type);
        bomb.setPos(pos.x, pos.y, pos.z);
        bomb.setDeltaMovement(velocity);
        if (owner != null) WeaponRules.bindPlayer(bomb, owner);
        level.addFreshEntity(bomb);
        return bomb;
    }

    /** Owner/type NBT decides who gets blamed and how big it blows: only ops may set it (spawn eggs, item NBT). */
    @Override
    public boolean onlyOpCanSetNbt() {
        return true;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(TYPE, 0);
    }

    public void setBombType(BombType type) {
        entityData.set(TYPE, type.ordinal());
    }

    public BombType getBombType() {
        BombType type = BombType.byOrdinal(entityData.get(TYPE));
        return type != null ? type : BombType.NUKE;
    }

    @Override
    protected int maxAge() {
        return 1200;
    }

    @Override
    protected float whistleVolume() {
        return getBombType() == BombType.NUKE ? 8.0f : 5.0f;
    }

    @Override
    protected float whistlePitch() {
        return (getBombType() == BombType.NUKE ? 0.7f : 0.9f) + random.nextFloat() * 0.1f;
    }

    @Override
    protected void clientTick() {
        boolean nuke = getBombType() == BombType.NUKE;
        level().addParticle(ParticleTypes.SMOKE, getX(), getY() + 0.3, getZ(), 0.0, 0.0, 0.0);
        if (nuke && tickCount % 2 == 0) {
            level().addParticle(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.4, getZ(), 0.0, 0.02, 0.0);
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    /** Server: the effect starts where the bomb hit, owned by its gunner (online), else its projectile owner. */
    @Override
    protected void detonate(HitResult result) {
        if (level() instanceof ServerLevel server) {
            ServerPlayer owner = WeaponRules.gunner(this);
            if (owner == null && getOwner() instanceof ServerPlayer player) owner = player;
            BombEffectEntity.spawn(server, result.getLocation(), getBombType(), owner, getDeltaMovement(), this);
        }
        discard();
    }
}
