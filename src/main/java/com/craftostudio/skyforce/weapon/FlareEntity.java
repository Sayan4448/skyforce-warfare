package com.craftostudio.skyforce.weapon;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;

/** STUB (owned by the weapon module). */
public class FlareEntity extends ThrowableProjectile {
    public FlareEntity(EntityType<? extends FlareEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }
}
