package com.craftostudio.skyforce.launcher;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/**
 * Visual only: the missile of a launcher going up from the plate, or the missile version of a bomb diving on the
 * target. No owner, no collision, no damage, never saved; the real effect is launched by {@link LauncherFire}.
 */
public class LauncherMissileEntity extends Entity {
    private static final EntityDataAccessor<Integer> TYPE = SynchedEntityData.defineId(LauncherMissileEntity.class, EntityDataSerializers.INT);
    private int delay, life = 60;      // server: ticks standing on the plate, then flying
    private Vec3 launch = Vec3.ZERO;   // server: velocity given when the delay is over

    public LauncherMissileEntity(EntityType<? extends LauncherMissileEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** {@code type}: a {@link LauncherOrdnance} id. Leaves after {@code delay} ticks and flies {@code life} ticks. */
    static void spawn(ServerLevel level, Vec3 pos, Vec3 velocity, int type, int life, int delay) {
        LauncherMissileEntity m = new LauncherMissileEntity(LauncherSetup.MISSILE, level);
        m.setPos(pos.x, pos.y, pos.z);
        m.entityData.set(TYPE, type);
        m.life = life;
        m.delay = delay;
        m.launch = velocity;
        if (delay <= 0) m.setDeltaMovement(velocity);
        level.addFreshEntity(m);
    }

    public int ordnance() {
        return entityData.get(TYPE);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (tickCount == delay) setDeltaMovement(launch);
            if (tickCount >= delay + life) {
                discard();
                return;
            }
        }
        Vec3 v = getDeltaMovement();
        if (v.y > 0.0 && v.lengthSqr() < 9.0) { // going up: accelerates out of sight (same rule on both sides)
            v = v.scale(1.08);
            setDeltaMovement(v);
        }
        setPos(position().add(v));
        if (level().isClientSide && v.lengthSqr() > 1.0e-4) {
            Vec3 tail = position().subtract(v.normalize().scale(0.3));
            level().addParticle(ParticleTypes.FLAME, true, tail.x, tail.y, tail.z, 0.0, 0.0, 0.0);
            level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, tail.x, tail.y, tail.z, 0.0, 0.02, 0.0);
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 300.0 * 300.0;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(TYPE, 0);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
