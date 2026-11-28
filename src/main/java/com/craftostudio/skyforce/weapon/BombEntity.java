package com.craftostudio.skyforce.weapon;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;

/** STUB (owned by the weapon module). */
public class BombEntity extends ThrowableProjectile {
    public BombEntity(EntityType<? extends BombEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }
}
