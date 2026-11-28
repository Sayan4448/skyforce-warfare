package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * One MIRV warhead: falls to its point of the ring with a trail and an entry glow, explodes on impact (SpaceBlast), chained with the others.
 * <p>Registry id {@code skyforce:mirv_warhead} (registry.SkyEntities). STUB from the architect: the missiles module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class WarheadEntity extends SpaceEntity {
    public WarheadEntity(EntityType<? extends WarheadEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 5.0f;
    }
}
