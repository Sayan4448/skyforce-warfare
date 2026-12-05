package com.craftostudio.skyforce.cinema;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.orbital.OrbitalVisualMessage;
import com.craftostudio.skyforce.strike.AirstrikeCinematicMessage;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Network messages of the cinema module (orbital strike, airstrike, remote selection), on both sides.
 * Own channel (skyforce_cinema:main): message ids never depend on the setup order of the other modules.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CinemaSetup {
    public static final String CHANNEL = SkyForce.MOD_ID + "_cinema";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // Fixed order: ids on this channel follow registration order.
            NetworkHandler.registerMessage(CHANNEL, RemoteSelectMessage.class, RemoteSelectMessage::new);
            NetworkHandler.registerMessage(CHANNEL, OrbitalVisualMessage.class, OrbitalVisualMessage::new);
            NetworkHandler.registerMessage(CHANNEL, AirstrikeCinematicMessage.class, AirstrikeCinematicMessage::new);
            NetworkHandler.registerMessage(CHANNEL, CinemaSceneMessage.class, CinemaSceneMessage::new); // V9, last: ids above unchanged
        });
    }

    private CinemaSetup() {}
}
