package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.weapon.TvMissileEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/**
 * Missile camera HUD: green TV tint and scanlines, reticle, time left, speed, distance to the pilot, height above the
 * ground, signal strength and key hints; a short static screen when the picture is lost.
 */
public final class TvMissileHud {
    private static final int GREEN = 0xFF7CFF7C, DIM = 0xFF3FA03F, RED = 0xFFFF3030, YELLOW = 0xFFFFD23C;
    private static final RandomSource NOISE = RandomSource.create();

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) return;
        TvMissileEntity m = TvMissileControl.missile();
        if (m != null) camera(mc, g, m, width, height);
        else if (TvMissileControl.lostTicks > 0) lost(mc, g, width, height);
    }

    private static void camera(Minecraft mc, GuiGraphics g, TvMissileEntity m, int width, int height) {
        Font font = mc.font;
        long now = mc.level.getGameTime();
        g.fill(0, 0, width, height, 0x1A30FF30); // TV tint
        for (int y = (int) (now % 4); y < height; y += 4) g.fill(0, y, width, y + 1, 0x12000000);
        vignette(g, width, height);

        double horizontal = Math.sqrt(Mth.square(m.getX() - mc.player.getX()) + Mth.square(m.getZ() - mc.player.getZ()));
        float signal = (float) Mth.clamp(1.0 - horizontal / Math.max(1.0, m.signalRange()), 0.0, 1.0);
        if (signal < 0.25f) noise(g, width, height, (int) ((0.25f - signal) * 1600)); // breaking up near the edge

        int cx = width / 2, cy = height / 2;
        boolean armed = TvMissileControl.predictedSteps >= TvMissileEntity.ARM_STEPS;
        int c = armed ? GREEN : YELLOW;
        // reticle: centre cross with a gap, and corner brackets
        g.fill(cx - 12, cy, cx - 4, cy + 1, c);
        g.fill(cx + 4, cy, cx + 12, cy + 1, c);
        g.fill(cx, cy - 12, cx + 1, cy - 4, c);
        g.fill(cx, cy + 4, cx + 1, cy + 12, c);
        int b = 34, l = 8;
        g.fill(cx - b, cy - b, cx - b + l, cy - b + 1, c); g.fill(cx - b, cy - b, cx - b + 1, cy - b + l, c);
        g.fill(cx + b - l, cy - b, cx + b, cy - b + 1, c); g.fill(cx + b - 1, cy - b, cx + b, cy - b + l, c);
        g.fill(cx - b, cy + b - 1, cx - b + l, cy + b, c); g.fill(cx - b, cy + b - l, cx - b + 1, cy + b, c);
        g.fill(cx + b - l, cy + b - 1, cx + b, cy + b, c); g.fill(cx + b - 1, cy + b - l, cx + b, cy + b, c);

        int steps = TvMissileControl.predictedSteps;
        float left = Math.max(0, TvMissileEntity.LIFETIME_STEPS - steps) / 20.0f;
        int groundY = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(m.getX()), Mth.floor(m.getZ()));
        double altitude = m.getY() - groundY;
        double distance = m.position().distanceTo(mc.player.position());
        double speed = m.getDeltaMovement().length() * 20.0;

        int x = 10, y = 10;
        g.drawString(font, WeaponHud.text("hud.skyforce.tv.title", "GUIDED MISSILE"), x, y, GREEN, true);
        y += 12;
        g.drawString(font, WeaponHud.text("hud.skyforce.tv.time", "TIME %s s", String.format("%.1f", left)), x, y, left < 3.0f ? RED : GREEN, true);
        y += 10;
        g.drawString(font, WeaponHud.text("hud.skyforce.tv.distance", "DIST %s m", (int) distance), x, y, GREEN, true);
        y += 10;
        g.drawString(font, WeaponHud.text("hud.skyforce.tv.altitude", "ALT %s m", (int) Math.round(altitude)), x, y, altitude < 8.0 ? YELLOW : GREEN, true);
        y += 10;
        g.drawString(font, WeaponHud.text("hud.skyforce.tv.speed", "SPD %s m/s", (int) speed), x, y, GREEN, true);
        y += 10;
        g.drawString(font, WeaponHud.text("hud.skyforce.tv.signal", "SIGNAL %s%%", Math.round(signal * 100)), x, y,
                signal < 0.25f && (now / 4) % 2 == 0 ? RED : GREEN, true);
        if (TvMissileControl.boosting) {
            WeaponHud.big(g, font, WeaponHud.text("hud.skyforce.tv.boost", "BOOST"), cx, cy + 46, YELLOW, 1.0f);
        }
        if (!armed) {
            WeaponHud.big(g, font, WeaponHud.text("hud.skyforce.tv.arming", "ARMING"), cx, cy - 50, YELLOW, 1.0f);
        }

        Component hint = WeaponHud.text("hud.skyforce.tv.keys", "%s/%s pitch · %s/%s yaw · %s boost · %s or right click: detonate · %s: leave",
                mc.options.keyUp.getTranslatedKeyMessage(), mc.options.keyDown.getTranslatedKeyMessage(),
                mc.options.keyLeft.getTranslatedKeyMessage(), mc.options.keyRight.getTranslatedKeyMessage(),
                mc.options.keyJump.getTranslatedKeyMessage(), SkyKeys.FIRE_PRIMARY.getTranslatedKeyMessage(),
                mc.options.keyShift.getTranslatedKeyMessage());
        int hw = font.width(hint);
        g.fill(cx - hw / 2 - 4, height - 50, cx + hw / 2 + 4, height - 38, 0x80000000);
        g.drawCenteredString(font, hint, cx, height - 48, DIM);
    }

    /** Static and a message for a moment after the picture is lost. */
    private static void lost(Minecraft mc, GuiGraphics g, int width, int height) {
        float k = TvMissileControl.lostTicks / (float) TvMissileControl.LOST_SCREEN_TICKS;
        g.fill(0, 0, width, height, ((int) (0x90 * k) << 24) | 0x101010);
        noise(g, width, height, (int) (900 * k));
        WeaponHud.big(g, mc.font, TvMissileControl.lostText, width / 2, height / 2 - 8, RED, 2.0f);
    }

    private static void noise(GuiGraphics g, int width, int height, int dots) {
        for (int i = 0; i < dots; i++) {
            int x = NOISE.nextInt(Math.max(1, width)), y = NOISE.nextInt(Math.max(1, height));
            int shade = 0x60 + NOISE.nextInt(0x9F);
            g.fill(x, y, x + 2, y + 1, 0xC0000000 | shade << 16 | shade << 8 | shade);
        }
    }

    /** Dark corners, as through a camera lens. */
    private static void vignette(GuiGraphics g, int width, int height) {
        for (int i = 0; i < 6; i++) {
            int inset = i * 6, alpha = 0x30 - i * 7;
            if (alpha <= 0) break;
            int color = alpha << 24;
            g.fill(inset, inset, width - inset, inset + 6, color);
            g.fill(inset, height - inset - 6, width - inset, height - inset, color);
            g.fill(inset, inset + 6, inset + 6, height - inset - 6, color);
            g.fill(width - inset - 6, inset + 6, width - inset, height - inset - 6, color);
        }
    }

    private TvMissileHud() {}
}
