package com.craftostudio.skyforce.aliens;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** V7: attributes of the alien mobs (required for any LivingEntity type, or spawning crashes). Aliens module. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AlienSetup {
    @SubscribeEvent
    public static void attributes(EntityAttributeCreationEvent event) {
        event.put(SkyEntities.ALIEN_TRIPOD.get(), AlienTripodEntity.createAttributes().build());
        event.put(SkyEntities.ALIEN_DRONE.get(), AlienDroneEntity.createAttributes().build());
    }

    private AlienSetup() {}
}
