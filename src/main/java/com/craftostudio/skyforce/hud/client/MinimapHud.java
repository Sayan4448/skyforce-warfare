package com.craftostudio.skyforce.hud.client;

import com.craftostudio.skyforce.client.SkyKeys;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Matrix4f;

/**
 * Minimap overlay, top-right, aboard any SkyForce vehicle: rotating terrain disc (heading up), translucent frame,
 * N marker and cardinal ticks, half-range ring, markers (self arrow, players white, hostiles red, passive mobs green,
 * vehicles yellow, missiles orange, locked target red ring), altitude and heading under the map.
 * All geometry is drawn in a few batched draws; nothing is allocated per frame except the texts when they change.
 */
public final class MinimapHud {
    private static final int MARGIN = 6;
    private static final int TEXT_HEIGHT = 13;
    private static final int BOTTOM_RESERVE = 150;  // weapon panel and IA dials (bottom-right) stay clear
    private static final int MIN_SIZE = 48;
    private static final int SEGMENTS = 64;
    private static final int ALT_SHOWN = 8;         // altitude ticks for players / vehicles this far above or below
    private static final int SIDEBAR_GAP = 3;       // space kept between the map and the vanilla scoreboard sidebar

    private static final int FRAME = 0x8C05080C;           // alpha 0.55, dark
    private static final int BEZEL = 0xE0161C22;
    private static final int BEZEL_HI = 0x90DCE6F0;
    private static final int ROSE = 0x70B4C4D2;
    private static final int RIM = 0xC8B4C4D2;
    private static final int RANGE = 0x34FFFFFF;
    private static final int TICK = 0xB0B4C4D2;
    private static final int NORTH = 0xFFFF5A4A;
    private static final int LABEL_BG = 0xB4000000;
    private static final int OUTLINE = 0xC8000000;
    private static final int SELF = 0xFFFFFFFF;
    private static final int LOCK = 0xFFFF3030;
    private static final int TEXT = 0xFFDCE4EA;
    private static final int TEXT_BG = 0x80000000;
    private static final int[] KIND_COLOR = {0, 0xFF5BE05B, 0xFFFF3A3A, 0xFFFFE840, 0xFFE8F4FF, 0xFFFF9A2E};

    /** Unit circle, counter-clockwise on screen (y down), so GUI back-face culling keeps every triangle. */
    private static final float[] COS = new float[SEGMENTS + 1], SIN = new float[SEGMENTS + 1];
    /** Self arrow (pointing up) as horizontal runs {x0, x1, y}, and its outline, relative to the centre pixel. */
    private static final int[] ARROW, ARROW_OUTLINE;
    /** Pixels of a radius-5 ring around the centre pixel. */
    private static final int[] LOCK_RING;

    // Written by MinimapEvents on the client tick
    static int topOffset;
    static int altitude = Integer.MIN_VALUE;
    /** Vanilla scoreboard sidebar shown on the right edge: its line count (0 = none) and text width, see MinimapEvents. */
    static int sidebarLines, sidebarWidth;

    private static final Component NORTH_TEXT = Component.translatableWithFallback("hud.skyforce.minimap.north", "N");
    private static int shownAltitude = Integer.MAX_VALUE, shownHeading = -1;
    private static Component altitudeText = Component.empty(), headingText = Component.empty();

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double a = Math.PI * 2.0 * i / SEGMENTS;
            COS[i] = (float) Math.cos(a);
            SIN[i] = (float) -Math.sin(a);
        }
        String[] arrow = {
                "...#...",
                "...#...",
                "..###..",
                "..###..",
                ".#####.",
                ".#####.",
                "###.###",
                "##...##",
        };
        ARROW = runs(arrow, false);
        ARROW_OUTLINE = runs(arrow, true);
        LOCK_RING = ring(5);
    }

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.options.renderDebug || mc.player == null || mc.level == null) return;
        MinimapMode mode = MinimapSettings.mode();
        if (mode == MinimapMode.HIDDEN || !SkyKeys.ridingSkyforce() || !MinimapTerrain.ready()) return;
        Entity anchor = mc.player.getRootVehicle();

        int y0 = MARGIN + topOffset;
        int right = width - MARGIN; // right edge of the map
        int size = Math.min(mode.size, Math.min(width / 3, height - y0 - TEXT_HEIGHT - BOTTOM_RESERVE));
        if (sidebarLines > 0) {
            // The scoreboard sidebar (drawn before us, right edge, vertically centred) must stay readable: shrink the
            // map to end above it, or when that leaves too little room, put the map to the left of the sidebar.
            // Same geometry as Gui#displayScoreboardSidebar: lines end at h/2 + 3n, the title row starts 9n + 10 higher.
            int lineSpan = sidebarLines * 9;
            int sidebarTop = height / 2 + lineSpan / 3 - lineSpan - 10;
            int above = sidebarTop - SIDEBAR_GAP - y0 - TEXT_HEIGHT;
            int beside = width - sidebarWidth - 5 - SIDEBAR_GAP;
            if (above >= MIN_SIZE) {
                size = Math.min(size, above);
            } else if (beside - MIN_SIZE >= MARGIN) {
                right = beside;
                size = Math.min(size, beside - width / 2); // stay in the right half of the screen when possible
            }
        }
        size = Math.max(MIN_SIZE, size) & ~1;
        int r = size / 2;
        int x0 = right - size;
        int cx = x0 + r, cy = y0 + r;
        float fcx = cx + 0.5f, fcy = cy + 0.5f; // the vehicle sits on the centre pixel (cx, cy)

        double ax = Mth.lerp(partialTick, anchor.xOld, anchor.getX());
        double ay = Mth.lerp(partialTick, anchor.yOld, anchor.getY());
        double az = Mth.lerp(partialTick, anchor.zOld, anchor.getZ());
        float yawDeg = Mth.rotLerp(partialTick, anchor.yRotO, anchor.getYRot());
        float yaw = yawDeg * Mth.DEG_TO_RAD;
        float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        float k = mode.radius / (float) r; // blocks per GUI pixel
        Matrix4f m = g.pose().last().pose();

        // 1. Translucent frame behind the map
        g.flush();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        disc(vc, m, fcx, fcy, r + 2, FRAME);
        ring(vc, m, fcx, fcy, r + 1, r + 4, BEZEL);        // bezel
        ring(vc, m, fcx, fcy, r + 4, r + 5, BEZEL_HI);
        g.flush();

        // 2. Terrain
        terrain(m, fcx, fcy, r, ax, az, sin, cos, k);

        // 3. Rings, cardinals, markers, self arrow
        vc = g.bufferSource().getBuffer(RenderType.gui());
        ring(vc, m, fcx, fcy, r, r + 1, RIM);
        ring(vc, m, fcx, fcy, r / 3.0f - 0.5f, r / 3.0f + 0.5f, RANGE);
        ring(vc, m, fcx, fcy, r * 2.0f / 3.0f - 0.5f, r * 2.0f / 3.0f + 0.5f, RANGE);
        // Compass rose: a small tick every 30 degrees, turning with the heading
        for (int a = 30; a < 360; a += 30) {
            if (a % 90 == 0) continue;
            float wa = a * Mth.DEG_TO_RAD, wx = Mth.sin(wa), wz = -Mth.cos(wa); // world direction of bearing a (0 = north)
            float dx = -wx * cos - wz * sin, dy = wx * sin - wz * cos;
            int px = Mth.floor(fcx + dx * (r - 2)), py = Mth.floor(fcy + dy * (r - 2));
            rect(vc, m, px, py, px + 1, py + 1, ROSE);
        }
        // Screen direction of a world direction (dx, dz): x = -dx cos - dz sin, y = dx sin - dz cos
        tick(vc, m, fcx, fcy, r - 3, -cos, sin);   // east
        tick(vc, m, fcx, fcy, r - 3, -sin, -cos);  // south
        tick(vc, m, fcx, fcy, r - 3, cos, -sin);   // west
        int nx = Mth.floor(fcx + sin * (r - 6)), ny = Mth.floor(fcy + cos * (r - 6));
        rect(vc, m, nx - 4, ny - 4, nx + 5, ny + 5, LABEL_BG);

        markers(vc, m, mc, partialTick, fcx, fcy, r, ax, ay, az, sin, cos, k);
        lockRing(vc, m, mc, anchor, partialTick, fcx, fcy, r, ax, az, sin, cos, k);
        runs(vc, m, cx, cy, ARROW_OUTLINE, OUTLINE);
        runs(vc, m, cx, cy, ARROW, SELF);
        g.flush();

        // 4. Texts
        Font font = mc.font;
        g.drawString(font, NORTH_TEXT, nx - (font.width(NORTH_TEXT) - 1) / 2, ny - 3, NORTH, false);
        int heading = Math.floorMod(Math.round(yawDeg) + 180, 360); // 0 = north, 90 = east
        if (heading != shownHeading) {
            shownHeading = heading;
            headingText = Component.translatableWithFallback("hud.skyforce.minimap.heading", "HDG %s°", String.format("%03d", heading));
        }
        if (altitude != shownAltitude) {
            shownAltitude = altitude;
            altitudeText = Component.translatableWithFallback("hud.skyforce.minimap.altitude", "ALT %s m",
                    altitude == Integer.MIN_VALUE ? "--" : Integer.toString(altitude));
        }
        int ty = y0 + size + 4;
        g.fill(x0, ty - 2, x0 + size, ty + 9, TEXT_BG);
        g.drawString(font, altitudeText, x0 + 3, ty, TEXT, true);
        g.drawString(font, headingText, x0 + size - 2 - font.width(headingText), ty, TEXT, true);
    }

    /** Textured disc; UVs follow the world under each vertex (rotation + scale is affine, so this is exact). */
    private static void terrain(Matrix4f m, float fcx, float fcy, int r, double ax, double az, float sin, float cos, float k) {
        int fx = Mth.floor(ax), fz = Mth.floor(az);
        float uc = (Math.floorMod(fx, MinimapTerrain.SIZE) + (float) (ax - fx)) / MinimapTerrain.SIZE;
        float vc = (Math.floorMod(fz, MinimapTerrain.SIZE) + (float) (az - fz)) / MinimapTerrain.SIZE;
        float scale = k / MinimapTerrain.SIZE;

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, MinimapTerrain.textureId());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest(); // same z as the frame: draw over it whatever the depth state
        BufferBuilder bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < SEGMENTS; i++) {
            terrainVertex(bb, m, fcx, fcy, 0.0f, 0.0f, uc, vc, sin, cos, scale);
            terrainVertex(bb, m, fcx, fcy, r * COS[i], r * SIN[i], uc, vc, sin, cos, scale);
            terrainVertex(bb, m, fcx, fcy, r * COS[i + 1], r * SIN[i + 1], uc, vc, sin, cos, scale);
        }
        BufferUploader.drawWithShader(bb.end());
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest(); // GuiGraphics#flush leaves it enabled
    }

    private static void terrainVertex(BufferBuilder bb, Matrix4f m, float fcx, float fcy, float sx, float sy,
                                      float uc, float vc, float sin, float cos, float scale) {
        // Screen offset -> world offset (heading up): dx = k(-sx cos + sy sin), dz = k(-sx sin - sy cos)
        float u = uc + (-sx * cos + sy * sin) * scale;
        float v = vc + (-sx * sin - sy * cos) * scale;
        bb.vertex(m, fcx + sx, fcy + sy, 0.0f).uv(u, v).color(150, 165, 150, 140).endVertex(); // dimmed, translucent: the dark frame shows through
    }

    private static void markers(VertexConsumer vc, Matrix4f m, Minecraft mc, float pt, float fcx, float fcy, int r,
                                double ax, double ay, double az, float sin, float cos, float k) {
        float inside = r - 3;
        // Drawn by kind so players and vehicles stay on top of mobs.
        for (byte kind = MinimapMarkers.PASSIVE; kind <= MinimapMarkers.VEHICLE; kind++) {
            for (int i = 0; i < MinimapMarkers.count; i++) {
                if (MinimapMarkers.KINDS[i] != kind) continue;
                Entity e = MinimapMarkers.ENTITIES[i];
                if (e == null || e.isRemoved()) continue;
                double dx = Mth.lerp(pt, e.xOld, e.getX()) - ax, dz = Mth.lerp(pt, e.zOld, e.getZ()) - az;
                float sx = (float) (-dx * cos - dz * sin) / k, sy = (float) (dx * sin - dz * cos) / k;
                float d2 = sx * sx + sy * sy;
                boolean rim = false;
                if (d2 > inside * inside) {
                    if (!MinimapMarkers.clampsToRim(kind)) continue;
                    float s = inside / Mth.sqrt(d2);
                    sx *= s;
                    sy *= s;
                    rim = true;
                }
                int px = Mth.floor(fcx + sx), py = Mth.floor(fcy + sy);
                double dy = Mth.lerp(pt, e.yOld, e.getY()) - ay;
                dot(vc, m, px, py, kind, rim, dy);
            }
        }
    }

    private static void dot(VertexConsumer vc, Matrix4f m, int px, int py, byte kind, boolean rim, double dy) {
        int color = KIND_COLOR[kind];
        if (rim) color = (color & 0x00FFFFFF) | 0xA0000000;
        int half; // core half-size: core spans [px - half, px + half + odd)
        switch (kind) {
            case MinimapMarkers.PLAYER -> {
                rect(vc, m, px - 2, py - 2, px + 3, py + 3, OUTLINE);
                rect(vc, m, px - 1, py - 1, px + 2, py + 2, color);
                half = 2;
            }
            case MinimapMarkers.VEHICLE -> {
                // Hollow yellow box: tells vehicles from players at a glance
                rect(vc, m, px - 3, py - 3, px + 3, py + 3, OUTLINE);
                rect(vc, m, px - 2, py - 2, px + 2, py + 2, color);
                rect(vc, m, px - 1, py - 1, px + 1, py + 1, OUTLINE);
                half = 3;
            }
            default -> {
                rect(vc, m, px - 2, py - 2, px + 2, py + 2, OUTLINE);
                rect(vc, m, px - 1, py - 1, px + 1, py + 1, color);
                return; // no altitude tick for mobs and missiles
            }
        }
        if (dy > ALT_SHOWN) {
            rect(vc, m, px - 1, py - half - 2, px + 2, py - half - 1, color);
        } else if (dy < -ALT_SHOWN) {
            rect(vc, m, px - 1, py + half + 1, px + 2, py + half + 2, color);
        }
    }

    private static void lockRing(VertexConsumer vc, Matrix4f m, Minecraft mc, Entity anchor, float pt, float fcx, float fcy,
                                 int r, double ax, double az, float sin, float cos, float k) {
        int id = MinimapHooks.lockedTargetId(anchor);
        if (id < 0) return;
        Entity target = mc.level.getEntity(id);
        if (target == null || target.isRemoved()) return;
        double dx = Mth.lerp(pt, target.xOld, target.getX()) - ax, dz = Mth.lerp(pt, target.zOld, target.getZ()) - az;
        float sx = (float) (-dx * cos - dz * sin) / k, sy = (float) (dx * sin - dz * cos) / k;
        float d2 = sx * sx + sy * sy, inside = r - 4;
        if (d2 > inside * inside) {
            float s = inside / Mth.sqrt(d2);
            sx *= s;
            sy *= s;
        }
        int px = Mth.floor(fcx + sx), py = Mth.floor(fcy + sy);
        rect(vc, m, px - 1, py - 1, px + 1, py + 1, LOCK); // also marks a target the scan left out (stealth)
        for (int i = 0; i < LOCK_RING.length; i += 2) {
            int x = px + LOCK_RING[i], y = py + LOCK_RING[i + 1];
            rect(vc, m, x, y, x + 1, y + 1, LOCK);
        }
    }

    /** 2 x 2 tick on the rim in a screen direction (unit vector). */
    private static void tick(VertexConsumer vc, Matrix4f m, float fcx, float fcy, float radius, float dirX, float dirY) {
        int x = Mth.floor(fcx + dirX * radius), y = Mth.floor(fcy + dirY * radius);
        rect(vc, m, x - 1, y - 1, x + 1, y + 1, TICK);
    }

    private static void disc(VertexConsumer vc, Matrix4f m, float cx, float cy, float radius, int argb) {
        for (int i = 0; i < SEGMENTS; i++) {
            float x1 = cx + radius * COS[i], y1 = cy + radius * SIN[i];
            float x2 = cx + radius * COS[i + 1], y2 = cy + radius * SIN[i + 1];
            vertex(vc, m, cx, cy, argb);
            vertex(vc, m, x1, y1, argb);
            vertex(vc, m, x2, y2, argb);
            vertex(vc, m, x2, y2, argb); // degenerate 4th corner: the quad is the triangle
        }
    }

    private static void ring(VertexConsumer vc, Matrix4f m, float cx, float cy, float inner, float outer, int argb) {
        for (int i = 0; i < SEGMENTS; i++) {
            vertex(vc, m, cx + inner * COS[i], cy + inner * SIN[i], argb);
            vertex(vc, m, cx + outer * COS[i], cy + outer * SIN[i], argb);
            vertex(vc, m, cx + outer * COS[i + 1], cy + outer * SIN[i + 1], argb);
            vertex(vc, m, cx + inner * COS[i + 1], cy + inner * SIN[i + 1], argb);
        }
    }

    /** Same corner order as GuiGraphics#fill. */
    private static void rect(VertexConsumer vc, Matrix4f m, int x0, int y0, int x1, int y1, int argb) {
        vertex(vc, m, x0, y0, argb);
        vertex(vc, m, x0, y1, argb);
        vertex(vc, m, x1, y1, argb);
        vertex(vc, m, x1, y0, argb);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, int argb) {
        vc.vertex(m, x, y, 0.0f).color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, argb >>> 24).endVertex();
    }

    private static void runs(VertexConsumer vc, Matrix4f m, int cx, int cy, int[] runs, int argb) {
        for (int i = 0; i < runs.length; i += 3) {
            rect(vc, m, cx + runs[i], cy + runs[i + 2], cx + runs[i + 1], cy + runs[i + 2] + 1, argb);
        }
    }

    /**
     * Horizontal pixel runs {x0, x1 (exclusive), y} of a sprite centred on its middle column, rows from -4;
     * with {@code outline}, the pixels around the sprite (4-neighbourhood) instead.
     */
    private static int[] runs(String[] rows, boolean outline) {
        int w = rows[0].length(), h = rows.length, ox = w / 2, oy = h / 2;
        boolean[][] on = new boolean[h + 2][w + 2];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) on[y + 1][x + 1] = rows[y].charAt(x) == '#';
        }
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int y = 0; y < h + 2; y++) {
            int start = -1;
            for (int x = 0; x <= w + 2; x++) {
                boolean set = false;
                if (x < w + 2) {
                    if (outline) {
                        set = !on[y][x] && ((y > 0 && on[y - 1][x]) || (y < h + 1 && on[y + 1][x])
                                || (x > 0 && on[y][x - 1]) || (x < w + 1 && on[y][x + 1]));
                    } else {
                        set = on[y][x];
                    }
                }
                if (set && start < 0) start = x;
                if (!set && start >= 0) {
                    out.add(start - 1 - ox);
                    out.add(x - 1 - ox);
                    out.add(y - 1 - oy);
                    start = -1;
                }
            }
        }
        int[] result = new int[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        return result;
    }

    /** Pixel offsets {x, y, ...} of a 1-pixel circle of the given radius (midpoint algorithm). */
    private static int[] ring(int radius) {
        int n = radius * 2 + 1;
        boolean[][] on = new boolean[n][n];
        int cx = radius, cy = 0, err = 1 - radius;
        while (cx >= cy) {
            int[][] octants = {{cx, cy}, {cy, cx}, {-cy, cx}, {-cx, cy}, {-cx, -cy}, {-cy, -cx}, {cy, -cx}, {cx, -cy}};
            for (int[] p : octants) on[p[1] + radius][p[0] + radius] = true;
            cy++;
            if (err < 0) {
                err += 2 * cy + 1;
            } else {
                cx--;
                err += 2 * (cy - cx) + 1;
            }
        }
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                if (on[y][x]) {
                    out.add(x - radius);
                    out.add(y - radius);
                }
            }
        }
        int[] result = new int[out.size()];
        for (int i = 0; i < result.length; i++) result[i] = out.get(i);
        return result;
    }

    private MinimapHud() {}
}
