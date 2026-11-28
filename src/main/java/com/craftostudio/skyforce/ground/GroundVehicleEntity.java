package com.craftostudio.skyforce.ground;

import immersive_aircraft.entity.EngineVehicle;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** STUB (owned by the ground module): shared base for tracked/wheeled vehicles. */
public abstract class GroundVehicleEntity extends EngineVehicle {
    protected GroundVehicleEntity(EntityType<? extends GroundVehicleEntity> type, Level level) {
        super(type, level, true);
    }

    @Override
    protected void updateVelocity() {
        applyFriction();
    }

    @Override
    protected void updateController() {
    }
}
