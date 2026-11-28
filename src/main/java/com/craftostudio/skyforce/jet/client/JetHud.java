package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.jet.ControlMode;
import com.craftostudio.skyforce.jet.JetEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import java.util.ArrayList;
import java.util.List;

/** Flight panel, bottom-left, shown only to the pilot of a skyforce jet. The first line names the jet. */
public final class JetHud {
    private static final int TITLE = 0xFFE6FFE6;
    private static final int TEXT = 0xFFB8F5B8;      // HUD green
    private static final int DIM = 0xFF6E7A6E;
    private static final int AMBER = 0xFFFFC040;
    private static final int FLAME = 0xFFFF8A30;
    private static final int STEALTH = 0xFF8FB8C8;
    private static final int WARNING = 0xFFFF4040;
    private static final int BACKGROUND = 0x90101410;
    private static final int BORDER = 0x60B8F5B8;
    private static final int MARGIN = 6;
    private static final int PADDING = 4;
    private static final int LINE = 10;

    private record Line(Component text, int color) {}

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null
                || !(mc.player.getVehicle() instanceof JetEntity jet) || jet.getControllingPassenger() != mc.player) {
            return;
        }
        Font font = mc.font;

        int kmh = (int) Math.round(jet.getDeltaMovement().length() * 72.0);  // 1 b/t = 20 m/s
        int throttle = Math.round(jet.getEngineTarget() * 100.0f);
        String gearKey = jet.gear >= 0.99f ? "down" : jet.gear <= 0.01f ? "up" : "moving";
        // Altitude = height above the ground (or water) under the jet, from JetEntity's probe (">256" past its range).
        // Sea-level altitude follows dimmed: the client only knows the default sea level, 63.
        String groundHeight = jet.heightAboveGround >= JetEntity.HUD_PROBE
                ? ">" + (int) JetEntity.HUD_PROBE : Integer.toString((int) Math.floor(jet.heightAboveGround));
        int seaLevelAltitude = (int) Math.floor(jet.getY()) - jet.level().getSeaLevel();

        List<Line> lines = new ArrayList<>(9);
        lines.add(new Line(jet.getType().getDescription(), TITLE));  // entity.skyforce.<id>
        lines.add(new Line(Component.translatable("skyforce.hud.speed", kmh), TEXT));
        lines.add(new Line(Component.translatable("skyforce.hud.altitude", groundHeight), TEXT));
        lines.add(new Line(Component.translatableWithFallback("skyforce.hud.altitude_msl", "MSL %s m", seaLevelAltitude), DIM));
        lines.add(new Line(Component.translatable("skyforce.hud.throttle", throttle), throttle >= 100 ? AMBER : TEXT));
        if (jet.hasAfterburner()) {
            lines.add(new Line(Component.translatable("skyforce.hud.afterburner"), jet.isAfterburnerActive() ? FLAME : DIM));
        }
        lines.add(new Line(Component.translatable("skyforce.hud.gear", Component.translatable("skyforce.hud.gear." + gearKey)),
                "moving".equals(gearKey) ? AMBER : TEXT));
        lines.add(new Line(Component.translatable("skyforce.hud.mode", Component.translatable(ControlMode.mouseAim
                ? "skyforce.hud.mode.mouse" : "skyforce.hud.mode.keyboard")), TEXT));
        if (jet.isStealthy()) {
            lines.add(new Line(Component.translatableWithFallback("skyforce.hud.stealth", "STEALTH"), STEALTH));
        }

        int textWidth = 0;
        for (Line line : lines) {
            textWidth = Math.max(textWidth, font.width(line.text()));
        }
        int boxW = textWidth + PADDING * 2;
        int boxH = lines.size() * LINE + PADDING * 2 - 1;
        int x = MARGIN;
        // Bottom-left corner, clear of the centre column: hotbar (±91) and IA's mini-HUD speed readout (from centre - 100).
        // Too narrow: lifted above everything stacked over the hotbar (vanilla bars, IA's vehicle hearts), as ForgeGui
        // counted it this frame (this overlay renders last). The weapon panel stays bottom-right.
        boolean besideHotbar = x + boxW + 4 <= width / 2 - 100;
        int y = height - boxH - (besideHotbar ? MARGIN : Math.max(gui.leftHeight, gui.rightHeight) + 2);

        g.fill(x, y, x + boxW, y + boxH, BACKGROUND);
        g.fill(x, y, x + boxW, y + 1, BORDER);
        g.fill(x, y + boxH - 1, x + boxW, y + boxH, BORDER);
        // Thin rule under the title
        g.fill(x + PADDING, y + PADDING + LINE - 1, x + boxW - PADDING, y + PADDING + LINE, BORDER);
        int ty = y + PADDING;
        for (Line line : lines) {
            g.drawString(font, line.text(), x + PADDING, ty, line.color(), true);
            ty += LINE;
        }

        // Stall warning: flashing, just under the crosshair where the pilot looks
        if (jet.isStalling() && (jet.tickCount / 5) % 2 == 0) {
            g.drawCenteredString(font, Component.translatable("skyforce.hud.stall"), width / 2, height / 2 + 14, WARNING);
        }
    }

    private JetHud() {}
}
