package com.craftostudio.skyforce.space.cannon;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Giant blue-white plasma sphere fired by the Jupiter cannon station: comes down diagonally from the sky with a long trail, then a plasma explosion and a crater (SpaceBlast).
 * <p>Registry id {@code skyforce:plasma_ball} (registry.SkyEntities). STUB from the architect: the cannon-meteor module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class PlasmaBallEntity extends SpaceEntity {
    public PlasmaBallEntity(EntityType<? extends PlasmaBallEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 16.0f;
    }
}
