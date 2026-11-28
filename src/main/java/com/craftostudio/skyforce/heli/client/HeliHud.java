package com.craftostudio.skyforce.heli.client;

import com.craftostudio.skyforce.heli.FrelonEntity;
import immersive_aircraft.client.FallbackKeyMapping;
import immersive_aircraft.client.KeyBindings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Helicopter panel, bottom-left (the weapon panel is bottom-right, the minimap top-right), shown to both crew seats:
 * name, speed, height above ground, vertical speed, heading, rotor power with a bar, and the flight state
 * (landed / spooling / hover hold). Sink-rate warning under the crosshair. Same placement rules as the jet panel.
 * Every text is translatable; the English fallbacks only show if a lang file lacks the key (never a raw key).
 */
public final class HeliHud {
    private static final int TITLE = 0xFFE6FFE6;
    private static final int TEXT = 0xFFB8F5B8;      // HUD green
    private static final int DIM = 0xFF6E7A6E;
    private static final int AMBER = 0xFFFFC040;
    private static final int HOLD = 0xFF8FD8E8;
    private static final int WARNING = 0xFFFF4040;
    private static final int BACKGROUND = 0x90101410;
    private static final int BORDER = 0x60B8F5B8;
    private static final int BAR_BACK = 0xFF303830;
    private static final int MARGIN = 6;
    private static final int PADDING = 4;
    private static final int LINE = 10;
    private static final int BAR_WIDTH = 30;
    private static final String[] CARDINALS = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};

    private static final double SINK_WARNING = -0.55;  // b/t
    private static final double SINK_WARNING_HEIGHT = 16.0;

    private record Line(Component text, int color, float bar) {}  // bar < 0: none

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !(mc.player.getVehicle() instanceof FrelonEntity heli)) {
            return;
        }
        Font font = mc.font;
        boolean pilot = heli.getControllingPassenger() == mc.player;

        int kmh = (int) Math.round(heli.visualSpeed * 72.0);  // 1 b/t = 20 m/s
        String groundHeight = heli.heightAboveGround >= FrelonEntity.HUD_PROBE
                ? ">" + (int) FrelonEntity.HUD_PROBE : Integer.toString((int) Math.floor(heli.heightAboveGround));
        double vy = heli.visualVerticalSpeed;
        String vario = String.format(Locale.ROOT, "%+.1f", vy * 20.0);
        int heading = Math.floorMod(Math.round(heli.getYRot()) + 180, 360);  // yaw 180 = north
        String cardinal = CARDINALS[Math.floorMod(Math.round(heading / 45.0f), 8)];
        float rotor = heli.getRotorPower(partialTick);
        int rotorPct = Math.round(rotor * 100.0f);
        boolean landed = heli.isLanded();
        boolean starved = heli.isRotorStarved();

        List<Line> lines = new ArrayList<>(8);
        lines.add(new Line(tr(heli.getType().getDescriptionId(), "Frelon"), TITLE, -1));  // entity.skyforce.frelon
        lines.add(new Line(tr("skyforce.hud.speed", "SPEED %s km/h", kmh), TEXT, -1));
        lines.add(new Line(tr("skyforce.hud.altitude", "ALTITUDE %s m", groundHeight), TEXT, -1));
        int varioColor = vy < SINK_WARNING ? WARNING : vy < -0.3 ? AMBER : TEXT;
        lines.add(new Line(tr("skyforce.hud.heli.vertical_speed", "V/S %s m/s", vario), varioColor, -1));
        lines.add(new Line(tr("skyforce.hud.heli.heading", "HDG %s° %s", String.format(Locale.ROOT, "%03d", heading),
                tr("skyforce.hud.heli.cardinal." + cardinal, cardinal.toUpperCase(Locale.ROOT))), TEXT, -1));

        int rotorColor = starved && rotor > 0.0f ? WARNING
                : rotor < FrelonEntity.LIFTOFF_ROTOR ? (rotor > 0.0f ? AMBER : DIM) : TEXT;
        lines.add(new Line(tr("skyforce.hud.heli.rotor", "ROTOR %s %%", rotorPct), rotorColor, rotor));

        // Flight state
        if (starved) {
            lines.add(new Line(tr("skyforce.hud.heli.rotor_out", "ENGINE OUT"), WARNING, -1));
        } else if (landed && rotor < FrelonEntity.LIFTOFF_ROTOR) {
            lines.add(new Line(tr("skyforce.hud.heli.spooling", "ROTOR SPOOLING UP..."), AMBER, -1));
        } else if (landed) {
            lines.add(new Line(pilot
                    ? tr("skyforce.hud.heli.takeoff_hint", "%s: TAKE OFF", climbKeyName())
                    : tr("skyforce.hud.heli.landed", "LANDED"), TEXT, -1));
        } else if (pilot && heli.isHoverHold()) {
            lines.add(new Line(tr("skyforce.hud.heli.hover", "AUTO HOVER"), HOLD, -1));
        }

        int textWidth = 0;
        for (Line line : lines) {
            textWidth = Math.max(textWidth, font.width(line.text()) + (line.bar() >= 0.0f ? BAR_WIDTH + 6 : 0));
        }
        int boxW = textWidth + PADDING * 2;
        int boxH = lines.size() * LINE + PADDING * 2 - 1;
        int x = MARGIN;
        // Bottom-left corner, clear of the centre column: hotbar (±91) and IA's mini-HUD speed readout (from centre - 100).
        // Too narrow: lifted above everything stacked over the hotbar (vanilla bars, IA's vehicle hearts), as ForgeGui
        // counted it this frame (this overlay renders last).
        boolean besideHotbar = x + boxW + 4 <= width / 2 - 100;
        int y = height - boxH - (besideHotbar ? MARGIN : Math.max(gui.leftHeight, gui.rightHeight) + 2);

        g.fill(x, y, x + boxW, y + boxH, BACKGROUND);
        g.fill(x, y, x + boxW, y + 1, BORDER);
        g.fill(x, y + boxH - 1, x + boxW, y + boxH, BORDER);
        g.fill(x + PADDING, y + PADDING + LINE - 1, x + boxW - PADDING, y + PADDING + LINE, BORDER);  // rule under the title
        int ty = y + PADDING;
        for (Line line : lines) {
            g.drawString(font, line.text(), x + PADDING, ty, line.color(), true);
            if (line.bar() >= 0.0f) {
                int bx1 = x + boxW - PADDING;
                int bx0 = bx1 - BAR_WIDTH;
                int by = ty + 3;
                g.fill(bx0, by, bx1, by + 3, BAR_BACK);
                g.fill(bx0, by, bx0 + Math.round(BAR_WIDTH * Mth.clamp(line.bar(), 0.0f, 1.0f)), by + 3, line.color());
                int mark = bx0 + Math.round(BAR_WIDTH * FrelonEntity.LIFTOFF_ROTOR);  // lift-off mark
                g.fill(mark, by - 1, mark + 1, by + 4, DIM);
            }
            ty += LINE;
        }

        // Sink-rate warning: flashing, just under the crosshair
        if (!landed && vy < SINK_WARNING && heli.heightAboveGround < SINK_WARNING_HEIGHT && (heli.tickCount / 5) % 2 == 0) {
            g.drawCenteredString(font, tr("skyforce.hud.heli.sink_rate", "SINK RATE!"), width / 2, height / 2 + 14, WARNING);
        }
    }

    /**
     * The key that really lifts: IA's climb key ({@link KeyBindings#up}, read by VehicleEntity.tickPilot). On Forge it
     * is a FallbackKeyMapping that stays unbound and follows the vanilla jump key until the player binds it; on Fabric
     * with IA's custom keybind system it is its own multi-key. Showing {@code up} itself would print "Not Bound".
     */
    private static Component climbKeyName() {
        KeyMapping up = KeyBindings.up;
        if (up instanceof FallbackKeyMapping fallback && fallback.isDefault()) {
            up = fallback.fallbackKey.get();
        }
        return up.getTranslatedKeyMessage();
    }

    private static Component tr(String key, String fallback, Object... args) {
        return Component.translatableWithFallback(key, fallback, args);
    }

    private HeliHud() {}
}
