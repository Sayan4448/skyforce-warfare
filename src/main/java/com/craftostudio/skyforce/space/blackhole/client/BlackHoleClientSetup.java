package com.craftostudio.skyforce.space.blackhole.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.client.SpaceVisuals;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Client setup of the black hole (and the shared effect textures): the far-visual handler of
 * {@link SpaceVisualMessage#BLACK_HOLE}, and the texture-presence cache cleared on resource reload. The black hole
 * entity keeps the architect's fallback (no-op) renderer: everything is drawn from the far visual
 * ({@link BlackHoleVisuals}), near or far.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BlackHoleClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SpaceVisuals.register(SpaceVisualMessage.BLACK_HOLE, BlackHoleVisuals::receive));
    }

    @SubscribeEvent
    public static void reloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> FxTextures.clear());
    }

    private BlackHoleClientSetup() {}
}
