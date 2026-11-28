package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.client.SkyKeys;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * Client registration (MOD bus) for the jets: one shared renderer per jet type and the flight HUD.
 * Keys come from the shared {@link SkyKeys} (V3): CONTROL_MODE (V) toggles the optional mouse mode,
 * AFTERBURNER (left Ctrl) is held for the afterburner. The jet registers no KeyMapping of its own.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class JetClient {
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.<JetEntity>registerEntityRenderer(SkyEntities.FAUCON.get(), ctx -> new JetRenderer(ctx, FauconEntity.TYPE));
        event.<JetEntity>registerEntityRenderer(SkyEntities.GERFAUT.get(), ctx -> new JetRenderer(ctx, GerfautEntity.TYPE));
        event.<JetEntity>registerEntityRenderer(SkyEntities.MARTEAU.get(), ctx -> new JetRenderer(ctx, MarteauEntity.TYPE));
        event.<JetEntity>registerEntityRenderer(SkyEntities.CORBEAU.get(), ctx -> new JetRenderer(ctx, CorbeauEntity.TYPE));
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

            // SkyKeys are active aboard any skyforce vehicle: only a jet pilot's press switches the jet mode.
            while (SkyKeys.CONTROL_MODE.consumeClick()) {
                if (jet != null) {
                    // The player's rotation means a cockpit-relative look in keyboard mode and the world aim in mouse
                    // mode (CockpitView): convert it so the view does not jump.
                    if (ControlMode.mouseAim) {
                        CockpitCamera.lookToCockpit(mc.player, jet);
                    } else {
                        CockpitCamera.lookToWorld(mc.player, jet);
                    }
                    ControlMode.mouseAim = !ControlMode.mouseAim;
                    mc.player.displayClientMessage(ControlMode.mouseAim
                            ? Component.translatableWithFallback("skyforce.jet.mode_mouse", "Pilotage : souris (l'avion suit le regard)")
                            : Component.translatableWithFallback("skyforce.jet.mode_keyboard", "Pilotage : clavier"), true);
                }
            }

            if (jet != null && jet.hasAfterburner()) {
                // Held = afterburner. Set locally for instant feedback; the server re-syncs it to everyone.
                boolean want = afterburnerHeld(mc) && mc.screen == null;
                if (want != jet.isAfterburnerOn()) {
                    jet.setAfterburner(want);
                    NetworkHandler.sendToServer(new AfterburnerMessage(want));
                }
            }

            JetEngineSound.tickAll(mc);
        }

        /**
         * The afterburner key is held. {@code KeyMapping.isDown()} alone is not enough: SkyKeys use their own conflict
         * context (not IN_GAME), so Forge's KeyModifier.NONE reports them inactive while any modifier key is down, and
         * the default afterburner key is itself a modifier (left Ctrl); Shift (throttle down) would block a rebound key
         * too. The physical key state covers that case; isDown() still covers synthetic presses (KeyMapping.setDown).
         */
        private static boolean afterburnerHeld(Minecraft mc) {
            KeyMapping k = SkyKeys.AFTERBURNER;
            if (k.isDown()) {
                return true;
            }
            if (k.isUnbound() || !k.getKeyModifier().isActive(null)) {
                return false;  // a key bound with a modifier (e.g. Shift + X) still needs that modifier
            }
            InputConstants.Key key = k.getKey();
            long window = mc.getWindow().getWindow();
            return switch (key.getType()) {
                case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
                case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
                default -> false;  // scancode bindings: isDown() above handles them whenever no modifier is held
            };
        }

        private Events() {}
    }

    private JetClient() {}
}
