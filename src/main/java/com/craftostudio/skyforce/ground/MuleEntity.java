package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** STUB (owned by the ground module). */
public class MuleEntity extends GroundVehicleEntity {
    public MuleEntity(EntityType<? extends MuleEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public Item asItem() {
        return SkyItems.MULE.get();
    }
}
