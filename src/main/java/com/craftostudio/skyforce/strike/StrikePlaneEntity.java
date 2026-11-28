package com.craftostudio.skyforce.strike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** STUB V4 (owned by the strike module): AI bomber that flies in, drops the chosen bomb on the target and leaves. */
public class StrikePlaneEntity extends Entity {
    public StrikePlaneEntity(EntityType<? extends StrikePlaneEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
