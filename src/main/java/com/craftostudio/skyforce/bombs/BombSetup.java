package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.SkyForce;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Registers the bombs module's network messages, on both sides. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BombSetup {
    /** Own channel (skyforce_bombs:main): message ids never depend on the setup order of the other modules. */
    public static final String CHANNEL = SkyForce.MOD_ID + "_bombs";

    @SubscribeEvent
    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            // fixed order: ids follow registration order on this channel
            NetworkHandler.registerMessage(CHANNEL, SelectBombMessage.class, SelectBombMessage::new);
            NetworkHandler.registerMessage(CHANNEL, BombStockMessage.class, BombStockMessage::new);
            NetworkHandler.registerMessage(CHANNEL, BombVisualMessage.class, BombVisualMessage::new);
            NetworkHandler.registerMessage(CHANNEL, EmpMessage.class, EmpMessage::new);
            NetworkHandler.registerMessage(CHANNEL, BlastShockMessage.class, BlastShockMessage::new); // V9, last: older ids unchanged
        });
    }

    private BombSetup() {}
}
