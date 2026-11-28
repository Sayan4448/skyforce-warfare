package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** STUB V2 (owned by the ground module). */
public class TaureauEntity extends GroundVehicleEntity {
    public TaureauEntity(EntityType<? extends TaureauEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public Item asItem() {
        return SkyItems.TAUREAU.get();
    }

    @Override
    protected float steer(float input, double forwardSpeed) {
        return 2.5f * input;
    }

    @Override
    protected float tiltHalfLength() {
        return 2.5f;
    }

    @Override
    protected float tiltHalfWidth() {
        return 1.5f;
    }
}
