package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyEntities;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GroundClientSetup {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SkyEntities.RHINO.get(), RhinoRenderer::new);
        event.registerEntityRenderer(SkyEntities.MULE.get(), MuleRenderer::new);
        event.registerEntityRenderer(SkyEntities.TANK_SHELL.get(), ShellRenderer::new);
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("rhino_hud", RhinoHud::render);
    }

    private GroundClientSetup() {}
}
