package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * "Marteau" ground-attack jet. Slow (level 2.0 b/t = 144 km/h, no afterburner, cap 4.5 b/t in a dive), flies down to
 * 0.72 b/t (52 km/h) and takes off short: simulated roll ~15 blocks against the Faucon's ~37 (in game ~25 against ~60).
 * Very durable: durability 7.5 in data/skyforce/aircraft/marteau.json (3x the Faucon). More drag than the other jets
 * (friction 0.008) with a stronger engine (engineSpeed 0.0279), so it accelerates hard but tops out low.
 */
public class MarteauEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("marteau")
            .stallSpeed(0.72f)
            .noAfterburner()
            .maxSpeed(4.5f)
            .stallPitchDown(2.0f)         // gentle, forgiving stall
            .gearUp(4.5, 0.76)
            .gearDown(4.0, 0.65)
            .nozzles(new Vec3(0.9, 1.7, -2.8), new Vec3(-0.9, 1.7, -2.8))  // rear of the high nacelles
            .elevators(18.0f, 10.0f)
            .rudderDeg(20.0f)
            .sound(1.12f, 0.85f)          // turbofan whine, a little quieter
            .zoom(8.0)
            .shadowRadius(2.3f)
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
