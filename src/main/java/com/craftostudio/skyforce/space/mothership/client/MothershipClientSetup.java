package com.craftostudio.skyforce.space.mothership.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.client.SpaceVisuals;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client setup of the mothership: the far-visual handler of {@link SpaceVisualMessage#MOTHERSHIP}. The entity keeps the
 * architect's fallback (no-op) renderer: portal, ship model, rings and beam are all drawn from the far visual
 * ({@link MothershipVisuals}), near or far, on the shared script.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MothershipClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SpaceVisuals.register(SpaceVisualMessage.MOTHERSHIP, MothershipVisuals::receive));
    }

    private MothershipClientSetup() {}
}
