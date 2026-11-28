package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.guided.CruiseMissileRemoteItem;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/**
 * Cruise missile nose-camera HUD: cold blue-grey tint and scanlines, a pitch ladder that rolls with the camera, heading
 * tape, reticle, then flight data (time left, speed, altitude, distance and signal to the pilot), the boost fuel gauge,
 * the warhead (power, radius), BOOSTER / ARMING / BOOST states, a red border while the pilot's body is being hurt, and
 * key hints; static and "SIGNAL WEAK" near the edge of the range; a short screen when the picture is lost.
 * {@code GuiGraphics.fill} turns blending off after it: blending is turned back on before text (V4 report).
 */
public final class CruiseMissileHud {
    private static final int WHITE = 0xFFE8F4FF, DIM = 0xFF8FB4D0, AMBER = 0xFFFFC04A, RED = 0xFFFF3B30, CYAN = 0xFF6FE3FF;
    private static final RandomSource NOISE = RandomSource.create();

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) return;
        CruiseMissileEntity m = CruiseMissileControl.missile();
        if (m != null) camera(mc, g, m, partialTick, width, height);
        else if (CruiseMissileControl.lostTicks > 0) lost(mc, g, width, height);
    }

    private static void camera(Minecraft mc, GuiGraphics g, CruiseMissileEntity m, float partialTick, int width, int height) {
        Font font = mc.font;
        long now = mc.level.getGameTime();
        CruiseMissileEntity.Steer s = CruiseMissileControl.predicted != null ? CruiseMissileControl.predicted : m.syncedSteer();
        g.fill(0, 0, width, height, 0x1A6080A0); // cold tint
        for (int y = (int) (now % 3); y < height; y += 3) g.fill(0, y, width, y + 1, 0x10000000);
        vignette(g, width, height);

        double horizontal = Math.sqrt(Mth.square(m.getX() - mc.player.getX()) + Mth.square(m.getZ() - mc.player.getZ()));
        float signal = (float) Mth.clamp(1.0 - horizontal / Math.max(1.0, m.signalRange()), 0.0, 1.0);
        if (signal < 0.25f) noise(g, width, height, (int) ((0.25f - signal) * 2000));

        int cx = width / 2, cy = height / 2;
        boolean armed = s.steps >= CruiseMissileEntity.ARM_STEPS;
        int c = armed ? WHITE : AMBER;
        ladder(g, font, s, cx, cy, height, mc.options.fov().get());
        heading(g, font, s.yaw, cx, 14, c);

        // reticle: open cross and a diamond
        g.fill(cx - 16, cy, cx - 5, cy + 1, c);
        g.fill(cx + 5, cy, cx + 16, cy + 1, c);
        g.fill(cx, cy - 16, cx + 1, cy - 5, c);
        g.fill(cx, cy + 5, cx + 1, cy + 16, c);
        for (int i = 0; i < 4; i++) {
            g.fill(cx - 4 + i, cy - i, cx - 3 + i, cy - i + 1, c);
            g.fill(cx + 3 - i, cy - i, cx + 4 - i, cy - i + 1, c);
            g.fill(cx - 4 + i, cy + i, cx - 3 + i, cy + i + 1, c);
            g.fill(cx + 3 - i, cy + i, cx + 4 - i, cy + i + 1, c);
        }

        float left = Math.max(0, CruiseMissileEntity.LIFETIME_STEPS - s.steps) / 20.0f;
        int groundY = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(m.getX()), Mth.floor(m.getZ()));
        double altitude = m.getY() - groundY;
        double speed = s.speed * 20.0;
        int power = m.getPower();

        RenderSystem.enableBlend();
        int x = 10, y = 30;
        g.drawString(font, text("hud.skyforce.cruise.title", "CRUISE MISSILE"), x, y, CYAN, true);
        y += 12;
        g.drawString(font, text("hud.skyforce.cruise.time", "TIME %s s", String.format("%.1f", left)), x, y, left < 5.0f ? RED : WHITE, true);
        y += 10;
        g.drawString(font, text("hud.skyforce.cruise.speed", "SPD %s m/s", (int) speed), x, y, WHITE, true);
        y += 10;
        g.drawString(font, text("hud.skyforce.cruise.altitude", "ALT %s m", (int) Math.round(altitude)), x, y, altitude < 8.0 ? AMBER : WHITE, true);
        y += 10;
        g.drawString(font, text("hud.skyforce.cruise.distance", "DIST %s m", (int) horizontal), x, y, WHITE, true);
        y += 10;
        g.drawString(font, text("hud.skyforce.cruise.signal", "SIGNAL %s%%", Math.round(signal * 100)), x, y,
                signal < 0.25f && (now / 4) % 2 == 0 ? RED : WHITE, true);
        y += 10;
        g.drawString(font, text("hud.skyforce.cruise.warhead", "WARHEAD %s/5 (%s m)", power,
                Mth.floor(CruiseMissileRemoteItem.radiusFor(power))), x, y, power >= 5 ? RED : AMBER, true);

        // boost fuel gauge (bottom left)
        int gx = 10, gy = height - 70, gw = 90;
        float fuel = Mth.clamp(s.fuel / CruiseMissileEntity.BOOST_FUEL, 0.0f, 1.0f);
        g.fill(gx - 1, gy - 1, gx + gw + 1, gy + 6, 0x90000000);
        g.fill(gx, gy, gx + Math.round(gw * fuel), gy + 5, fuel < 0.2f ? RED : CYAN);
        RenderSystem.enableBlend();
        g.drawString(font, text("hud.skyforce.cruise.boost_fuel", "BOOST"), gx, gy - 11, DIM, true);

        if (s.booster()) {
            big(g, font, text("hud.skyforce.cruise.booster", "BOOSTER"), cx, cy + 40, AMBER, 1.0f);
        } else if (CruiseMissileControl.boosting()) {
            big(g, font, text("hud.skyforce.cruise.boost", "BOOST"), cx, cy + 40, AMBER, 1.0f);
        }
        if (!armed) big(g, font, text("hud.skyforce.cruise.arming", "ARMING"), cx, cy - 46, AMBER, 1.0f);
        if (signal < 0.25f && (now / 6) % 2 == 0) {
            big(g, font, text("hud.skyforce.cruise.signal_weak", "SIGNAL WEAK"), cx, cy - 62, RED, 1.0f);
        }

        // The pilot's body is hurt where he stands.
        if (mc.player.hurtTime > 0) {
            int a = Mth.clamp(mc.player.hurtTime * 14, 0, 160) << 24;
            int t = 6;
            g.fill(0, 0, width, t, a | 0xFF2020);
            g.fill(0, height - t, width, height, a | 0xFF2020);
            g.fill(0, t, t, height - t, a | 0xFF2020);
            g.fill(width - t, t, width, height - t, a | 0xFF2020);
            RenderSystem.enableBlend();
            big(g, font, text("hud.skyforce.cruise.hurt", "YOU ARE UNDER ATTACK"), cx, height - 96, RED, 1.0f);
        }

        Component hint = text("hud.skyforce.cruise.keys", "%s/%s pitch · %s/%s turn · %s boost · %s or right click: detonate · %s: abort",
                mc.options.keyUp.getTranslatedKeyMessage(), mc.options.keyDown.getTranslatedKeyMessage(),
                mc.options.keyLeft.getTranslatedKeyMessage(), mc.options.keyRight.getTranslatedKeyMessage(),
                mc.options.keyJump.getTranslatedKeyMessage(), SkyKeys.FIRE_PRIMARY.getTranslatedKeyMessage(),
                mc.options.keyShift.getTranslatedKeyMessage());
        int hw = font.width(hint);
        g.fill(cx - hw / 2 - 4, height - 50, cx + hw / 2 + 4, height - 38, 0x80000000);
        RenderSystem.enableBlend();
        g.drawCenteredString(font, hint, cx, height - 48, DIM);
    }

    /** Pitch ladder every 10 degrees, rolled with the camera bank, horizon line longer. */
    private static void ladder(GuiGraphics g, Font font, CruiseMissileEntity.Steer s, int cx, int cy, int height, int fov) {
        float pxPerDeg = height / (float) Math.max(30, fov);
        float rollDeg = Mth.clamp(-s.yawRate * 5.0f, -18.0f, 18.0f);
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(rollDeg));
        // Camera pitch > 0 = nose down: the horizon is above the centre.
        for (int deg = -60; deg <= 60; deg += 10) {
            float y = (deg + s.pitch) * pxPerDeg;
            if (Math.abs(y) > height * 0.38f) continue;
            int half = deg == 0 ? 70 : 26;
            int yy = Math.round(-y);
            int colour = deg == 0 ? 0xC0E8F4FF : 0x80A8C8E0;
            g.fill(-half, yy, -10, yy + 1, colour);
            g.fill(10, yy, half, yy + 1, colour);
            if (deg != 0) {
                RenderSystem.enableBlend();
                String label = Integer.toString(deg); // elevation of that line above the horizon
                g.drawString(font, label, half + 3, yy - 4, colour, false);
            }
        }
        g.pose().popPose();
    }

    /** Heading tape: cardinal points and ticks every 15 degrees around the current yaw. */
    private static void heading(GuiGraphics g, Font font, float yaw, int cx, int y, int colour) {
        float heading = Mth.positiveModulo(yaw + 180.0f, 360.0f); // 0 = north, 90 = east (yaw 0 = south, 90 = west)
        int span = 90, half = 110;
        g.fill(cx - half, y + 9, cx + half, y + 10, 0x80A8C8E0);
        for (int d = -span; d <= span; d += 15) {
            float mark = heading + d;
            int snapped = Math.round(mark / 15.0f) * 15;
            float off = snapped - heading;
            int px = cx + Math.round(off / span * half);
            if (Math.abs(px - cx) > half) continue;
            int deg = Math.floorMod(snapped, 360);
            boolean cardinal = deg % 90 == 0;
            g.fill(px, y + (cardinal ? 4 : 6), px + 1, y + 9, 0xC0E8F4FF);
            if (cardinal) {
                RenderSystem.enableBlend();
                String name = switch (deg) {
                    case 0 -> "N";
                    case 90 -> "E";
                    case 180 -> "S";
                    default -> "W";
                };
                g.drawCenteredString(font, name, px, y - 6, colour);
            }
        }
        g.fill(cx, y + 9, cx + 1, y + 14, colour);
    }

    /** Static and the reason for a moment after the picture is lost. */
    private static void lost(Minecraft mc, GuiGraphics g, int width, int height) {
        float k = CruiseMissileControl.lostTicks / (float) CruiseMissileControl.LOST_SCREEN_TICKS;
        g.fill(0, 0, width, height, ((int) (0x90 * k) << 24) | 0x101418);
        noise(g, width, height, (int) (900 * k));
        RenderSystem.enableBlend();
        big(g, mc.font, CruiseMissileControl.lostText, width / 2, height / 2 - 8, RED, 2.0f);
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
            int inset = i * 6, alpha = 0x34 - i * 7;
            if (alpha <= 0) break;
            int color = alpha << 24;
            g.fill(inset, inset, width - inset, inset + 6, color);
            g.fill(inset, height - inset - 6, width - inset, height - inset, color);
            g.fill(inset, inset + 6, inset + 6, height - inset - 6, color);
            g.fill(width - inset - 6, inset + 6, width - inset, height - inset - 6, color);
        }
    }

    /**
     * Signal range the server will give on this client's world (the remote's tooltip): its simulation distance (synced)
     * and the view distance (the effective render distance: never more than the server's, so never an overstatement).
     * {@link CruiseMissileEntity#SIGNAL_RANGE} without a world.
     */
    public static double estimatedSignalRange() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return CruiseMissileEntity.SIGNAL_RANGE;
        return CruiseMissileEntity.signalRange(mc.options.getEffectiveRenderDistance(), mc.level.getServerSimulationDistance());
    }

    private static Component text(String key, String fallback, Object... args) {
        return Component.translatableWithFallback(key, fallback, args);
    }

    /** Centered text drawn {@code scale} times larger. */
    private static void big(GuiGraphics g, Font font, Component text, int x, int y, int color, float scale) {
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0f);
        g.pose().scale(scale, scale, 1.0f);
        g.drawCenteredString(font, text, 0, 0, color);
        g.pose().popPose();
    }

    private CruiseMissileHud() {}
}
