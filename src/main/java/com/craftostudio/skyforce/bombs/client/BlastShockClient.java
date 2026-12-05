package com.craftostudio.skyforce.bombs.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.audio.CockpitMuffle;
import com.craftostudio.skyforce.config.SkyClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * V9 client side of {@code BlastShockMessage}: a white screen that fades, a blurred view that sharpens in three steps
 * (vanilla blur program, {@code shaders/post/blast_blur_N.json}), ringing ears (layered high-pitched vanilla chimes)
 * while the other sounds are muffled (audio module). Off with the {@code blastEffects} client option. Main thread only.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT)
public final class BlastShockClient {
    private static float strength;
    private static int age = -1, total;
    private static int blurLevel;
    private static boolean blurBroken;
    @Nullable private static PostChain mine;

    private BlastShockClient() {}

    public static void start(float f) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || f <= 0.0f || !SkyClientConfig.on(SkyClientConfig.BLAST_EFFECTS)) return;
        if (age >= 0 && f < strength * left()) return; // a weaker blast does not cut a stronger one short
        strength = f;
        age = 0;
        total = 60 + Math.round(240.0f * f);
        blurBroken = false;
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BEACON_AMBIENT, 2.0f, 0.5f * f));
    }

    /** 1 at the blast, 0 when it is over. */
    private static float left() {
        return age < 0 || total <= 0 ? 0.0f : Mth.clamp(1.0f - age / (float) total, 0.0f, 1.0f);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || age < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || age >= total || !SkyClientConfig.on(SkyClientConfig.BLAST_EFFECTS)) {
            stop(mc);
            return;
        }
        if (mc.isPaused()) return;
        age++;
        float left = left();
        CockpitMuffle.deaf = strength * left;
        blur(mc, strength < 0.2f ? 0 : left > 0.66f ? 3 : left > 0.33f ? 2 : left > 0.08f ? 1 : 0);
        if (left > 0.25f && age % 6 == 0) { // the ringing: relative UI sounds, never muffled
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.9f + (age % 12) * 0.008f,
                    0.7f * strength * left));
        }
    }

    private static void stop(Minecraft mc) {
        age = -1;
        CockpitMuffle.deaf = 0.0f;
        blur(mc, 0);
    }

    /** Swaps our post effect; never touches someone else's (spectated mobs, other modules). */
    private static void blur(Minecraft mc, int want) {
        GameRenderer renderer = mc.gameRenderer;
        boolean ours = mine != null && renderer.currentEffect() == mine;
        if (want == blurLevel && (want == 0 || ours)) return;
        if (ours) renderer.shutdownEffect();
        mine = null;
        blurLevel = 0;
        if (want == 0 || blurBroken || renderer.currentEffect() != null) return;
        renderer.loadEffect(new ResourceLocation(SkyForce.MOD_ID, "shaders/post/blast_blur_" + want + ".json"));
        mine = renderer.currentEffect();
        if (mine == null) blurBroken = true; // failed to load (logged by the game): no retry every tick
        else blurLevel = want;
    }

    /** The white screen: full for a moment, then fading. */
    public static void renderOverlay(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
        if (age < 0) return;
        float t = age + partialTick, hold = 6.0f + 30.0f * strength, fade = 20.0f + 40.0f * strength;
        float alpha = Math.min(1.0f, 1.4f * strength) * Mth.clamp(1.0f - (t - hold) / fade, 0.0f, 1.0f);
        if (alpha > 0.01f) graphics.fill(0, 0, width, height, (int) (alpha * 255.0f) << 24 | 0xFFFFFF);
    }
}
