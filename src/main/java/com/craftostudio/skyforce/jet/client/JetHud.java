package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.jet.ControlMode;
import com.craftostudio.skyforce.jet.JetEntity;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/**
 * Fighter HUD (V6), shown only to the pilot of a skyforce jet. Green 1 px symbology:
 * <ul>
 *   <li>centre: pitch ladder (turns with the bank), horizon, fixed waterline and the flight path marker (where the
 *   jet actually goes);</li>
 *   <li>tapes: speed left, altitude right (with the radar height under it), heading top;</li>
 *   <li>bottom-left panel: throttle bar + afterburner tag, gear / control mode / stealth, G meter, attitude;</li>
 *   <li>warnings under the ladder: stall, pull up, hull damage.</li>
 * </ul>
 * Every text has a French fallback, so a missing lang key never shows as a raw key. All texts have drop shadows.
 */
public final class JetHud {
    private static final int TEXT = 0xFFB8F5B8;      // HUD green
    private static final int HUD = 0xFF7CFF8A;       // symbology green
    private static final int HUD_DIM = 0xC05FD06A;
    private static final int BRIGHT = 0xFFE6FFE6;
    private static final int DIM = 0xFF6E7A6E;
    private static final int AMBER = 0xFFFFC040;
    private static final int FLAME = 0xFFFF8A30;
    private static final int STEALTH = 0xFF8FB8C8;
    private static final int WARNING = 0xFFFF4040;
    private static final int BACKGROUND = 0xA0081008;
    private static final int BORDER = 0x707CFF8A;
    private static final int BOX = 0xC0040A04;
    private static final int TAPE_BACK = 0x50000000;
    private static final int BAR_BACK = 0xA0303830;
    private static final int MARGIN = 6;
    private static final int PADDING = 4;
    private static final int LINE = 10;
    private static final int GAP = 6;
    private static final int BAR_WIDTH = 34;
    private static final int BAR_HEIGHT = 5;
    private static final int TAPE_HALF = 50;         // tape half-height, px
    private static final float MAX_G = 9.0f;

    // G meter, sampled once per jet tick from the velocity change
    private static int gJet = -1, gTick;
    private static Vec3 gVelocity = Vec3.ZERO;
    private static float gNow = 1.0f, gMax = 1.0f;

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null
                || !(mc.player.getVehicle() instanceof JetEntity jet) || jet.getControllingPassenger() != mc.player) {
            return;
        }
        Font font = mc.font;
        Vec3 velocity = jet.getDeltaMovement();
        sampleG(jet, velocity);

        float noseUp = -Mth.lerp(partialTick, jet.xRotO, jet.getXRot());
        float bank = Mth.wrapDegrees(jet.getRoll(partialTick));
        float yaw = Mth.rotLerp(partialTick, jet.yRotO, jet.getYRot());
        int cx = width / 2, cy = height / 2;
        float ppd = height / (float) Math.max(30, mc.options.fov().get()); // GUI px per degree of view
        int clip = Math.max(40, Math.min(80, height / 4 - 10));             // ladder half-height

        ladder(g, font, cx, cy, clip, noseUp, bank, yaw, ppd, velocity);
        waterline(g, cx, cy);

        int kmh = (int) Math.round(velocity.length() * 72.0);  // 1 b/t = 20 m/s
        int tapeX = Math.min(110, width / 2 - 70);
        speedTape(g, font, cx - tapeX, cy, kmh, jet.isAfterburnerActive());
        altitudeTape(g, font, cx + tapeX, cy, jet.getY(), jet.heightAboveGround, jet.gear >= 0.99f);
        headingTape(g, font, cx, Math.max(4, cy - clip - 34), Mth.positiveModulo(yaw + 180.0f, 360.0f));

        panel(gui, g, font, jet, width, height, noseUp, bank);
        warnings(g, font, jet, cx, cy + clip + 10, velocity);
    }

    // ---------------------------------------------------------------- centre: ladder, FPM, waterline

    private static void ladder(GuiGraphics g, Font font, int cx, int cy, int clip, float noseUp, float bank, float yaw,
                               float ppd, Vec3 v) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0f);
        g.pose().mulPose(Axis.ZP.rotationDegrees(-bank)); // right wing down: the horizon tilts the other way
        for (int p = -90; p <= 90; p += 10) {
            int y = Math.round((noseUp - p) * ppd);
            if (Math.abs(y) > clip) continue;
            if (p == 0) {
                g.fill(-90, y, -16, y + 1, HUD);
                g.fill(16, y, 90, y + 1, HUD);
                continue;
            }
            int c = HUD_DIM;
            if (p > 0) {
                g.fill(-46, y, -16, y + 1, c);
                g.fill(16, y, 46, y + 1, c);
                g.fill(-46, y, -45, y + 4, c);  // end ticks point to the horizon
                g.fill(45, y, 46, y + 4, c);
            } else {
                for (int x = 16; x < 46; x += 7) { // dashed below the horizon
                    g.fill(-x - 4, y, -x, y + 1, c);
                    g.fill(x, y, x + 4, y + 1, c);
                }
                g.fill(-46, y - 3, -45, y + 1, c);
                g.fill(45, y - 3, 46, y + 1, c);
            }
            String s = Integer.toString(Math.abs(p));
            g.drawString(font, s, -49 - font.width(s), y - 3, c, true);
            g.drawString(font, s, 49, y - 3, c, true);
        }
        // Flight path marker: the velocity direction relative to the nose
        if (v.lengthSqr() > 0.0025) {
            float vp = (float) Math.toDegrees(Math.atan2(v.y, Math.sqrt(v.x * v.x + v.z * v.z)));
            float vy = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
            int x = Math.round(Mth.clamp(Mth.wrapDegrees(vy - yaw) * ppd, -clip, clip));
            int y = Math.round(Mth.clamp((noseUp - vp) * ppd, -clip, clip));
            g.fill(x - 2, y - 4, x + 3, y - 3, HUD);
            g.fill(x - 2, y + 3, x + 3, y + 4, HUD);
            g.fill(x - 4, y - 2, x - 3, y + 3, HUD);
            g.fill(x + 3, y - 2, x + 4, y + 3, HUD);
            g.fill(x - 3, y - 3, x - 2, y - 2, HUD);
            g.fill(x + 2, y - 3, x + 3, y - 2, HUD);
            g.fill(x - 3, y + 2, x - 2, y + 3, HUD);
            g.fill(x + 2, y + 2, x + 3, y + 3, HUD);
            g.fill(x - 11, y, x - 4, y + 1, HUD);
            g.fill(x + 4, y, x + 11, y + 1, HUD);
            g.fill(x, y - 8, x + 1, y - 4, HUD);
        }
        g.pose().popPose();
    }

    /** Fixed "W" gun cross: where the nose points. */
    private static void waterline(GuiGraphics g, int cx, int cy) {
        g.fill(cx - 16, cy, cx - 8, cy + 1, HUD);
        g.fill(cx - 8, cy, cx - 7, cy + 4, HUD);
        g.fill(cx - 7, cy + 3, cx - 3, cy + 4, HUD);
        g.fill(cx + 8, cy, cx + 16, cy + 1, HUD);
        g.fill(cx + 7, cy, cx + 8, cy + 4, HUD);
        g.fill(cx + 3, cy + 3, cx + 7, cy + 4, HUD);
    }

    // ---------------------------------------------------------------- tapes

    /** Speed tape, right edge at {@code right}: 2 km/h per px, ticks every 10, labels every 50. */
    private static void speedTape(GuiGraphics g, Font font, int right, int cy, int kmh, boolean burning) {
        int left = right - 30;
        g.fill(left, cy - TAPE_HALF, right, cy + TAPE_HALF, TAPE_BACK);
        g.fill(right - 1, cy - TAPE_HALF, right, cy + TAPE_HALF, HUD_DIM);
        g.enableScissor(left - 8, cy - TAPE_HALF, right + 1, cy + TAPE_HALF);
        int lo = (kmh - 2 * TAPE_HALF) / 10 * 10 - 10;
        for (int s = Math.max(0, lo); s <= kmh + 2 * TAPE_HALF; s += 10) {
            int y = cy - Math.round((s - kmh) * 0.5f);
            boolean major = s % 50 == 0;
            g.fill(right - (major ? 6 : 3), y, right, y + 1, HUD_DIM);
            if (major) {
                String t = Integer.toString(s);
                g.drawString(font, t, right - 8 - font.width(t), y - 3, HUD_DIM, true);
            }
        }
        g.disableScissor();
        readout(g, font, right - 1, cy, Integer.toString(kmh), true, burning ? FLAME : BRIGHT);
        Component unit = Component.translatableWithFallback("skyforce.hud.tape.speed", "KM/H");
        g.drawString(font, unit, right - font.width(unit), cy - TAPE_HALF - 10, TEXT, true);
        if (burning) {
            Component ab = Component.translatableWithFallback("skyforce.hud.afterburner_short", "PC");
            g.drawString(font, ab, right - font.width(ab), cy + TAPE_HALF + 2, FLAME, true);
        }
    }

    /** Altitude tape, left edge at {@code left}: 2 px per m, ticks every 5, labels every 20; radar height under it. */
    private static void altitudeTape(GuiGraphics g, Font font, int left, int cy, double y, double radar, boolean gearDown) {
        int right = left + 30;
        int alt = (int) Math.floor(y);
        g.fill(left, cy - TAPE_HALF, right, cy + TAPE_HALF, TAPE_BACK);
        g.fill(left, cy - TAPE_HALF, left + 1, cy + TAPE_HALF, HUD_DIM);
        g.enableScissor(left, cy - TAPE_HALF, right + 8, cy + TAPE_HALF);
        int lo = Math.floorDiv(alt - TAPE_HALF / 2, 5) * 5 - 5;
        for (int a = lo; a <= alt + TAPE_HALF / 2 + 5; a += 5) {
            int ty = cy - (int) Math.round((a - y) * 2.0);
            boolean major = Math.floorMod(a, 20) == 0;
            g.fill(left, ty, left + (major ? 6 : 3), ty + 1, HUD_DIM);
            if (major) g.drawString(font, Integer.toString(a), left + 8, ty - 3, HUD_DIM, true);
        }
        g.disableScissor();
        readout(g, font, left + 1, cy, Integer.toString(alt), false, BRIGHT);
        Component label = Component.translatableWithFallback("skyforce.hud.tape.altitude", "ALT");
        g.drawString(font, label, left, cy - TAPE_HALF - 10, TEXT, true);
        String r = radar >= JetEntity.HUD_PROBE ? ">" + (int) JetEntity.HUD_PROBE : Integer.toString((int) Math.floor(radar));
        boolean low = radar < 15.0 && !gearDown;
        g.drawString(font, Component.translatableWithFallback("skyforce.hud.radar_alt", "H %s", r),
                left, cy + TAPE_HALF + 2, low ? AMBER : TEXT, true);
    }

    /** Boxed value with a pointer toward the tape edge {@code x}. */
    private static void readout(GuiGraphics g, Font font, int x, int cy, String value, boolean pointRight, int color) {
        int w = Math.max(24, font.width(value) + 6);
        int x0 = pointRight ? x - 4 - w : x + 4, x1 = x0 + w;
        g.fill(x0, cy - 6, x1, cy + 7, BOX);
        g.renderOutline(x0, cy - 6, w, 13, HUD);
        int tip = pointRight ? x1 : x0 - 1;
        for (int i = 0; i < 4; i++) { // little arrow head toward the tape
            int px = pointRight ? tip + i : tip - i;
            g.fill(px, cy - 3 + i, px + 1, cy + 4 - i, HUD);
        }
        g.drawString(font, value, x0 + (w - font.width(value)) / 2, cy - 3, color, true);
    }

    /** Heading tape centred on {@code cx}: 2 px per degree, ticks every 5, labels every 30 with cardinals. */
    private static void headingTape(GuiGraphics g, Font font, int cx, int top, float heading) {
        int half = 64;
        g.fill(cx - half, top, cx + half, top + 16, TAPE_BACK);
        g.fill(cx - half, top + 15, cx + half, top + 16, HUD_DIM);
        g.enableScissor(cx - half, top, cx + half, top + 16);
        int lo = (int) Math.floor((heading - 36) / 5.0f) * 5;
        for (int d = lo; d <= heading + 36; d += 5) {
            int x = cx + Math.round((d - heading) * 2.0f);
            int dd = Math.floorMod(d, 360);
            boolean major = dd % 10 == 0;
            g.fill(x, top + (major ? 11 : 13), x + 1, top + 15, HUD_DIM);
            if (dd % 30 == 0) {
                Component t = cardinal(dd);
                g.drawString(font, t, x - font.width(t) / 2 + 1, top + 2, dd % 90 == 0 ? TEXT : HUD_DIM, true);
            }
        }
        g.disableScissor();
        String h = String.format("%03d", Math.round(heading) % 360);
        int w = font.width(h) + 6;
        g.fill(cx - w / 2, top + 17, cx - w / 2 + w, top + 28, BOX);
        g.renderOutline(cx - w / 2, top + 17, w, 11, HUD);
        g.fill(cx, top + 14, cx + 1, top + 17, HUD);
        g.drawString(font, h, cx - w / 2 + 3, top + 19, BRIGHT, true);
    }

    private static Component cardinal(int deg) {
        return switch (deg) {
            case 0 -> Component.translatableWithFallback("skyforce.hud.cardinal.n", "N");
            case 90 -> Component.translatableWithFallback("skyforce.hud.cardinal.e", "E");
            case 180 -> Component.translatableWithFallback("skyforce.hud.cardinal.s", "S");
            case 270 -> Component.translatableWithFallback("skyforce.hud.cardinal.w", "O");
            default -> Component.literal(Integer.toString(deg / 10));
        };
    }

    // ---------------------------------------------------------------- bottom-left panel

    private static void panel(ForgeGui gui, GuiGraphics g, Font font, JetEntity jet, int width, int height,
                              float noseUpF, float bankF) {
        float throttleValue = jet.getEngineTarget();
        int throttle = Math.round(throttleValue * 100.0f);
        String gearKey = jet.gear >= 0.99f ? "down" : jet.gear <= 0.01f ? "up" : "moving";

        Component throttleText = Component.translatableWithFallback("skyforce.hud.throttle", "GAZ %s %%", throttle);
        Component afterburner = jet.hasAfterburner()
                ? Component.translatableWithFallback("skyforce.hud.afterburner_short", "PC") : null;
        Component gear = Component.translatableWithFallback("skyforce.hud.gear", "TRAIN %s",
                Component.translatableWithFallback("skyforce.hud.gear." + gearKey, gearFallback(gearKey)));
        Component mode = ControlMode.mouseAim
                ? Component.translatableWithFallback("skyforce.hud.mode.mouse", "SOURIS")
                : Component.translatableWithFallback("skyforce.hud.mode.keyboard", "CLAVIER");
        Component stealth = jet.isStealthy() ? Component.translatableWithFallback("skyforce.hud.stealth", "FURTIF") : null;
        Component gText = Component.translatableWithFallback("skyforce.hud.g", "G %s", String.format("%.1f", gNow));
        Component gMaxText = Component.translatableWithFallback("skyforce.hud.g_max", "MAX %s", String.format("%.1f", gMax));
        // Attitude, canonical triple (unambiguous through loops): nose above the horizon (+), bank, upside-down tag.
        int noseUp = Math.round(noseUpF);
        int bankDeg = Math.round(bankF);
        boolean inverted = Math.abs(bankDeg) > 90;
        Component pitchText = Component.translatableWithFallback("skyforce.hud.pitch", "TANG %s°",
                (noseUp > 0 ? "+" : "") + noseUp);
        Component bankText = Component.translatableWithFallback("skyforce.hud.bank", "INCL %s°", bankDeg);
        Component invertedTag = Component.translatableWithFallback("skyforce.hud.inverted", "DOS");

        int row1 = BAR_WIDTH + 4 + font.width(throttleText) + (afterburner != null ? GAP + font.width(afterburner) : 0);
        int row2 = font.width(gear) + GAP + font.width(mode) + (stealth != null ? GAP + font.width(stealth) : 0);
        int row3 = BAR_WIDTH + 4 + font.width(gText) + GAP + font.width(gMaxText);
        int row4 = font.width(pitchText) + GAP + font.width(bankText) + GAP + font.width(invertedTag);
        int boxW = Math.max(Math.max(row1, row4), Math.max(row2, row3)) + PADDING * 2;
        int boxH = 4 * LINE + PADDING * 2 - 1;
        int x = MARGIN;
        // Bottom-left corner, clear of the centre column: hotbar (±91) and IA's mini-HUD speed readout (from centre - 100).
        // Too narrow: lifted above everything stacked over the hotbar (vanilla bars, IA's vehicle hearts), as ForgeGui
        // counted it this frame (this overlay renders last). The weapon panel stays bottom-right.
        boolean besideHotbar = x + boxW + 4 <= width / 2 - 100;
        int y = height - boxH - (besideHotbar ? MARGIN : Math.max(gui.leftHeight, gui.rightHeight) + 2);
        bezel(g, x, y, boxW, boxH);

        int tx = x + PADDING;
        int ty = y + PADDING;
        // Row 1: throttle bar + % + afterburner tag
        boolean burning = jet.isAfterburnerActive();
        bar(g, tx, ty + 1, Math.min(1.0f, throttleValue), burning ? FLAME : throttle >= 100 ? AMBER : TEXT);
        int cx = tx + BAR_WIDTH + 4;
        g.drawString(font, throttleText, cx, ty, throttle >= 100 ? AMBER : TEXT, true);
        if (afterburner != null) {
            g.drawString(font, afterburner, cx + font.width(throttleText) + GAP, ty, burning ? FLAME : DIM, true);
        }

        // Row 2: gear, control mode, stealth
        ty += LINE;
        g.drawString(font, gear, tx, ty, "moving".equals(gearKey) ? AMBER : "down".equals(gearKey) ? BRIGHT : TEXT, true);
        cx = tx + font.width(gear) + GAP;
        g.drawString(font, mode, cx, ty, DIM, true);
        if (stealth != null) {
            g.drawString(font, stealth, cx + font.width(mode) + GAP, ty, STEALTH, true);
        }

        // Row 3: G meter
        ty += LINE;
        int gColor = gNow >= 8.0f ? WARNING : gNow >= 6.0f ? AMBER : TEXT;
        bar(g, tx, ty + 1, Math.min(1.0f, gNow / MAX_G), gColor);
        g.drawString(font, gText, tx + BAR_WIDTH + 4, ty, gColor, true);
        g.drawString(font, gMaxText, tx + BAR_WIDTH + 4 + font.width(gText) + GAP, ty, DIM, true);

        // Row 4: attitude (pitch, bank, inverted tag)
        ty += LINE;
        g.drawString(font, pitchText, tx, ty, TEXT, true);
        cx = tx + font.width(pitchText) + GAP;
        g.drawString(font, bankText, cx, ty, inverted ? AMBER : TEXT, true);
        if (inverted) {
            g.drawString(font, invertedTag, cx + font.width(bankText) + GAP, ty, AMBER, true);
        }
    }

    /** Dark panel with a thin frame and brighter corner brackets. */
    static void bezel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, BACKGROUND);
        g.renderOutline(x, y, w, h, BORDER);
        int c = HUD, l = 5;
        g.fill(x, y, x + l, y + 1, c);              g.fill(x, y, x + 1, y + l, c);
        g.fill(x + w - l, y, x + w, y + 1, c);      g.fill(x + w - 1, y, x + w, y + l, c);
        g.fill(x, y + h - 1, x + l, y + h, c);      g.fill(x, y + h - l, x + 1, y + h, c);
        g.fill(x + w - l, y + h - 1, x + w, y + h, c); g.fill(x + w - 1, y + h - l, x + w, y + h, c);
    }

    private static void bar(GuiGraphics g, int x, int y, float fill, int color) {
        g.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, BAR_BACK);
        g.fill(x, y, x + Math.round(BAR_WIDTH * Math.max(0.0f, fill)), y + BAR_HEIGHT, color);
        for (int i = 1; i < 4; i++) g.fill(x + BAR_WIDTH * i / 4, y, x + BAR_WIDTH * i / 4 + 1, y + BAR_HEIGHT, 0x60000000);
    }

    // ---------------------------------------------------------------- warnings

    private static void warnings(GuiGraphics g, Font font, JetEntity jet, int cx, int y, Vec3 v) {
        boolean blink = (jet.tickCount / 5) % 2 == 0;
        // Pull up: under 3 s to the ground at the current sink rate, gear up
        boolean pullUp = v.y < -0.3 && jet.heightAboveGround < JetEntity.HUD_PROBE
                && jet.heightAboveGround / -v.y < 60.0 && jet.gear < 0.99f;
        double land = jet.autoLandDistance();
        if (land >= 0.0) {
            g.drawCenteredString(font, Component.translatableWithFallback("skyforce.hud.autoland", "AUTO-LAND %s m",
                    (int) land), cx, y, BRIGHT);
            y += 14;
        }
        if (jet.isStalling()) {
            if (blink) warning(g, font, Component.translatableWithFallback("skyforce.hud.stall", "DÉCROCHAGE !"), cx, y);
            y += 14;
        }
        if (pullUp) {
            if (blink) warning(g, font, Component.translatableWithFallback("skyforce.hud.pull_up", "REDRESSEZ !"), cx, y);
            y += 14;
        }
        if (jet.getHealth() < 0.3f && (jet.tickCount / 10) % 2 == 0) {
            warning(g, font, Component.translatableWithFallback("skyforce.hud.damage", "AVARIE"), cx, y);
        }
    }

    private static void warning(GuiGraphics g, Font font, Component text, int cx, int y) {
        int w = font.width(text) + 8;
        g.fill(cx - w / 2, y - 2, cx + w / 2, y + 10, 0xA0300000);
        g.renderOutline(cx - w / 2, y - 2, w / 2 * 2, 12, WARNING);
        g.drawCenteredString(font, text, cx, y, WARNING);
    }

    private static void sampleG(JetEntity jet, Vec3 v) {
        if (jet.getId() != gJet) {
            gJet = jet.getId();
            gTick = jet.tickCount;
            gVelocity = v;
            gNow = gMax = 1.0f;
            return;
        }
        if (jet.tickCount == gTick) return;
        int dt = Math.max(1, jet.tickCount - gTick);
        // b/t per tick -> m/s^2 (x 20 x 20); the felt load adds the 1 g that holds the jet up
        Vec3 a = v.subtract(gVelocity).scale(400.0 / dt);
        float load = (float) (a.add(0.0, 9.81, 0.0).length() / 9.81);
        gNow = Mth.clamp(gNow + (load - gNow) * 0.3f, 0.0f, 12.0f);
        gMax = Math.max(gMax, gNow);
        gTick = jet.tickCount;
        gVelocity = v;
    }

    private static String gearFallback(String key) {
        return switch (key) {
            case "down" -> "SORTI";
            case "up" -> "RENTRÉ";
            default -> "EN MOUVEMENT";
        };
    }

    private JetHud() {}
}
