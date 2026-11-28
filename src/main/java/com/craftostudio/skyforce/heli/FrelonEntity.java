package com.craftostudio.skyforce.heli;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.entity.Rotorcraft;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** STUB V3 (owned by the heli module): Frelon attack helicopter. */
public class FrelonEntity extends Rotorcraft {
    public FrelonEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level, true);
    }

    @Override
    public Item asItem() {
        return SkyItems.FRELON.get();
    }
}
