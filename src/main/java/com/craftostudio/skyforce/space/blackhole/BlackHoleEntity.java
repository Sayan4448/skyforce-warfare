package com.craftostudio.skyforce.space.blackhole;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Black hole opened above the target: black core, spinning accretion disk, photon ring, lensing halo; pulls entities and loose blocks for several seconds, grows, then collapses (implosion flash, shockwave, SpaceBlast).
 * <p>Registry id {@code skyforce:black_hole} (registry.SkyEntities). STUB from the architect: the blackhole-mothership module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class BlackHoleEntity extends SpaceEntity {
    public BlackHoleEntity(EntityType<? extends BlackHoleEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 48.0f;
    }
}
