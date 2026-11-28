package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GroundSetup {
    /** Own channel (skyforce_ground:main) so message ids never depend on other modules' registration order. */
    public static final String CHANNEL = "skyforce_ground";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> NetworkHandler.registerMessage(CHANNEL, GroundFireMessage.class, GroundFireMessage::new));
    }

    private GroundSetup() {}
}
