package com.craftostudio.skyforce.jet;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class JetSetup {
    /** Own channel (skyforce_jet:main): message ids never depend on the setup order of the other modules. */
    public static final String CHANNEL = SkyForce.MOD_ID + "_jet";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            NetworkHandler.registerMessage(CHANNEL, AfterburnerMessage.class, AfterburnerMessage::new);
            NetworkHandler.registerMessage(CHANNEL, JetAttitudeMessage.class, JetAttitudeMessage::new);  // V4: synced bank
            NetworkHandler.registerMessage(CHANNEL, JetRollMessage.class, JetRollMessage::new);  // V7: barrel roll breaks locks
            NetworkHandler.registerMessage(CHANNEL, JetAutoLandMessage.class, JetAutoLandMessage::new);  // V8: auto-landing request
            NetworkHandler.registerMessage(CHANNEL, JetAutoLandStripMessage.class, JetAutoLandStripMessage::new);  // V8: strip found
        });
    }

    private JetSetup() {}
}
