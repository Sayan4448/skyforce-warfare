package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/**
 * "Faucon" multirole fighter: the V1 jet. Level 3.0 b/t (216 km/h), afterburner 5.0 b/t, cap 7 b/t, stall 0.9 b/t.
 * V3 (simulated): take-off roll ~13 blocks at full throttle (~10 with afterburner), lift-off ~0.88 b/t.
 * All its tuning is the {@link JetType} default; base stats in data/skyforce/aircraft/faucon.json.
 */
public class FauconEntity extends JetEntity {
    public static final JetType TYPE = JetType.builder("faucon").build();

    public FauconEntity(EntityType<? extends AircraftEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public JetType getJetType() {
        return TYPE;
    }

    @Override
    public Item asItem() {
        return SkyItems.FAUCON.get();
    }
}
