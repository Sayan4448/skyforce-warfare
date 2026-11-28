package com.craftostudio.skyforce.space;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * V7 skeleton: a wormhole that aliens and the mothership come through. Shared by the aliens and mothership modules,
 * owned by space-fix (this class + its client). Stub: lives {@link #maxAge()} ticks, does nothing.
 */
public class WormholeEntity extends SpaceEntity {
    public WormholeEntity(EntityType<? extends WormholeEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 24.0f;
    }

    @Override
    protected int maxAge() {
        return 20 * 30;
    }
}
