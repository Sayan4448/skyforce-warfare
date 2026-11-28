package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * "Marteau" ground-attack jet. Slow (level 2.0 b/t = 144 km/h, no afterburner, cap 4.5 b/t in a dive), flies down to
 * 0.7 b/t (50 km/h) and takes off short: V3 simulated roll ~9 blocks, lift-off ~0.72 b/t.
 * Very durable: durability 15 in data/skyforce/aircraft/marteau.json (3x the Faucon). More drag than the other jets
 * (friction 0.008) with a stronger engine (engineSpeed 0.0279), so it accelerates hard but tops out low.
 */
public class MarteauEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("marteau")
            .stallSpeed(0.7f)
            .noAfterburner()
            .maxSpeed(4.5f)
            .stallPitchDown(1.2f)         // gentle, forgiving stall
            .takeOff(0.66f, 10.0f, 0.012f)
            .groundBrake(0.98f)
            .roll(0.14f, 4.5f)
            .pitch(0.2f, 0.33f)
            .gearUp(4.5 * JetType.SCALE, 0.8)
            .gearDown(4.0 * JetType.SCALE, 0.7)
            .nozzles(JetType.scaled(0.9, 1.7, -2.8), JetType.scaled(-0.9, 1.7, -2.8))  // rear of the high nacelles
            .elevators(18.0f, 10.0f)
            .rudderDeg(20.0f)
            .sound(1.12f, 0.85f)          // turbofan whine, a little quieter
            .zoom(8.0 * JetType.SCALE)
            .shadowRadius((float) (2.3 * JetType.SCALE))
            .build();

    public MarteauEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public JetType getJetType() {
        return TYPE;
    }

    @Override
    public Item asItem() {
        return SkyItems.MARTEAU.get();
    }
}
