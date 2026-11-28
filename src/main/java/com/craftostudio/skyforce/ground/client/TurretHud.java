package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.ground.ArtilleryShellEntity;
import com.craftostudio.skyforce.ground.HydreEntity;
import com.craftostudio.skyforce.ground.Howitzer;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.ground.SamLauncher;
import com.craftostudio.skyforce.ground.TaureauEntity;
import com.craftostudio.skyforce.ground.TurretVehicleEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.Map;

/**
 * Turret vehicle HUD, bottom left, for whoever rides it: reload bar, ammo, turret heading and the fire keys (SkyKeys,
 * shown with their current bindings). Every text is a translation key.
 * Hydre: missile reload, radar lock state and a lock box on the target. Taureau: elevation, predicted range and flight
 * time, an impact marker in the world, and a fine reticle while zoomed.
 */
public final class TurretHud {
    private static final int WHITE = 0xFFFFFF, RED = 0xFF5555, GREY = 0xA0A0A0, YELLOW = 0xFFD23C, ORANGE = 0xFFAA00;
    private static final int BOX_RED = 0xFFFF3030, BOX_YELLOW = 0xFFFFD23C;

    /** English text used when a key is missing from every language file: the HUD never shows a raw key. */
    private static final Map<String, String> FALLBACK = Map.ofEntries(
            Map.entry("hud.skyforce.rhino.ready", "Cannon ready"),
            Map.entry("hud.skyforce.rhino.reloading", "Reloading…"),
            Map.entry("hud.skyforce.rhino.ammo", "Shells: %s  •  Rounds: %s"),
            Map.entry("hud.skyforce.rhino.turret", "Turret: %s°"),
            Map.entry("hud.skyforce.rhino.keys", "%s: cannon  |  %s: machine gun"),
            Map.entry("hud.skyforce.hydre.sam_ready", "Missile ready"),
            Map.entry("hud.skyforce.hydre.ammo", "Rounds: %s  •  Missiles: %s"),
            Map.entry("hud.skyforce.hydre.keys", "%s: autocannons  |  %s: SAM missile  |  %s: next target"),
            Map.entry("hud.skyforce.lock.locked", "LOCKED"),
            Map.entry("hud.skyforce.lock.locking", "LOCKING %s%%"),
            Map.entry("hud.skyforce.lock.search", "SEARCH"),
            Map.entry("hud.skyforce.turret.elevation", "Elevation: %s°"),
            Map.entry("hud.skyforce.taureau.ready", "Howitzer ready"),
            Map.entry("hud.skyforce.taureau.ammo", "Artillery shells: %s"),
            Map.entry("hud.skyforce.taureau.range", "Range: %s m"),
            Map.entry("hud.skyforce.taureau.range_estimate", "Range: ≈ %s m"),
            Map.entry("hud.skyforce.taureau.range_none", "Range: —"),
            Map.entry("hud.skyforce.taureau.flight", "Flight: %s s"),
            Map.entry("hud.skyforce.taureau.keys", "%s: fire  |  hold %s: zoom"),
            Map.entry("hud.skyforce.distance", "%s m"));

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 cameraPos = Vec3.ZERO;

    /** Called from the level render: keeps this frame's camera matrices for world -> screen projection. */
    static void capture(RenderLevelStageEvent event) {
        VIEW.set(event.getPoseStack().last().pose());
        PROJECTION.set(event.getProjectionMatrix());
        cameraPos = event.getCamera().getPosition();
    }

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !(mc.player.getVehicle() instanceof TurretVehicleEntity vehicle)) {
            return;
        }
        if (vehicle instanceof RhinoEntity tank) {
            reloadRing(g, width, height, tank.reload, RhinoEntity.RELOAD_TICKS, partialTick);
            rhino(mc, g, partialTick, height, tank);
        } else if (vehicle instanceof HydreEntity aa) {
            reloadRing(g, width, height, aa.samReload, SamLauncher.RELOAD_TICKS, partialTick);
            hydre(mc, g, partialTick, width, height, aa);
        } else if (vehicle instanceof TaureauEntity gun) {
            reloadRing(g, width, height, gun.reload, Howitzer.RELOAD_TICKS, partialTick);
            taureau(mc, g, partialTick, width, height, gun);
        }
    }

    // ---- Rhino ----

    private static void rhino(Minecraft mc, GuiGraphics g, float partialTick, int height, RhinoEntity tank) {
        Font font = mc.font;
        int x = 8, y = height - 72;
        panel(g, x, y, 4);
        reloadBar(g, font, x, y, tank.reload, RhinoEntity.RELOAD_TICKS, partialTick, "hud.skyforce.rhino.ready");

        // Ammo (creative pilots fire for free)
        boolean free = mc.player.getAbilities().instabuild;
        String shells = free ? "∞" : String.valueOf(tank.getShells());
        String rounds = free ? "∞" : String.valueOf(tank.getRounds());
        g.drawString(font, tr("hud.skyforce.rhino.ammo", shells, rounds), x, y + 20,
                !free && tank.getShells() == 0 ? RED : WHITE);

        turretDial(g, x + 122, y + 14, tank.turretYaw, tank.elevation);
        g.drawString(font, tr("hud.skyforce.rhino.turret", Math.round(tank.turretYaw)), x, y + 32, WHITE);
        g.drawString(font, tr("hud.skyforce.rhino.keys", key(SkyKeys.FIRE_PRIMARY), key(SkyKeys.FIRE_SECONDARY)), x, y + 44, GREY);
    }

    // ---- Hydre ----

    private static void hydre(Minecraft mc, GuiGraphics g, float partialTick, int width, int height, HydreEntity aa) {
        lockBox(mc, g, partialTick, width, height, aa);

        Font font = mc.font;
        int x = 8, y = height - 84;
        panel(g, x, y, 5);
        reloadBar(g, font, x, y, aa.samReload, SamLauncher.RELOAD_TICKS, partialTick, "hud.skyforce.hydre.sam_ready");

        boolean free = mc.player.getAbilities().instabuild;
        g.drawString(font, tr("hud.skyforce.hydre.ammo", count(free, aa.getPrimaryAmmo()), count(free, aa.getSecondaryAmmo())),
                x, y + 20, WHITE);

        long now = aa.level().getGameTime();
        if (aa.isLocked()) {
            g.drawString(font, tr("hud.skyforce.lock.locked"), x, y + 32, (now / 5) % 2 == 0 ? RED : 0xB02020);
        } else if (aa.getLockTargetId() >= 0 && aa.getLockProgress() > 0) {
            int pct = aa.getLockProgress() * 100 / HydreEntity.LOCK_FULL;
            g.drawString(font, tr("hud.skyforce.lock.locking", pct), x, y + 32, YELLOW);
        } else {
            g.drawString(font, tr("hud.skyforce.lock.search"), x, y + 32, GREY);
        }

        turretDial(g, x + 122, y + 14, aa.turretYaw, aa.elevation);
        g.drawString(font, turretLine(aa), x, y + 44, WHITE);
        g.drawString(font, tr("hud.skyforce.hydre.keys", key(SkyKeys.FIRE_PRIMARY), key(SkyKeys.FIRE_SECONDARY),
                key(SkyKeys.CYCLE_TARGET)), x, y + 56, GREY);
    }

    /** Brackets around the radar target, closing in while the lock builds; red with LOCK and the distance once locked. */
    private static void lockBox(Minecraft mc, GuiGraphics g, float pt, int width, int height, HydreEntity aa) {
        int id = aa.getLockTargetId();
        if (id < 0 || mc.level == null) {
            return;
        }
        Entity target = mc.level.getEntity(id);
        if (target == null) {
            return;
        }
        boolean locked = aa.isLocked();
        float progress = Mth.clamp(aa.getLockProgress() / (float) HydreEntity.LOCK_FULL, 0.0f, 1.0f);
        AABB bb = target.getBoundingBox().move(Mth.lerp(pt, target.xOld, target.getX()) - target.getX(),
                Mth.lerp(pt, target.yOld, target.getY()) - target.getY(), Mth.lerp(pt, target.zOld, target.getZ()) - target.getZ());
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = project(new Vec3((i & 1) == 0 ? bb.minX : bb.maxX, (i & 2) == 0 ? bb.minY : bb.maxY, (i & 4) == 0 ? bb.minZ : bb.maxZ), width, height);
            if (p == null) {
                return; // behind the camera
            }
            x0 = Math.min(x0, p[0]);
            y0 = Math.min(y0, p[1]);
            x1 = Math.max(x1, p[0]);
            y1 = Math.max(y1, p[1]);
        }
        float pad = 3.0f + (locked ? 0.0f : 14.0f * (1.0f - progress));
        float cx = (x0 + x1) * 0.5f, cy = (y0 + y1) * 0.5f;
        float hw = Math.max(8.0f, (x1 - x0) * 0.5f) + pad, hh = Math.max(8.0f, (y1 - y0) * 0.5f) + pad;
        int l = Math.round(cx - hw), t = Math.round(cy - hh), r = Math.round(cx + hw), b = Math.round(cy + hh);
        int color = locked ? BOX_RED : BOX_YELLOW;
        int len = Math.max(4, Math.min(r - l, b - t) / 4);
        g.fill(l, t, l + len, t + 1, color);
        g.fill(l, t, l + 1, t + len, color);
        g.fill(r - len, t, r, t + 1, color);
        g.fill(r - 1, t, r, t + len, color);
        g.fill(l, b - 1, l + len, b, color);
        g.fill(l, b - len, l + 1, b, color);
        g.fill(r - len, b - 1, r, b, color);
        g.fill(r - 1, b - len, r, b, color);
        if (locked) {
            g.drawCenteredString(mc.font, tr("hud.skyforce.lock.locked"), (l + r) / 2, t - 10, BOX_RED);
            double dist = mc.player.position().distanceTo(target.position());
            g.drawCenteredString(mc.font, tr("hud.skyforce.distance", Math.round(dist)), (l + r) / 2, b + 2, BOX_RED);
        }
    }

    // ---- Taureau ----

    private static void taureau(Minecraft mc, GuiGraphics g, float partialTick, int width, int height, TaureauEntity gun) {
        ArtilleryShellEntity.Impact impact = GroundClientEvents.prediction;
        boolean gunner = gun.getGunner(0) == mc.player;
        if (gunner) {
            if (GroundClientEvents.zoom(partialTick) > 0.5f && mc.options.getCameraType().isFirstPerson()) {
                reticle(g, width, height);
            }
            if (impact != null) {
                impactMarker(mc, g, width, height, gun, impact);
            }
        }

        Font font = mc.font;
        int x = 8, y = height - 84;
        panel(g, x, y, 5);
        reloadBar(g, font, x, y, gun.reload, Howitzer.RELOAD_TICKS, partialTick, "hud.skyforce.taureau.ready");

        boolean free = mc.player.getAbilities().instabuild;
        g.drawString(font, tr("hud.skyforce.taureau.ammo", count(free, gun.getPrimaryAmmo())), x, y + 20, WHITE);

        turretDial(g, x + 122, y + 14, gun.turretYaw, gun.elevation);
        g.drawString(font, turretLine(gun), x, y + 32, WHITE);

        MutableComponent range;
        if (!gunner || impact == null) {
            range = tr("hud.skyforce.taureau.range_none");
        } else {
            long meters = Math.round(horizontal(gun.position(), impact.pos()));
            range = tr(impact.onTerrain() ? "hud.skyforce.taureau.range" : "hud.skyforce.taureau.range_estimate", meters)
                    .append("  •  ")
                    .append(tr("hud.skyforce.taureau.flight", String.format("%.1f", impact.ticks() / 20.0f)));
        }
        g.drawString(font, range, x, y + 44, impact != null && !impact.onTerrain() ? ORANGE : WHITE);
        g.drawString(font, tr("hud.skyforce.taureau.keys", key(SkyKeys.FIRE_PRIMARY), key(SkyKeys.FIRE_SECONDARY)), x, y + 56, GREY);
    }

    /** A diamond where the shell would land, red on known terrain, orange for an estimate past the loaded chunks. */
    private static void impactMarker(Minecraft mc, GuiGraphics g, int width, int height, TaureauEntity gun, ArtilleryShellEntity.Impact impact) {
        float[] p = project(impact.pos(), width, height);
        if (p == null) {
            return;
        }
        int cx = Math.round(p[0]), cy = Math.round(p[1]);
        int color = impact.onTerrain() ? BOX_RED : 0xFFFFAA00;
        for (int i = 0; i <= 5; i++) {
            g.fill(cx - 5 + i, cy - i, cx - 4 + i, cy - i + 1, color);
            g.fill(cx + 4 - i, cy - i, cx + 5 - i, cy - i + 1, color);
            g.fill(cx - 5 + i, cy + i, cx - 4 + i, cy + i + 1, color);
            g.fill(cx + 4 - i, cy + i, cx + 5 - i, cy + i + 1, color);
        }
        g.drawCenteredString(mc.font, tr("hud.skyforce.distance", Math.round(horizontal(gun.position(), impact.pos()))), cx, cy + 8, color);
    }

    /** Thin crosshair with a centre gap, drawn while zoomed. */
    private static void reticle(GuiGraphics g, int width, int height) {
        int cx = width / 2, cy = height / 2, color = 0xC0FFFFFF, shade = 0x60000000;
        g.fill(cx - 40, cy + 1, cx - 6, cy + 2, shade);   // 1 px shadow keeps the lines readable on snow / sky
        g.fill(cx + 6, cy + 1, cx + 40, cy + 2, shade);
        g.fill(cx - 40, cy, cx - 6, cy + 1, color);
        g.fill(cx + 6, cy, cx + 40, cy + 1, color);
        g.fill(cx, cy + 6, cx + 1, cy + 30, color);
        g.fill(cx, cy - 20, cx + 1, cy - 6, color);
        for (int i = 1; i <= 3; i++) {
            g.fill(cx - 3, cy + 6 + i * 6, cx + 4, cy + 7 + i * 6, color); // range ladder below the centre
        }
        for (int i = 10; i <= 40; i += 10) { // mil ticks on the horizontal bar
            g.fill(cx - i, cy - 2, cx - i + 1, cy, color);
            g.fill(cx + i, cy - 2, cx + i + 1, cy, color);
        }
        int bw = 70, bh = 48, l = 8; // corner brackets of the zoomed sight
        g.fill(cx - bw, cy - bh, cx - bw + l, cy - bh + 1, color);  g.fill(cx - bw, cy - bh, cx - bw + 1, cy - bh + l, color);
        g.fill(cx + bw - l, cy - bh, cx + bw, cy - bh + 1, color);  g.fill(cx + bw - 1, cy - bh, cx + bw, cy - bh + l, color);
        g.fill(cx - bw, cy + bh - 1, cx - bw + l, cy + bh, color);  g.fill(cx - bw, cy + bh - l, cx - bw + 1, cy + bh, color);
        g.fill(cx + bw - l, cy + bh - 1, cx + bw, cy + bh, color);  g.fill(cx + bw - 1, cy + bh - l, cx + bw, cy + bh, color);
    }

    // ---- shared parts ----

    private static void reloadBar(GuiGraphics g, Font font, int x, int y, int reload, int total, float partialTick, String readyKey) {
        float ready = 1.0f - Mth.clamp((reload - partialTick) / total, 0.0f, 1.0f);
        boolean loaded = reload <= 0;
        g.drawString(font, tr(loaded ? readyKey : "hud.skyforce.rhino.reloading"), x, y, loaded ? 0x55FF55 : ORANGE);
        g.fill(x, y + 10, x + 82, y + 16, 0xFF101010);
        g.fill(x + 1, y + 11, x + 81, y + 15, 0xFF303030);
        g.fill(x + 1, y + 11, x + 1 + Math.round(80 * ready), y + 15, loaded ? 0xFF55FF55 : 0xFFFFAA00);
        for (int i = 1; i < 8; i++) g.fill(x + 1 + i * 10, y + 11, x + 2 + i * 10, y + 15, 0x80000000);
    }

    /**
     * Turret azimuth compass: a ring with a tick every 45 degrees, the hull (nose up, with its arrow) in the middle and
     * the gun line toward the turret; an elevation scale beside it (-10 to +70 degrees, caret on the current value).
     */
    private static void turretDial(GuiGraphics g, int cx, int cy, float turretYaw, float elevation) {
        int ring = 0x90B4C4D2, hull = 0x90FFFFFF, gun = 0xFFFFDD55;
        for (int i = 0; i < 32; i++) {
            float a = i * Mth.TWO_PI / 32;
            int px = cx + Math.round(Mth.sin(a) * 13), py = cy - Math.round(Mth.cos(a) * 13);
            g.fill(px, py, px + 1, py + 1, i % 4 == 0 ? 0xFFDCE4EA : ring);
        }
        g.fill(cx - 3, cy - 5, cx + 4, cy + 7, hull);           // hull
        g.fill(cx - 4, cy - 4, cx - 3, cy + 6, 0x60FFFFFF);     // tracks
        g.fill(cx + 4, cy - 4, cx + 5, cy + 6, 0x60FFFFFF);
        g.fill(cx, cy - 9, cx + 1, cy - 6, hull);               // hull arrow (nose)
        g.fill(cx - 1, cy - 8, cx + 2, cy - 7, hull);
        float a = turretYaw * Mth.DEG_TO_RAD;
        for (int i = 0; i <= 11; i++) {
            int px = cx + Math.round(Mth.sin(a) * i), py = cy - Math.round(Mth.cos(a) * i);
            g.fill(px, py, px + 1, py + 1, gun);
        }
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, gun);            // turret ring
        // elevation scale
        int sx = cx + 19, top = cy - 13, bottom = cy + 13;
        g.fill(sx, top, sx + 1, bottom + 1, ring);
        for (int e = -10; e <= 70; e += 10) {
            int y = bottom - Math.round((e + 10) * 26.0f / 80.0f);
            g.fill(sx - (e == 0 ? 3 : 1), y, sx + 1, y + 1, e == 0 ? 0xFFDCE4EA : ring);
        }
        int ey = bottom - Math.round((Mth.clamp(elevation, -10.0f, 70.0f) + 10.0f) * 26.0f / 80.0f);
        g.fill(sx + 2, ey, sx + 5, ey + 1, gun);
        g.fill(sx + 2, ey - 1, sx + 3, ey + 2, gun);
    }

    /** Dark rounded-corner panel behind the bottom-left readout ({@code rows} text rows under the reload bar). */
    private static void panel(GuiGraphics g, int x, int y, int rows) {
        int x0 = x - 4, y0 = y - 4, x1 = x + 152, y1 = y + 20 + rows * 12;
        g.fill(x0 + 1, y0, x1 - 1, y1, 0xA0060A0E);
        g.fill(x0, y0 + 1, x0 + 1, y1 - 1, 0xA0060A0E);
        g.fill(x1 - 1, y0 + 1, x1, y1 - 1, 0xA0060A0E);
        g.fill(x0 + 1, y0, x1 - 1, y0 + 1, 0x80A0C8DC);
    }

    /** Ring of 24 dots around the crosshair, lit as the main gun reloads; full green ring = loaded. */
    private static void reloadRing(GuiGraphics g, int width, int height, int reload, int total, float partialTick) {
        float ready = 1.0f - Mth.clamp((reload - partialTick) / total, 0.0f, 1.0f);
        int cx = width / 2, cy = height / 2, lit = Math.round(ready * 24);
        int on = reload <= 0 ? 0xC055FF55 : 0xE0FFAA00;
        for (int i = 0; i < 24; i++) {
            float a = i * Mth.TWO_PI / 24;
            int px = cx + Math.round(Mth.sin(a) * 11), py = cy - Math.round(Mth.cos(a) * 11);
            g.fill(px, py, px + 1, py + 1, i < lit ? on : 0x50FFFFFF);
        }
    }

    private static Component turretLine(TurretVehicleEntity v) {
        return tr("hud.skyforce.rhino.turret", Math.round(v.turretYaw))
                .append("   ")
                .append(tr("hud.skyforce.turret.elevation", Math.round(v.elevation)));
    }

    /** A translated HUD text (English fallback from {@link #FALLBACK}). */
    private static MutableComponent tr(String key, Object... args) {
        return Component.translatableWithFallback(key, FALLBACK.get(key), args);
    }

    /** The key a SkyKeys mapping is bound to, highlighted. */
    private static Component key(KeyMapping mapping) {
        return mapping.getTranslatedKeyMessage().copy().withStyle(ChatFormatting.YELLOW);
    }

    /** An ammo count, red when empty, "∞" for a creative pilot. */
    private static Component count(boolean free, int n) {
        return free ? Component.literal("∞") : Component.literal(String.valueOf(n)).withStyle(n == 0 ? ChatFormatting.RED : ChatFormatting.WHITE);
    }

    private static double horizontal(Vec3 a, Vec3 b) {
        return Math.sqrt((a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z));
    }

    /** World position -> GUI coordinates, or null when behind the camera. */
    @Nullable
    private static float[] project(Vec3 world, int width, int height) {
        Vector4f v = new Vector4f((float) (world.x - cameraPos.x), (float) (world.y - cameraPos.y), (float) (world.z - cameraPos.z), 1.0f);
        VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w() <= 0.05f) {
            return null;
        }
        return new float[]{(v.x() / v.w() * 0.5f + 0.5f) * width, (0.5f - v.y() / v.w() * 0.5f) * height};
    }

    private TurretHud() {}
}
