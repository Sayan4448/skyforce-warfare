package com.craftostudio.skyforce.space;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Network messages shared by the V5 space weapons, on both sides. Own channel (skyforce_space:main): message ids never
 * depend on the setup order of the other modules. Each V5 module that needs its own messages registers them on its
 * own channel ({@code skyforce_<module>}), never on this one.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SpaceSetup {
    public static final String CHANNEL = SkyForce.MOD_ID + "_space";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // Fixed order: ids on this channel follow registration order.
            NetworkHandler.registerMessage(CHANNEL, SpaceVisualMessage.class, SpaceVisualMessage::new);
        });
    }

    private SpaceSetup() {}
}
