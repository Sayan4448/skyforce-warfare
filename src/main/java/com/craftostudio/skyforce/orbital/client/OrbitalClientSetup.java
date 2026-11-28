package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client registration for the orbital module (MOD bus). */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class OrbitalClientSetup {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SkyEntities.ORBITAL_STRIKE.get(), OrbitalStrikeRenderer::new);
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("orbital_flash", OrbitalClientEvents::renderFlash);
    }

    private OrbitalClientSetup() {}
}
