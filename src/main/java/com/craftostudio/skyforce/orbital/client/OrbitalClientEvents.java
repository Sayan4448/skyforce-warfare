package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.orbital.OrbitalRemoteItem;
import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/** Client game events: strike particles, camera shake, white flash overlay, remote cooldown readout. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class OrbitalClientEvents {
    private static final ResourceLocation VIGNETTE = new ResourceLocation(SkyForce.MOD_ID, "textures/effect/flash_vignette.png");
    /** Strikes tracked by this client, refreshed every client tick. */
    private static final List<OrbitalStrikeEntity> ACTIVE = new ArrayList<>();

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ACTIVE.clear();
            return;
        }
        if (mc.isPaused()) return;
        ACTIVE.clear();
        float density = switch (mc.options.particles().get()) {
            case ALL -> 1f;
            case DECREASED -> 0.45f;
            default -> 0.15f;
        };
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof OrbitalStrikeEntity strike && strike.isAlive()) {
                ACTIVE.add(strike);
                OrbitalParticles.tick(mc.level, strike, density);
            }
        }
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        float partialTick = (float) event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        float amp = 0f;
        for (OrbitalStrikeEntity strike : ACTIVE) {
            amp += OrbitalTimeline.shake(strike.getRenderAge(partialTick)) * falloff(cam, strike, 6f, 96f);
        }
        amp = Math.min(amp, 2.5f) * mc.options.screenEffectScale().get().floatValue(); // accessibility slider
        if (amp < 0.002f) return;
        float t = (mc.player != null ? mc.player.tickCount : 0) + partialTick;
        event.setYaw(event.getYaw() + amp * 1.6f * wobble(t, 0f));
        event.setPitch(event.getPitch() + amp * 1.3f * wobble(t, 1.7f));
        event.setRoll(event.getRoll() + amp * 1.1f * wobble(t, 3.1f));
    }

    /** Registered above all HUD layers by {@link OrbitalClientSetup}. */
    static void renderFlash(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float flash = 0f;
        for (OrbitalStrikeEntity strike : ACTIVE) {
            flash = Math.max(flash, OrbitalTimeline.flash(strike.getRenderAge(partialTick)) * falloff(cam, strike, 8f, 160f));
        }
        if (mc.options.hideLightningFlash().get()) flash *= 0.2f; // accessibility: "Hide Lightning Flashes"
        if (flash < 0.01f) return;
        flash = Math.min(flash, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.fill(0, 0, width, height, ((int) (flash * 0.8f * 255f) << 24) | 0xF4FAFF);
        graphics.setColor(0.85f, 0.95f, 1f, flash);
        graphics.blit(VIGNETTE, 0, 0, width, height, 0f, 0f, 128, 128, 128, 128);
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
    }

    /** Vanilla cooldowns block use(), so the "recharging" readout is answered here, client-side. */
    @SubscribeEvent
    public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        ItemStack stack = player.getItemInHand(event.getHand());
        if (!(stack.getItem() instanceof OrbitalRemoteItem item)) return;
        float left = player.getCooldowns().getCooldownPercent(item, 0f);
        if (left <= 0f) return; // ready: the server answers (strike or status)
        int total = player.getAbilities().instabuild ? OrbitalRemoteItem.CREATIVE_COOLDOWN_TICKS : configCooldown();
        int seconds = Math.max(1, Mth.ceil(left * total / 20f));
        player.displayClientMessage(Component.translatable("message.skyforce.orbital.cooldown", seconds).withStyle(ChatFormatting.YELLOW), true);
    }

    private static int configCooldown() {
        try {
            return SkyConfig.ORBITAL_COOLDOWN_TICKS.get(); // server config, synced to clients
        } catch (IllegalStateException notLoaded) {
            return 600;
        }
    }

    /** 1 at the impact, fading to 0 at max(minRange, radius * radiusFactor). */
    private static float falloff(Vec3 cam, OrbitalStrikeEntity strike, float radiusFactor, float minRange) {
        double range = Math.max(minRange, strike.getRadius() * radiusFactor);
        float f = (float) Math.max(0.0, 1.0 - cam.distanceTo(strike.position()) / range);
        return f * Mth.sqrt(f);
    }

    /** Smooth pseudo-noise in about [-1, 1]. */
    private static float wobble(float t, float seed) {
        return 0.5f * Mth.sin(t * 1.9f + seed) + 0.3f * Mth.sin(t * 3.7f + seed * 2.3f) + 0.2f * Mth.sin(t * 7.3f + seed * 0.7f);
    }

    private OrbitalClientEvents() {}
}
