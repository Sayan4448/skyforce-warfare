package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * "Corbeau" stealth flying-wing bomber. Level 2.4 b/t (173 km/h), no afterburner, no gun, cap 5 b/t, stall 0.92 b/t
 * (simulated take-off roll ~37 blocks). No rudder: the trailing-edge elevons do pitch and roll.
 * Stealthy: enemy radar / missile lock-on takes {@link Stealthy#LOCK_TIME_FACTOR} times longer (read by the weapon module).
 * Quiet engines. Base stats in data/skyforce/aircraft/corbeau.json.
 */
public class CorbeauEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("corbeau")
            .stallSpeed(0.92f)
            .noAfterburner()
            .maxSpeed(5.0f)
            .bankSmoothing(0.15f)         // big wing, lazy roll
            .gearUp(4.5, 0.97)
            .gearDown(4.0, 0.83)
            .nozzles(new Vec3(0.8, 0.8, -2.4), new Vec3(-0.8, 0.8, -2.4))  // flat exhausts on the upper surface
            .noRudder()
            .elevators(16.0f, 16.0f)      // elevons: as much roll as pitch
            .sound(0.8f, 0.6f)            // low, muffled
            .zoom(9.5)
            .shadowRadius(3.0f)
            .stealthy()
            .build();

    public CorbeauEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public JetType getJetType() {
        return TYPE;
    }

    @Override
    public Item asItem() {
        return SkyItems.CORBEAU.get();
    }
}
