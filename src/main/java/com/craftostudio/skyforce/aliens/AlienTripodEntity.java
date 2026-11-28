package com.craftostudio.skyforce.aliens;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;

/** V7 skeleton: alien tripod (aliens module). Attributes registered in {@link AlienSetup}. */
public class AlienTripodEntity extends Monster {
    public AlienTripodEntity(EntityType<? extends AlienTripodEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40.0).add(Attributes.MOVEMENT_SPEED, 0.25);
    }
}
