package com.craftostudio.skyforce.weapon;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;

/** STUB V2 (owned by the weapon module): falls and calls the orbital strike where it lands. */
public class BeaconEntity extends ThrowableProjectile {
    public BeaconEntity(EntityType<? extends BeaconEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
    }
}
