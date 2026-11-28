package com.craftostudio.skyforce.space.meteor;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Huge rocky moon fragment pushed out of orbit: slow atmospheric entry with a fire / plasma trail and smoke, then an enormous crater, ground shockwave, debris and dust (SpaceBlast).
 * <p>Registry id {@code skyforce:meteor} (registry.SkyEntities). STUB from the architect: the cannon-meteor module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class MeteorEntity extends SpaceEntity {
    public MeteorEntity(EntityType<? extends MeteorEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 64.0f;
    }
}
