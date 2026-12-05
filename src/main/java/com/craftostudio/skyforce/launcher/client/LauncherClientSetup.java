package com.craftostudio.skyforce.launcher.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.registry.SkyBlocks;
import net.minecraft.client.gui.screens.MenuScreens;
import com.craftostudio.skyforce.launcher.LauncherSetup;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LauncherClientSetup {
    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> MenuScreens.register(SkyBlocks.LAUNCHER_MENU.get(), LauncherScreen::new));
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(SkyBlocks.LAUNCHER_BE.get(), ctx -> new LauncherRenderers.Plate());
        event.registerEntityRenderer(LauncherSetup.MISSILE, LauncherRenderers.Missile::new);
    }

    private LauncherClientSetup() {}
}
