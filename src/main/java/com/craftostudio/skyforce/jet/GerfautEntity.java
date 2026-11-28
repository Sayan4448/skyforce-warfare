package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * "Gerfaut" twin-engine heavy fighter. Faster than the Faucon: level 3.2 b/t (230 km/h), afterburner 5.5 b/t
 * (396 km/h), cap 7.5 b/t; snappier roll. Heavier, so it needs a bit more speed to fly (stall 0.95 b/t).
 * V3 (simulated): take-off roll ~15 blocks at full throttle (~11 with afterburner), lift-off ~0.94 b/t.
 * Base stats in data/skyforce/aircraft/gerfaut.json (engineSpeed 0.0256, same drag as the Faucon).
 */
public class GerfautEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("gerfaut")
            .stallSpeed(0.95f)
            .afterburner(0.0183f, 3.0f)   // + engineSpeed 0.0256 => ~5.5 b/t level
            .maxSpeed(7.5f)
            .bankSmoothing(0.3f)          // others see the fast roll too
            .takeOff(0.88f, 9.0f, 0.016f)
            .roll(0.22f, 6.5f)            // fast roll rate
            .pitch(0.25f, 0.38f)
            .gearUp(4.5 * JetType.SCALE, 1.05)
            .gearDown(4.0 * JetType.SCALE, 0.95)
            .nozzles(JetType.scaled(0.5, 1.0, -4.1), JetType.scaled(-0.5, 1.0, -4.1))
            .multiFlame()                 // one "afterburner" group with two flames
            .sound(0.92f, 1.0f)           // deeper twin-engine roar
            .afterburnerVolume(5.0f)
            .zoom(8.5 * JetType.SCALE)
            .shadowRadius((float) (2.2 * JetType.SCALE))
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
