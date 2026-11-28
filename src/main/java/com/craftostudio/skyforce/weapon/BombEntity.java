package com.craftostudio.skyforce.weapon;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.util.SkyExplosions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Free-fall bomb: keeps the bomber's speed, nose follows the velocity, whistles while falling, explodes on contact.
 * Cluster mode (synced, the renderer may show another model): opens about {@link #OPEN_HEIGHT} blocks above the ground,
 * or {@link #OPEN_TICKS} after release, into {@link #BOMBLETS} bomblets; on an early impact they scatter from there.
 */
public class BombEntity extends FallingOrdnance {
    private static final EntityDataAccessor<Boolean> CLUSTER = SynchedEntityData.defineId(BombEntity.class, EntityDataSerializers.BOOLEAN);

    public static final int BOMBLETS = 10;
    private static final double OPEN_HEIGHT = 12.0;
    private static final int OPEN_TICKS = 40;
    private static final int CLEAR_TICKS = 3; // leave the rack before looking for the ground

    public BombEntity(EntityType<? extends BombEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(CLUSTER, false);
    }

    public void setCluster(boolean cluster) {
        entityData.set(CLUSTER, cluster);
    }

    public boolean isCluster() {
        return entityData.get(CLUSTER);
    }

    @Override
    protected void serverTick() {
        if (isCluster() && tickCount >= CLEAR_TICKS && (tickCount >= OPEN_TICKS || nearGround())) {
            open(position(), getDeltaMovement(), false);
        }
    }

    /** Ground (or water) within OPEN_HEIGHT straight below. The column is in this entity's own, loaded chunk. */
    private boolean nearGround() {
        Vec3 from = position();
        return level().clip(new ClipContext(from, from.subtract(0.0, OPEN_HEIGHT, 0.0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY, this)).getType() != HitResult.Type.MISS;
    }

    @Override
    protected void detonate(HitResult result) {
        Vec3 at = result.getLocation();
        if (isCluster()) {
            open(at.add(0.0, 0.5, 0.0), Vec3.ZERO, true);
            return;
        }
        SkyExplosions.explode(level(), this, at.x, at.y, at.z, SkyConfig.BOMB_POWER.get().floatValue());
        discard();
    }

    /** Server: releases the bomblets (same owner and gunner) and removes the carrier. */
    private void open(Vec3 at, Vec3 velocity, boolean impact) {
        if (!(level() instanceof ServerLevel server)) return;
        for (int i = 0; i < BOMBLETS; i++) {
            BombletEntity bomblet = SkyEntities.BOMBLET.get().create(server);
            if (bomblet == null) continue;
            double angle = random.nextDouble() * Math.PI * 2.0;
            double spread = 0.25 + random.nextDouble() * 0.35;
            double cx = Math.cos(angle), cz = Math.sin(angle);
            Vec3 v = impact
                    ? new Vec3(cx * spread, 0.3 + random.nextDouble() * 0.25, cz * spread)   // scatter from the crater
                    : velocity.add(cx * spread, (random.nextDouble() - 0.5) * 0.1, cz * spread);
            bomblet.setPos(at.x + cx * 0.3, at.y, at.z + cz * 0.3);
            bomblet.setDeltaMovement(v);
            WeaponRules.inherit(this, bomblet);
            server.addFreshEntity(bomblet);
        }
        server.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 12, 0.4, 0.4, 0.4, 0.05);
        server.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.NEUTRAL, 3.0f, 0.6f);
        discard();
    }
}
