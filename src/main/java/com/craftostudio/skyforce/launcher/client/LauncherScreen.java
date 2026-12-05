package com.craftostudio.skyforce.launcher.client;

import com.craftostudio.skyforce.hud.client.MinimapTerrainAccess;
import com.craftostudio.skyforce.launcher.LauncherFire;
import com.craftostudio.skyforce.launcher.LauncherFireMessage;
import com.craftostudio.skyforce.launcher.LauncherMenu;
import com.craftostudio.skyforce.launcher.LauncherOrdnance;
import com.craftostudio.skyforce.weapon.MissileStrikes;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.client.gui.widget.ForgeSlider;
import org.joml.Matrix4f;

/**
 * Launcher GUI: ordnance picker (&lt; name &gt;), target X / Z (typed, or a click on the top-down map), FIRE. The map is
 * north-up, centred on the launcher, with the minimap terrain around it (the cache only covers ~85 blocks; farther
 * is plain grid) and the max range circle. Client only: the server checks everything again.
 */
public class LauncherScreen extends AbstractContainerScreen<LauncherMenu> {
    private static final int MAP_X = 8, MAP_Y = 18, MAP = 160, PANEL_X = 180;
    private static final float[] ZOOM = {0.5f, 1f, 2f, 4f, 8f, 16f, 26f}; // blocks per pixel (26: the whole range)
    private static int type;   // remembered while the game runs
    private static int zoom = 2;
    private static int count = MissileStrikes.MISSILES; // salvo size, remembered too

    private ForgeSlider salvo;

    private EditBox xBox, zBox;
    private Button fire;
    private int ammo;

    /** The ordnance picked in the menu (what the plate shows when the launcher holds some). */
    public static int selected() {
        return type;
    }

    public LauncherScreen(LauncherMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 346;
        imageHeight = 222;
        inventoryLabelX = PANEL_X;
        inventoryLabelY = LauncherMenu.INV_Y - 10;
    }

    @Override
    protected void init() {
        super.init();
        int x = leftPos, y = topPos;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> type = Math.floorMod(type - 1, LauncherOrdnance.COUNT))
                .bounds(x + PANEL_X, y + 16, 16, 16).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> type = Math.floorMod(type + 1, LauncherOrdnance.COUNT))
                .bounds(x + PANEL_X + 146, y + 16, 16, 16).build());
        String ox = xBox == null ? Integer.toString(menu.pos.getX() + 100) : xBox.getValue();
        String oz = zBox == null ? Integer.toString(menu.pos.getZ()) : zBox.getValue();
        xBox = coordBox(x + PANEL_X + 12, y + 48, ox, "X");
        zBox = coordBox(x + PANEL_X + 94, y + 48, oz, "Z");
        fire = addRenderableWidget(Button.builder(Component.translatableWithFallback("gui.skyforce.launcher.fire", "FIRE"), b -> fire())
                .bounds(x + PANEL_X, y + 82, 162, 20).build());
        salvo = addRenderableWidget(new ForgeSlider(x + PANEL_X, y + 82, 78, 20,
                Component.translatableWithFallback("gui.skyforce.launcher.count", "Missiles: "), Component.empty(),
                1, MissileStrikes.MAX_MISSILES, count, true));
        addRenderableWidget(Button.builder(Component.literal("+"), b -> zoom = Math.max(0, zoom - 1))
                .bounds(x + MAP_X, y + MAP_Y + MAP + 3, 18, 16).build());
        addRenderableWidget(Button.builder(Component.literal("-"), b -> zoom = Math.min(ZOOM.length - 1, zoom + 1))
                .bounds(x + MAP_X + 20, y + MAP_Y + MAP + 3, 18, 16).build());
        containerTick();
    }

    private EditBox coordBox(int x, int y, String value, String label) {
        EditBox box = new EditBox(font, x, y, 68, 14, Component.literal(label));
        box.setMaxLength(9);
        box.setFilter(s -> s.matches("-?\\d{0,8}"));
        box.setValue(value);
        return addRenderableWidget(box);
    }

    /** Typed target, or null while a box is empty / just "-". */
    private int[] target() {
        try {
            return new int[]{Integer.parseInt(xBox.getValue()), Integer.parseInt(zBox.getValue())};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private double distance(int[] t) {
        double dx = t[0] + 0.5 - (menu.pos.getX() + 0.5), dz = t[1] + 0.5 - (menu.pos.getZ() + 0.5);
        return Math.sqrt(dx * dx + dz * dz);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (minecraft != null && minecraft.level != null && minecraft.player != null) {
            MinimapTerrainAccess.tick(minecraft.level, minecraft.player); // the player stands next to the launcher
        }
        ammo = menu.ammo(type);
        count = salvo.getValueInt();
        boolean s = type == LauncherOrdnance.SALVO_TYPE; // the slider takes the left half of the FIRE row
        salvo.visible = s;
        fire.setX(leftPos + PANEL_X + (s ? 82 : 0));
        fire.setWidth(s ? 80 : 162);
        int[] t = target();
        fire.active = ammo > 0 && t != null && distance(t) <= LauncherFire.MAX_RANGE && distance(t) >= LauncherFire.MIN_RANGE;
    }

    private void fire() {
        int[] t = target();
        if (t != null) NetworkHandler.sendToServer(new LauncherFireMessage(menu.pos, type, count, t[0] + 0.5, t[1] + 0.5));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int x0 = leftPos + MAP_X, y0 = topPos + MAP_Y;
        if (button == 0 && mx >= x0 && mx < x0 + MAP && my >= y0 && my < y0 + MAP) {
            float bpp = ZOOM[zoom];
            xBox.setValue(Integer.toString(Mth.floor(menu.pos.getX() + 0.5 + (mx - x0 - MAP / 2.0) * bpp)));
            zBox.setValue(Integer.toString(Mth.floor(menu.pos.getZ() + 0.5 + (my - y0 - MAP / 2.0) * bpp)));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /** Container screens do not forward drags to widgets: the slider needs it. */
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return getFocused() != null && isDragging() && button == 0 && getFocused().mouseDragged(mx, my, button, dx, dy)
                || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // Typing in a box must not close the screen (inventory key) or trigger hotbar keys.
        if (key != 256 && (xBox.isFocused() || zBox.isFocused())) {
            return xBox.keyPressed(key, scan, mods) || zBox.keyPressed(key, scan, mods) || true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B3036);
        g.renderOutline(x, y, imageWidth, imageHeight, 0xFF0D0F12);
        for (int i = 0; i < menu.slots.size(); i++) {
            var s = menu.slots.get(i);
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, 0xFF15181C);
            g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, i < 9 ? 0xFF4A3A2A : 0xFF3A4048);
        }
        map(g, x + MAP_X, y + MAP_Y);
    }

    private void map(GuiGraphics g, int x0, int y0) {
        float bpp = ZOOM[zoom];
        double lx = menu.pos.getX() + 0.5, lz = menu.pos.getZ() + 0.5;
        int c = MAP / 2;
        g.fill(x0 - 1, y0 - 1, x0 + MAP + 1, y0 + MAP + 1, 0xFF0D0F12);
        g.fill(x0, y0, x0 + MAP, y0 + MAP, 0xFF161B21);
        g.enableScissor(x0, y0, x0 + MAP, y0 + MAP);
        // Grid every 100 blocks (or 500 when zoomed far out).
        int step = bpp >= 8 ? 500 : 100;
        double half = c * bpp;
        for (long w = (long) Math.ceil((lx - half) / step) * step; w <= lx + half; w += step) {
            int sx = x0 + c + (int) Math.round((w - lx) / bpp);
            g.fill(sx, y0, sx + 1, y0 + MAP, 0x33FFFFFF);
        }
        for (long w = (long) Math.ceil((lz - half) / step) * step; w <= lz + half; w += step) {
            int sy = y0 + c + (int) Math.round((w - lz) / bpp);
            g.fill(x0, sy, x0 + MAP, sy + 1, 0x33FFFFFF);
        }
        if (MinimapTerrainAccess.ready()) terrain(g, x0, y0, lx, lz, bpp);
        // Range circle.
        float rr = (float) (LauncherFire.MAX_RANGE / bpp);
        if (rr < MAP) {
            for (int i = 0; i < 180; i++) {
                float a = i * Mth.TWO_PI / 180f;
                int px = x0 + c + Math.round(Mth.cos(a) * rr), py = y0 + c + Math.round(Mth.sin(a) * rr);
                g.fill(px, py, px + 1, py + 1, 0xAAFF5050);
            }
        }
        g.disableScissor();
        // Launcher.
        g.fill(x0 + c - 2, y0 + c - 2, x0 + c + 3, y0 + c + 3, 0xFFFFFFFF);
        g.fill(x0 + c - 1, y0 + c - 1, x0 + c + 2, y0 + c + 2, 0xFF3070FF);
        // Target (clamped to the map edge when outside).
        int[] t = target();
        if (t != null) {
            int tx = Mth.clamp(x0 + c + (int) Math.round((t[0] + 0.5 - lx) / bpp), x0 + 2, x0 + MAP - 3);
            int ty = Mth.clamp(y0 + c + (int) Math.round((t[1] + 0.5 - lz) / bpp), y0 + 2, y0 + MAP - 3);
            g.fill(tx - 3, ty, tx + 4, ty + 1, 0xFFFF3030);
            g.fill(tx, ty - 3, tx + 1, ty + 4, 0xFFFF3030);
        }
        g.drawString(font, "N", x0 + c - 2, y0 + 2, 0xFFFFFFFF, true);
    }

    /** The cached terrain square around the launcher (axis aligned, north up), sampled with the repeat texture. */
    private void terrain(GuiGraphics g, int x0, int y0, double lx, double lz, float bpp) {
        // painted area is a chunk circle around the player (<= 8 blocks away): keep to its inscribed square, minus a chunk
        double reach = MinimapTerrainAccess.REACH / Math.sqrt(2) - 16, half = MAP / 2.0 * bpp;
        double wx0 = Math.max(lx - reach, lx - half), wx1 = Math.min(lx + reach, lx + half);
        double wz0 = Math.max(lz - reach, lz - half), wz1 = Math.min(lz + reach, lz + half);
        float sx0 = (float) (x0 + MAP / 2.0 + (wx0 - lx) / bpp), sx1 = (float) (x0 + MAP / 2.0 + (wx1 - lx) / bpp);
        float sy0 = (float) (y0 + MAP / 2.0 + (wz0 - lz) / bpp), sy1 = (float) (y0 + MAP / 2.0 + (wz1 - lz) / bpp);
        float size = MinimapTerrainAccess.SIZE;
        int fx = Mth.floor(wx0), fz = Mth.floor(wz0);
        float u0 = (Math.floorMod(fx, MinimapTerrainAccess.SIZE) + (float) (wx0 - fx)) / size, u1 = u0 + (float) ((wx1 - wx0) / size);
        float v0 = (Math.floorMod(fz, MinimapTerrainAccess.SIZE) + (float) (wz0 - fz)) / size, v1 = v0 + (float) ((wz1 - wz0) / size);
        Matrix4f m = g.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, MinimapTerrainAccess.textureId());
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        BufferBuilder bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.vertex(m, sx0, sy0, 0f).uv(u0, v0).endVertex();
        bb.vertex(m, sx0, sy1, 0f).uv(u0, v1).endVertex();
        bb.vertex(m, sx1, sy1, 0f).uv(u1, v1).endVertex();
        bb.vertex(m, sx1, sy0, 0f).uv(u1, v0).endVertex();
        BufferUploader.drawWithShader(bb.end());
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 8, 6, 0xFFE0E0E0, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFB0B0B0, false);
        Component name = LauncherOrdnance.name(type, Math.max(1, Math.min(count, ammo)));
        g.drawCenteredString(font, name, PANEL_X + 81, 20, 0xFFFFD060);
        g.drawString(font, Component.translatableWithFallback("gui.skyforce.launcher.ammo", "Ammo: %s", ammo), PANEL_X, 36,
                ammo > 0 ? 0xFFA0E0A0 : 0xFFFF6060, false);
        g.drawString(font, "X", PANEL_X + 2, 51, 0xFFE0E0E0, false);
        g.drawString(font, "Z", PANEL_X + 84, 51, 0xFFE0E0E0, false);
        int[] t = target();
        if (t != null) {
            int d = (int) distance(t);
            g.drawString(font, Component.translatableWithFallback("gui.skyforce.launcher.distance", "Distance: %s / %s", d,
                    (int) LauncherFire.MAX_RANGE), PANEL_X, 68, d <= LauncherFire.MAX_RANGE ? 0xFFE0E0E0 : 0xFFFF6060, false);
        }
        g.drawString(font, Component.translatableWithFallback("gui.skyforce.launcher.slots", "Ammo slots"), PANEL_X, LauncherMenu.SLOT_Y - 10,
                0xFFB0B0B0, false);
        g.drawString(font, Component.translatableWithFallback("gui.skyforce.launcher.scale", "1 px = %s blocks", ZOOM[zoom]),
                MAP_X + 42, MAP_Y + MAP + 7, 0xFFB0B0B0, false);
    }
}
