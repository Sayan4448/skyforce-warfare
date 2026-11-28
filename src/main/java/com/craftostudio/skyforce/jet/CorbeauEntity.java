package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * "Corbeau" stealth flying-wing bomber. Level 2.4 b/t (173 km/h), no afterburner, no gun, cap 5 b/t, stall 0.88 b/t
 * (V3 simulated take-off roll ~13 blocks, lift-off ~0.86 b/t). No rudder: the trailing-edge elevons do pitch and roll.
 * Stealthy: enemy radar / missile lock-on takes {@link Stealthy#LOCK_TIME_FACTOR} times longer (read by the weapon module).
 * Quiet engines. Base stats in data/skyforce/aircraft/corbeau.json.
 */
public class CorbeauEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("corbeau")
            .stallSpeed(0.88f)
            .noAfterburner()
            .maxSpeed(5.0f)
            .bankSmoothing(0.15f)         // big wing, lazy roll
            .takeOff(0.82f, 8.0f, 0.02f)  // weak engines: more runway help
            .roll(0.10f, 3.0f)
            .pitch(0.16f, 0.3f)
            .gearUp(4.5 * JetType.SCALE, 0.98)
            .gearDown(4.0 * JetType.SCALE, 0.88)
            .nozzles(JetType.scaled(0.8, 0.8, -2.4), JetType.scaled(-0.8, 0.8, -2.4))  // flat exhausts on the upper surface
            .noRudder()
            .elevators(16.0f, 16.0f)      // elevons: as much roll as pitch
            .sound(0.8f, 0.6f)            // low, muffled
            .zoom(9.5 * JetType.SCALE)
            .shadowRadius((float) (3.0 * JetType.SCALE))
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
