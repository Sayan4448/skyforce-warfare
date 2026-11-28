package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.RhinoEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/** Small tank HUD, bottom left: reload bar, ammo, turret heading and the two fire buttons. */
public final class RhinoHud {
    private static final int WHITE = 0xFFFFFF, RED = 0xFF5555, GREY = 0xA0A0A0;

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !(mc.player.getVehicle() instanceof RhinoEntity tank)) {
            return;
        }
        Font font = mc.font;
        int x = 8, y = height - 72;

        // Reload bar
        float ready = 1.0f - Mth.clamp((tank.reload - partialTick) / RhinoEntity.RELOAD_TICKS, 0.0f, 1.0f);
        boolean loaded = tank.reload <= 0;
        g.drawString(font, Component.translatable(loaded ? "hud.skyforce.rhino.ready" : "hud.skyforce.rhino.reloading"), x, y, loaded ? 0x55FF55 : 0xFFAA00);
        g.fill(x, y + 10, x + 82, y + 16, 0x90000000);
        g.fill(x + 1, y + 11, x + 1 + Math.round(80 * ready), y + 15, loaded ? 0xFF55FF55 : 0xFFFFAA00);

        // Ammo (creative pilots fire for free)
        boolean free = mc.player.getAbilities().instabuild;
        String shells = free ? "∞" : String.valueOf(tank.getShells());
        String rounds = free ? "∞" : String.valueOf(tank.getRounds());
        g.drawString(font, Component.translatable("hud.skyforce.rhino.ammo", shells, rounds), x, y + 20,
                !free && tank.getShells() == 0 ? RED : WHITE);

        // Turret heading: hull outline (nose up) with a dotted line toward the turret
        int cx = x + 96, cy = y + 13;
        g.fill(cx - 4, cy - 7, cx + 5, cy + 8, 0x50FFFFFF);
        float a = tank.turretYaw * Mth.DEG_TO_RAD;
        for (int i = 2; i <= 11; i += 2) {
            int px = cx + Math.round(Mth.sin(a) * i), py = cy - Math.round(Mth.cos(a) * i);
            g.fill(px, py, px + 2, py + 2, 0xFFFFDD55);
        }
        g.drawString(font, Component.translatable("hud.skyforce.rhino.turret", Math.round(tank.turretYaw)), x, y + 32, WHITE);
        g.drawString(font, Component.translatable("hud.skyforce.rhino.controls"), x, y + 44, GREY);
    }

    private RhinoHud() {}
}
