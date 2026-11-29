package com.craftostudio.skyforce.launcher;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** V8 launcher messages, on their own channel (skyforce_launcher:main) so ids never depend on other modules. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LauncherSetup {
    public static final String CHANNEL = SkyForce.MOD_ID + "_launcher";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> NetworkHandler.registerMessage(CHANNEL, LauncherFireMessage.class, LauncherFireMessage::new)); // 0, c2s
    }

    private LauncherSetup() {}
}
