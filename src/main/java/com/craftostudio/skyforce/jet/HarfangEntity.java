package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * V9 "Harfang" twin-engine stealth fighter: canted fins, closed bays. The most agile jet (fast roll and pitch, yaw
 * 4.2 in data/skyforce/aircraft/harfang.json), a little slower than the Gerfaut, lighter armour (durability 5).
 * Stealthy like the Corbeau: lock-on against it takes {@link Stealthy#LOCK_TIME_FACTOR} times longer.
 * Weapons: slot 1 is the nose gun mount, slots 2-5 sit inside the fuselage (the bays), so nothing hangs outside.
 */
public class HarfangEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("harfang")
            .stallSpeed(0.85f)
            .afterburner(0.0175f, 3.0f)
            .maxSpeed(7.5f)
            .bankSmoothing(0.35f)
            .takeOff(0.8f, 9.0f, 0.016f)
            .roll(0.28f, 8.0f)            // fastest roll of the fleet
            .pitch(0.3f, 0.42f)
            .gearUp(4.5 * JetType.SCALE, 0.95)
            .gearDown(4.0 * JetType.SCALE, 0.85)
            .nozzles(JetType.scaled(0.47, 0.97, -4.05), JetType.scaled(-0.47, 0.97, -4.05))
            .multiFlame()
            .elevators(22.0f, 12.0f)
            .sound(1.0f, 0.75f)           // shielded engines: quieter than the Gerfaut
            .afterburnerVolume(4.0f)
            .zoom(8.5 * JetType.SCALE)
            .shadowRadius((float) (2.2 * JetType.SCALE))
            .stealthy()
            .build();

    public HarfangEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public JetType getJetType() {
        return TYPE;
    }

    @Override
    public Item asItem() {
        return SkyItems.HARFANG.get();
    }
}
