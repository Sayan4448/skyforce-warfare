package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * "Gerfaut" twin-engine heavy fighter. Faster than the Faucon: level 3.2 b/t (230 km/h), afterburner 5.5 b/t
 * (396 km/h), cap 7.5 b/t; snappier roll. Heavier, so it needs a bit more speed to fly (stall 1.1 b/t):
 * simulated take-off roll ~37 blocks at full throttle, ~22 with afterburner (same as the Faucon).
 * Base stats in data/skyforce/aircraft/gerfaut.json (engineSpeed 0.0256, same drag as the Faucon).
 */
public class GerfautEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("gerfaut")
            .stallSpeed(1.1f)
            .afterburner(0.0183f, 3.0f)   // + engineSpeed 0.0256 => ~5.5 b/t level
            .maxSpeed(7.5f)
            .bankSmoothing(0.3f)          // fast roll rate
            .gearUp(4.5, 1.15)
            .gearDown(4.0, 1.0)
            .nozzles(new Vec3(0.5, 1.0, -4.1), new Vec3(-0.5, 1.0, -4.1))
            .multiFlame()                 // one "afterburner" group with two flames
            .sound(0.92f, 1.0f)           // deeper twin-engine roar
            .afterburnerVolume(5.0f)
            .zoom(8.5)
            .shadowRadius(2.2f)
            .build();

    public GerfautEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public JetType getJetType() {
        return TYPE;
    }

    @Override
    public Item asItem() {
        return SkyItems.GERFAUT.get();
    }
}
