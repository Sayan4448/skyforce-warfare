package com.craftostudio.skyforce.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CinemaConfigScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.IKeyConflictContext;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

/**
 * All SkyForce key bindings (keyboard-only piloting, V3). Every module reads these instead of registering its own.
 * Keys are active only while the local player rides a skyforce vehicle, so they never clash with vanilla in normal play.
 */
public final class SkyKeys {
    public static final String CATEGORY = "key.categories.skyforce";

    /** Active only aboard a skyforce vehicle; never reported as conflicting with vanilla in-game keys. */
    public static final IKeyConflictContext IN_VEHICLE = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return ridingSkyforce();
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this;
        }
    };

    public static final KeyMapping FIRE_PRIMARY = key("fire_primary", GLFW.GLFW_KEY_F);     // gun / main cannon
    public static final KeyMapping FIRE_SECONDARY = key("fire_secondary", GLFW.GLFW_KEY_C); // missiles, bombs, rockets...
    public static final KeyMapping NEXT_WEAPON = key("next_weapon", GLFW.GLFW_KEY_X);
    public static final KeyMapping FLARES = key("flares", GLFW.GLFW_KEY_G);
    public static final KeyMapping CYCLE_TARGET = key("cycle_target", GLFW.GLFW_KEY_H);    // T would open the chat
    public static final KeyMapping AFTERBURNER = key("afterburner", GLFW.GLFW_KEY_LEFT_CONTROL);
    public static final KeyMapping CONTROL_MODE = key("control_mode", GLFW.GLFW_KEY_V);    // optional mouse-aim mode
    public static final KeyMapping MINIMAP = key("minimap", GLFW.GLFW_KEY_M);
    public static final KeyMapping NEXT_BOMB = key("next_bomb", GLFW.GLFW_KEY_N);          // V4: next special bomb type
    // V8 jet flight: arrows roll (left/right) and pitch (up = nose down, down = nose up), B barrel roll, L auto-landing
    public static final KeyMapping ROLL_LEFT = key("roll_left", GLFW.GLFW_KEY_LEFT);
    public static final KeyMapping ROLL_RIGHT = key("roll_right", GLFW.GLFW_KEY_RIGHT);
    public static final KeyMapping PITCH_DOWN = key("pitch_down", GLFW.GLFW_KEY_UP);
    public static final KeyMapping PITCH_UP = key("pitch_up", GLFW.GLFW_KEY_DOWN);
    public static final KeyMapping BARREL_ROLL = key("barrel_roll", GLFW.GLFW_KEY_B);    // IA's rocket boost shares B
    public static final KeyMapping AUTO_LAND = key("auto_land", GLFW.GLFW_KEY_L);        // vanilla L click swallowed in a jet
    /** V9: opens the settings screen; works on foot too (not in {@link #ALL}: no vehicle context, no resync). */
    public static final KeyMapping OPEN_SETTINGS = new KeyMapping("key." + SkyForce.MOD_ID + ".open_settings",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, CATEGORY);

    private static KeyMapping key(String id, int glfwKey) {
        return new KeyMapping("key." + SkyForce.MOD_ID + "." + id, IN_VEHICLE, InputConstants.Type.KEYSYM, glfwKey, CATEGORY);
    }

    /** True when the local player rides (directly or not) a vehicle registered by this mod. */
    public static boolean ridingSkyforce() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        Entity root = mc.player.getRootVehicle();
        if (root == mc.player) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(root.getType());
        return id != null && SkyForce.MOD_ID.equals(id.getNamespace());
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            for (KeyMapping k : ALL) {
                event.register(k);
            }
            event.register(OPEN_SETTINGS);
        }
    }

    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
    public static final class VanillaGuard {
        private static boolean wasRiding;

        /** F also swaps hands in vanilla: swallow that click while piloting (runs before Minecraft#handleKeybinds). */
        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.START) return;
            Minecraft client = Minecraft.getInstance();
            while (OPEN_SETTINGS.consumeClick()) {
                if (client.screen == null && client.player != null) client.setScreen(new CinemaConfigScreen(null));
            }
            boolean riding = ridingSkyforce();
            if (riding != wasRiding) resync(riding);
            wasRiding = riding;
            if (!riding) return;
            Minecraft mc = Minecraft.getInstance();
            //noinspection StatementWithEmptyBody
            while (mc.options.keySwapOffhand.consumeClick()) {
            }
        }

        /**
         * Forge only updates mappings whose context is active, so a SkyKey released on foot would stay "down" and fire
         * by itself at the next boarding. On every boarding/leaving: take the physical state and drop queued clicks.
         */
        private static void resync(boolean riding) {
            long window = Minecraft.getInstance().getWindow().getWindow();
            for (KeyMapping k : ALL) {
                //noinspection StatementWithEmptyBody
                while (k.consumeClick()) {
                }
                InputConstants.Key key = k.getKey();
                boolean physical = riding && key.getType() == InputConstants.Type.KEYSYM
                        && InputConstants.isKeyDown(window, key.getValue());
                k.setDown(physical);
            }
        }
    }

    private static final KeyMapping[] ALL = {FIRE_PRIMARY, FIRE_SECONDARY, NEXT_WEAPON, FLARES, CYCLE_TARGET,
            AFTERBURNER, CONTROL_MODE, MINIMAP, NEXT_BOMB, ROLL_LEFT, ROLL_RIGHT, PITCH_DOWN, PITCH_UP, BARREL_ROLL, AUTO_LAND};

    private SkyKeys() {}
}
