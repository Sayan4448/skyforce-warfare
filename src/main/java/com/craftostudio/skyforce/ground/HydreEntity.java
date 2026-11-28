package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** STUB V2 (owned by the ground module). */
public class HydreEntity extends GroundVehicleEntity {
    public HydreEntity(EntityType<? extends HydreEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public Item asItem() {
        return SkyItems.HYDRE.get();
    }

    @Override
    protected float steer(float input, double forwardSpeed) {
        return 2.5f * input;
    }

    @Override
    protected float tiltHalfLength() {
        return 1.4f;
    }

    @Override
    protected float tiltHalfWidth() {
        return 2.2f;
    }
}
