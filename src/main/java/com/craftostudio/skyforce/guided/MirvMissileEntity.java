package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.space.SpaceEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * ICBM: launches vertically near the user with a smoke column, leaves the sky, re-enters above the target and releases 4 + 2 x power warheads (WarheadEntity) one by one in a ring.
 * <p>Registry id {@code skyforce:mirv_missile} (registry.SkyEntities). STUB from the architect: the missiles module writes the
 * behaviour (override {@link #tick()}, call {@code super.tick()} first; add synced data in
 * {@link #defineSynchedData()} after {@code super.defineSynchedData()}; save extra state after the super calls).
 * Owner, power, target, cinematic flag and age come from {@link SpaceEntity}; damage and craters go through
 * {@code space.SpaceBlast}; far visuals through {@code space.SpaceVisualMessage}.
 */
public class MirvMissileEntity extends SpaceEntity {
    public MirvMissileEntity(EntityType<? extends MirvMissileEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected float cullRadius() {
        return 10.0f;
    }
}
