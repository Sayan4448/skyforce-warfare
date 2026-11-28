package com.craftostudio.skyforce.space.mothership;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Gigantic alien mothership (60-100 blocks wide): emerges from a black-hole portal high in the sky, glides above the target, opens its core, charges, fires a massive green beam (SpaceBlast), then rises back into the portal.
 * <p>Registry id {@code skyforce:mothership} (registry.SkyEntities). STUB from the architect: the blackhole-mothership module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class MothershipEntity extends SpaceEntity {
    public MothershipEntity(EntityType<? extends MothershipEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 72.0f;
    }
}
