package com.craftostudio.skyforce.bombs;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** STUB V4 (owned by the bombs module): lingering effect after impact (mushroom cloud, napalm field, black hole...). */
public class BombEffectEntity extends Entity {
    public BombEffectEntity(EntityType<? extends BombEffectEntity> type, Level level) {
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
