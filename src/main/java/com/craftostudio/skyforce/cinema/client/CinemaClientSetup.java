package com.craftostudio.skyforce.cinema.client;

import com.craftostudio.skyforce.SkyForce;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client registration of the cinema module (MOD bus): letterbox overlay, "Config" button in the mod list. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CinemaClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        // Mods > SkyForce Warfare > Config
        ModList.get().getModContainerById(SkyForce.MOD_ID).ifPresent(container -> container.registerExtensionPoint(
                ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new CinemaConfigScreen(parent))));
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll(CinematicDirector.OVERLAY_ID.getPath(), CinematicDirector::renderOverlay);
    }

    private CinemaClientSetup() {}
}
