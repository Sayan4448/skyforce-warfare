package com.craftostudio.skyforce.guided;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Network messages of the V5 guided weapons (cruise missile, MIRV), on both sides. Own channel (skyforce_guided:main):
 * the message ids never depend on the setup order of the other modules.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GuidedSetup {
    public static final String CHANNEL = SkyForce.MOD_ID + "_guided";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // Fixed order: ids on this channel follow registration order (client and server must run the same build).
            NetworkHandler.registerMessage(CHANNEL, CruiseControlMessage.class, CruiseControlMessage::new); // 0, c2s
            NetworkHandler.registerMessage(CHANNEL, CruiseViewMessage.class, CruiseViewMessage::new);       // 1, s2c
            NetworkHandler.registerMessage(CHANNEL, MirvCinematicMessage.class, MirvCinematicMessage::new); // 2, s2c
        });
    }

    private GuidedSetup() {}
}
