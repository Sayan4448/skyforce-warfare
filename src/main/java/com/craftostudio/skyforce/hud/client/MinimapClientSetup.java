package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.SkyForce;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client registration of the hud module: the minimap overlay (the M key itself lives in client.SkyKeys). */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MinimapClientSetup {
    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        // Under the chat (and the F3 text, which hides the map anyway), above the potion icons it moves away from.
        event.registerBelow(VanillaGuiOverlay.CHAT_PANEL.id(), "minimap", MinimapHud::render);
    }

    private MinimapClientSetup() {}
}
