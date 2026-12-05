package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.entity.inventory.VehicleInventoryDescription;
import immersive_aircraft.entity.inventory.slots.SlotDescription;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * V9 "Albatros" four-turboprop cargo plane: high wing, rear ramp (the model's canopy group: down when empty).
 * Slow and heavy: level ~1.6 b/t (115 km/h), cap 3 b/t, flies down to 0.6 b/t, lazy roll, durability 12.
 * 1 pilot + 7 passengers and a 54-slot hold (data/skyforce/aircraft/albatros.json). Unarmed: its single weapon slot
 * only keeps a flare launcher (key G), anything else is thrown back out.
 */
public class AlbatrosEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("albatros")
            .stallSpeed(0.6f)
            .noAfterburner()
            .maxSpeed(3.0f)
            .stallPitchDown(1.0f)
            .bankSmoothing(0.1f)
            .takeOff(0.58f, 7.0f, 0.02f)
            .groundBrake(0.975f)
            .roll(0.07f, 2.0f)
            .pitch(0.12f, 0.25f)
            .gearUp(6.0 * JetType.SCALE, 0.75)
            .gearDown(5.0 * JetType.SCALE, 0.62)
            .nozzles(JetType.scaled(3.9, 2.0, -0.55), JetType.scaled(2.1, 2.0, -0.55),   // the four exhausts
                    JetType.scaled(-2.1, 2.0, -0.55), JetType.scaled(-3.9, 2.0, -0.55))
            .elevators(14.0f, 6.0f)
            .rudderDeg(16.0f)
            .sound(0.55f, 1.0f)           // jet loop pitched down: turboprop drone
            .zoom(15.0 * JetType.SCALE)
            .shadowRadius((float) (5.0 * JetType.SCALE))
            .build();

    public AlbatrosEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public JetType getJetType() {
        return TYPE;
    }

    @Override
    public Item asItem() {
        return SkyItems.ALBATROS.get();
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount % 10 == 0) {
            for (SlotDescription slot : getInventoryDescription().getSlots(VehicleInventoryDescription.WEAPON)) {
                ItemStack stack = getInventory().getItem(slot.index());
                if (!stack.isEmpty() && !stack.is(SkyItems.FLARE_LAUNCHER.get())) {
                    getInventory().setItem(slot.index(), ItemStack.EMPTY);
                    spawnAtLocation(stack);
                }
            }
        }
    }
}
