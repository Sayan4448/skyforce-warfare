package com.craftostudio.skyforce.weapon;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;

/** STUB V2 (owned by the weapon module): cluster sub-munition. */
public class BombletEntity extends ThrowableProjectile {
    public BombletEntity(EntityType<? extends BombletEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }
}
