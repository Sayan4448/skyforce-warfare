package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * Big cruise missile launched from the user (booster then cruise), piloted from its nose camera with the keyboard; the warhead size follows the power level (SpaceBlast). May be re-based on weapon.TvMissileEntity (keep the (EntityType, Level) constructor).
 * <p>Registry id {@code skyforce:cruise_missile} (registry.SkyEntities). STUB from the architect: the missiles module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class CruiseMissileEntity extends SpaceEntity {
    public CruiseMissileEntity(EntityType<? extends CruiseMissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 6.0f;
    }
}
