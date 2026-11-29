package com.craftostudio.skyforce.space;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * V7: a wormhole that aliens and the mothership come through. Shared by the aliens and mothership modules, owned by
 * space-fix (this class + {@code space.wormhole.client.WormholeRenderer}). It opens over {@link #OPEN_TICKS}, stays
 * open, closes over the last {@link #CLOSE_TICKS} ticks of {@link #LIFE_TICKS} and removes itself. Size from the power
 * ({@link #radius}). Purely visual: no damage, no blocks. Sounds are one-shots (portal open / close), nothing loops.
 */
public class WormholeEntity extends SpaceEntity {
    public static final int OPEN_TICKS = 20, CLOSE_TICKS = 20, LIFE_TICKS = 20 * 30;
    /** Game time of age 0, set once by the server: a late-tracking client then animates from the real age. */
    private static final EntityDataAccessor<Long> DATA_BORN =
            SynchedEntityData.defineId(WormholeEntity.class, EntityDataSerializers.LONG);

    public WormholeEntity(EntityType<? extends WormholeEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_BORN, -1L);
    }

    /** Animation age in ticks (partial allowed): from the synced birth time, or the local tick count until it arrives. */
    public float animAge(float partialTick) {
        long born = entityData.get(DATA_BORN);
        return (born < 0 ? tickCount : level().getGameTime() - born) + partialTick;
    }

    /** Throat radius in blocks (4.5 at power 1 to 10.5 at power 5). */
    public float radius() {
        return 3.0f + 1.5f * SpaceRemoteItem.clampPower(getPower());
    }

    /** 0 closed .. 1 open at age {@code t} (ticks, partial allowed). */
    public static float openness(float t) {
        float open = Mth.clamp(t / OPEN_TICKS, 0.0f, 1.0f), close = Mth.clamp((LIFE_TICKS - t) / CLOSE_TICKS, 0.0f, 1.0f);
        float x = Math.min(open, close);
        return x * x * (3.0f - 2.0f * x); // smoothstep: eases in and out, stays in 0..1
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel level && !isRemoved()) {
            // Recomputed after a reload too (not saved): age is.
            if (entityData.get(DATA_BORN) < 0) entityData.set(DATA_BORN, level.getGameTime() - age);
            if (age == 1) level.playSound(null, getX(), getY(), getZ(), SkySounds.PORTAL_OPEN.get(), SoundSource.HOSTILE, 6.0f, 1.0f);
            if (age == LIFE_TICKS - CLOSE_TICKS) {
                level.playSound(null, getX(), getY(), getZ(), SkySounds.PORTAL_OPEN.get(), SoundSource.HOSTILE, 6.0f, 0.7f);
            }
            if (age >= LIFE_TICKS) discard();
        }
    }

    @Override
    protected float cullRadius() {
        return 24.0f;
    }

    @Override
    protected int maxAge() {
        return LIFE_TICKS + 20;
    }
}
