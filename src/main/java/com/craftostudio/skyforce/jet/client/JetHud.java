package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.jet.ControlMode;
import com.craftostudio.skyforce.jet.JetEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/**
 * Compact flight panel (V3), bottom-left, shown only to the pilot of a skyforce jet. Four rows:
 * speed and height above ground; throttle bar, percentage and afterburner tag; gear, control mode and stealth tags;
 * (V4) attitude: pitch above the horizon, bank, and an upside-down tag (loops are allowed).
 * A flashing stall warning sits under the crosshair. Every text has a French fallback, so a missing lang key never
 * shows as a raw key.
 */
public final class JetHud {
    private static final int TEXT = 0xFFB8F5B8;      // HUD green
    private static final int BRIGHT = 0xFFE6FFE6;
    private static final int DIM = 0xFF6E7A6E;
    private static final int AMBER = 0xFFFFC040;
    private static final int FLAME = 0xFFFF8A30;
    private static final int STEALTH = 0xFF8FB8C8;
    private static final int WARNING = 0xFFFF4040;
    private static final int BACKGROUND = 0x90101410;
    private static final int BORDER = 0x60B8F5B8;
    private static final int BAR_BACK = 0xA0303830;
    private static final int MARGIN = 6;
    private static final int PADDING = 3;
    private static final int LINE = 10;
    private static final int GAP = 6;
    private static final int BAR_WIDTH = 34;
    private static final int BAR_HEIGHT = 5;

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null
                || !(mc.player.getVehicle() instanceof JetEntity jet) || jet.getControllingPassenger() != mc.player) {
            return;
        }
        Font font = mc.font;

        int kmh = (int) Math.round(jet.getDeltaMovement().length() * 72.0);  // 1 b/t = 20 m/s
        float throttleValue = jet.getEngineTarget();
        int throttle = Math.round(throttleValue * 100.0f);
        // Altitude = height above the ground (or water) under the jet, from JetEntity's probe (">256" past its range).
        String groundHeight = jet.heightAboveGround >= JetEntity.HUD_PROBE
                ? ">" + (int) JetEntity.HUD_PROBE : Integer.toString((int) Math.floor(jet.heightAboveGround));
        String gearKey = jet.gear >= 0.99f ? "down" : jet.gear <= 0.01f ? "up" : "moving";

        Component speed = Component.translatableWithFallback("skyforce.hud.speed", "VIT %s km/h", kmh);
        Component altitude = Component.translatableWithFallback("skyforce.hud.altitude", "ALT %s m", groundHeight);
        Component throttleText = Component.translatableWithFallback("skyforce.hud.throttle", "GAZ %s %%", throttle);
        Component afterburner = jet.hasAfterburner()
                ? Component.translatableWithFallback("skyforce.hud.afterburner_short", "PC") : null;
        Component gear = Component.translatableWithFallback("skyforce.hud.gear", "TRAIN %s",
                Component.translatableWithFallback("skyforce.hud.gear." + gearKey, gearFallback(gearKey)));
        Component mode = ControlMode.mouseAim
                ? Component.translatableWithFallback("skyforce.hud.mode.mouse", "SOURIS")
                : Component.translatableWithFallback("skyforce.hud.mode.keyboard", "CLAVIER");
        Component stealth = jet.isStealthy() ? Component.translatableWithFallback("skyforce.hud.stealth", "FURTIF") : null;
        // V4 attitude, canonical triple (unambiguous through loops): nose above the horizon (+) or below, bank
        // (+ = right wing down), and a tag when flying upside down.
        int noseUp = Math.round(-jet.getXRot());
        int bankDeg = Math.round(Mth.wrapDegrees(jet.roll));
        boolean inverted = Math.abs(bankDeg) > 90;
        Component pitchText = Component.translatableWithFallback("skyforce.hud.pitch", "TANG %s°",
                (noseUp > 0 ? "+" : "") + noseUp);
        Component bankText = Component.translatableWithFallback("skyforce.hud.bank", "INCL %s°", bankDeg);
        Component invertedTag = Component.translatableWithFallback("skyforce.hud.inverted", "DOS");

        int row1 = font.width(speed) + GAP + font.width(altitude);
        int row2 = BAR_WIDTH + 4 + font.width(throttleText) + (afterburner != null ? GAP + font.width(afterburner) : 0);
        int row3 = font.width(gear) + GAP + font.width(mode) + (stealth != null ? GAP + font.width(stealth) : 0);
        int row4 = font.width(pitchText) + GAP + font.width(bankText) + GAP + font.width(invertedTag);  // room for the tag
        int boxW = Math.max(Math.max(row1, row4), Math.max(row2, row3)) + PADDING * 2;
        int boxH = 4 * LINE + PADDING * 2 - 1;
        int x = MARGIN;
        // Bottom-left corner, clear of the centre column: hotbar (±91) and IA's mini-HUD speed readout (from centre - 100).
        // Too narrow: lifted above everything stacked over the hotbar (vanilla bars, IA's vehicle hearts), as ForgeGui
        // counted it this frame (this overlay renders last). The weapon panel stays bottom-right.
        boolean besideHotbar = x + boxW + 4 <= width / 2 - 100;
        int y = height - boxH - (besideHotbar ? MARGIN : Math.max(gui.leftHeight, gui.rightHeight) + 2);

        g.fill(x, y, x + boxW, y + boxH, BACKGROUND);
        g.fill(x, y, x + boxW, y + 1, BORDER);
        g.fill(x, y + boxH - 1, x + boxW, y + boxH, BORDER);

        int tx = x + PADDING;
        int ty = y + PADDING;
        // Row 1: speed, height above ground
        g.drawString(font, speed, tx, ty, BRIGHT, true);
        g.drawString(font, altitude, tx + font.width(speed) + GAP, ty, TEXT, true);

        // Row 2: throttle bar + % + afterburner tag
        ty += LINE;
        boolean burning = jet.isAfterburnerActive();
        int barColor = burning ? FLAME : throttle >= 100 ? AMBER : TEXT;
        int barY = ty + 1;
        g.fill(tx, barY, tx + BAR_WIDTH, barY + BAR_HEIGHT, BAR_BACK);
        g.fill(tx, barY, tx + Math.round(BAR_WIDTH * Math.min(1.0f, throttleValue)), barY + BAR_HEIGHT, barColor);
        int cx = tx + BAR_WIDTH + 4;
        g.drawString(font, throttleText, cx, ty, throttle >= 100 ? AMBER : TEXT, true);
        if (afterburner != null) {
            g.drawString(font, afterburner, cx + font.width(throttleText) + GAP, ty, burning ? FLAME : DIM, true);
        }

        // Row 3: gear, control mode, stealth
        ty += LINE;
        g.drawString(font, gear, tx, ty, "moving".equals(gearKey) ? AMBER : TEXT, true);
        cx = tx + font.width(gear) + GAP;
        g.drawString(font, mode, cx, ty, DIM, true);
        if (stealth != null) {
            g.drawString(font, stealth, cx + font.width(mode) + GAP, ty, STEALTH, true);
        }

        // Row 4: attitude (pitch, bank, inverted tag)
        ty += LINE;
        g.drawString(font, pitchText, tx, ty, TEXT, true);
        cx = tx + font.width(pitchText) + GAP;
        g.drawString(font, bankText, cx, ty, inverted ? AMBER : TEXT, true);
        if (inverted) {
            g.drawString(font, invertedTag, cx + font.width(bankText) + GAP, ty, AMBER, true);
        }

        // Stall warning: flashing, just under the crosshair where the pilot looks
        if (jet.isStalling() && (jet.tickCount / 5) % 2 == 0) {
            g.drawCenteredString(font, Component.translatableWithFallback("skyforce.hud.stall", "DÉCROCHAGE !"),
                    width / 2, height / 2 + 14, WARNING);
        }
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
