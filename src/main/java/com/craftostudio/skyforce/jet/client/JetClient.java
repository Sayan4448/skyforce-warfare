package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.jet.AfterburnerMessage;
import com.craftostudio.skyforce.jet.ControlMode;
import com.craftostudio.skyforce.jet.CorbeauEntity;
import com.craftostudio.skyforce.jet.FauconEntity;
import com.craftostudio.skyforce.jet.GerfautEntity;
import com.craftostudio.skyforce.jet.JetEntity;
import com.craftostudio.skyforce.jet.MarteauEntity;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.mojang.blaze3d.platform.InputConstants;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client registration (MOD bus) for the jets: one shared renderer per jet type, V key, flight HUD. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class JetClient {
    public static final KeyMapping CONTROL_MODE = new KeyMapping("key.skyforce.control_mode", InputConstants.KEY_V, "key.categories.skyforce");

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.<JetEntity>registerEntityRenderer(SkyEntities.FAUCON.get(), ctx -> new JetRenderer(ctx, FauconEntity.TYPE));
        event.<JetEntity>registerEntityRenderer(SkyEntities.GERFAUT.get(), ctx -> new JetRenderer(ctx, GerfautEntity.TYPE));
        event.<JetEntity>registerEntityRenderer(SkyEntities.MARTEAU.get(), ctx -> new JetRenderer(ctx, MarteauEntity.TYPE));
        event.<JetEntity>registerEntityRenderer(SkyEntities.CORBEAU.get(), ctx -> new JetRenderer(ctx, CorbeauEntity.TYPE));
    }

    @SubscribeEvent
    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(CONTROL_MODE);
    }

    @SubscribeEvent
    public static void registerOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("faucon_hud", JetHud::render);  // id kept from V1; draws for every jet
    }

    /** Game events (FORGE bus): control-mode toggle, afterburner key, engine loops. */
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) {
                JetEngineSound.clear();
                return;
            }

            JetEntity jet = mc.player.getVehicle() instanceof JetEntity j && j.getControllingPassenger() == mc.player ? j : null;

            while (CONTROL_MODE.consumeClick()) {
                if (jet != null) {
                    ControlMode.mouseAim = !ControlMode.mouseAim;
                    mc.player.displayClientMessage(Component.translatable(ControlMode.mouseAim
                            ? "skyforce.jet.mode_mouse" : "skyforce.jet.mode_keyboard"), true);
                }
            }

            if (jet != null && jet.hasAfterburner()) {
                // Left Ctrl (sprint) held = afterburner. Set locally for instant feedback; the server re-syncs it to everyone.
                boolean want = mc.options.keySprint.isDown() && mc.screen == null;
                if (want != jet.isAfterburnerOn()) {
                    jet.setAfterburner(want);
                    NetworkHandler.sendToServer(new AfterburnerMessage(want));
                }
            }

            JetEngineSound.tickAll(mc);
        }

        private Events() {}
    }

    private JetClient() {}
}
