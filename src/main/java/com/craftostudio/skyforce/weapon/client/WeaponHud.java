package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.weapon.BombRack;
import com.craftostudio.skyforce.weapon.FlareLauncher;
import com.craftostudio.skyforce.weapon.MissileLauncher;
import immersive_aircraft.entity.EngineVehicle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** Weapon HUD: lock box on the target, missile warning, and a bottom-right panel (secondary, lock, cooldowns). */
public final class WeaponHud {
    private static final int YELLOW = 0xFFFFD23C, RED = 0xFFFF3030, GREEN = 0xFF55FF55, GRAY = 0xFFAAAAAA, WHITE = 0xFFFFFFFF;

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
        if (mc.options.hideGui || mc.player == null || mc.level == null) return;
        missileWarning(mc, g, width, height);
        if (!WeaponInput.active) return;
        lockBox(mc, g, partialTick, width, height);
        panel(mc, g, width, height);
    }

    private static void missileWarning(Minecraft mc, GuiGraphics g, int width, int height) {
        if (mc.player.getRootVehicle() instanceof EngineVehicle v && v.mslWarning > 0 && (mc.level.getGameTime() / 4) % 2 == 0) {
            g.drawCenteredString(mc.font, Component.translatable("hud.skyforce.missile_warning"), width / 2, height / 2 - 48, RED);
        }
    }

    private static void lockBox(Minecraft mc, GuiGraphics g, float pt, int width, int height) {
        boolean locked = WeaponInput.lockedId >= 0;
        int id = locked ? WeaponInput.lockedId : WeaponInput.candidateId;
        if (id < 0 || (!locked && WeaponInput.lockTicks <= 0)) return;
        Entity target = mc.level.getEntity(id);
        if (target == null) return;

        AABB bb = target.getBoundingBox().move(Mth.lerp(pt, target.xOld, target.getX()) - target.getX(),
                Mth.lerp(pt, target.yOld, target.getY()) - target.getY(), Mth.lerp(pt, target.zOld, target.getZ()) - target.getZ());
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] p = project(new Vec3((i & 1) == 0 ? bb.minX : bb.maxX, (i & 2) == 0 ? bb.minY : bb.maxY, (i & 4) == 0 ? bb.minZ : bb.maxZ), width, height);
            if (p == null) return; // behind the camera
            x0 = Math.min(x0, p[0]); y0 = Math.min(y0, p[1]); x1 = Math.max(x1, p[0]); y1 = Math.max(y1, p[1]);
        }
        // At least 16 px, and wide brackets that close in while the seeker locks on.
        float pad = 3.0f + (locked ? 0.0f : 14.0f * (1.0f - WeaponInput.lockTicks / (float) WeaponInput.LOCK_TICKS));
        float cx = (x0 + x1) * 0.5f, cy = (y0 + y1) * 0.5f;
        float hw = Math.max(8.0f, (x1 - x0) * 0.5f) + pad, hh = Math.max(8.0f, (y1 - y0) * 0.5f) + pad;
        int l = Math.round(cx - hw), t = Math.round(cy - hh), r = Math.round(cx + hw), b = Math.round(cy + hh);
        int color = locked ? RED : YELLOW;
        int len = Math.max(4, Math.min(r - l, b - t) / 4);
        g.fill(l, t, l + len, t + 1, color);      g.fill(l, t, l + 1, t + len, color);
        g.fill(r - len, t, r, t + 1, color);      g.fill(r - 1, t, r, t + len, color);
        g.fill(l, b - 1, l + len, b, color);      g.fill(l, b - len, l + 1, b, color);
        g.fill(r - len, b - 1, r, b, color);      g.fill(r - 1, b - len, r, b, color);
        if (locked) {
            g.drawCenteredString(mc.font, Component.translatable("hud.skyforce.lock.locked"), (l + r) / 2, t - 10, RED);
            double dist = mc.player.position().distanceTo(target.position());
            g.drawCenteredString(mc.font, String.format("%.0f m", dist), (l + r) / 2, b + 2, RED);
        }
    }

    /** World position -> GUI coordinates, or null when behind the camera. */
    private static float[] project(Vec3 world, int width, int height) {
        Vector4f v = new Vector4f((float) (world.x - cameraPos.x), (float) (world.y - cameraPos.y), (float) (world.z - cameraPos.z), 1.0f);
        VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w() <= 0.05f) return null;
        return new float[]{(v.x() / v.w() * 0.5f + 0.5f) * width, (0.5f - v.y() / v.w() * 0.5f) * height};
    }

    private record Row(Component label, int color, float cooldown) {} // cooldown < 0: text only

    private static void panel(Minecraft mc, GuiGraphics g, int width, int height) {
        Font font = mc.font;
        long now = mc.level.getGameTime();
        List<Row> rows = new ArrayList<>();

        Component secondary = WeaponInput.hasMissiles || WeaponInput.hasBombs
                ? Component.translatable(WeaponInput.selected == WeaponInput.Secondary.MISSILES ? "hud.skyforce.missiles" : "hud.skyforce.bombs")
                : Component.translatable("hud.skyforce.none");
        rows.add(new Row(Component.translatable("hud.skyforce.secondary", secondary), WHITE, -1));

        if (WeaponInput.hasMissiles) {
            rows.add(new Row(marked(WeaponInput.Secondary.MISSILES, "hud.skyforce.missiles"), WHITE,
                    WeaponInput.groupCooldown(now, WeaponInput.lastMissile, MissileLauncher.COOLDOWN)));
        }
        if (WeaponInput.hasBombs) {
            rows.add(new Row(marked(WeaponInput.Secondary.BOMBS, "hud.skyforce.bombs"), WHITE,
                    WeaponInput.groupCooldown(now, WeaponInput.lastBomb, BombRack.COOLDOWN)));
        }
        if (WeaponInput.hasFlares) {
            rows.add(new Row(Component.translatable("hud.skyforce.flares", WeaponClientSetup.FLARES.getTranslatedKeyMessage()), WHITE,
                    WeaponInput.groupCooldown(now, WeaponInput.lastFlares, FlareLauncher.COOLDOWN)));
        }
        if (WeaponInput.hasMissiles && WeaponInput.selected == WeaponInput.Secondary.MISSILES) {
            if (WeaponInput.lockedId >= 0) {
                boolean blink = (now / 5) % 2 == 0;
                rows.add(new Row(Component.translatable("hud.skyforce.lock.locked"), blink ? RED : 0xFFB02020, -1));
            } else if (WeaponInput.candidateId >= 0 && WeaponInput.lockTicks > 0) {
                int pct = WeaponInput.lockTicks * 100 / WeaponInput.LOCK_TICKS;
                rows.add(new Row(Component.translatable("hud.skyforce.lock.locking", pct), YELLOW, -1));
            } else {
                rows.add(new Row(Component.translatable("hud.skyforce.lock.search"), GRAY, -1));
            }
        }
        if (WeaponInput.hasMissiles && WeaponInput.hasBombs) {
            rows.add(new Row(Component.translatable("hud.skyforce.switch_hint", WeaponClientSetup.NEXT_WEAPON.getTranslatedKeyMessage()), GRAY, -1));
        }

        final int barWidth = 34, lineHeight = 11;
        int textWidth = 0;
        for (Row row : rows) textWidth = Math.max(textWidth, font.width(row.label()) + (row.cooldown() >= 0 ? barWidth + 6 : 0));
        int panelWidth = textWidth + 8, panelHeight = rows.size() * lineHeight + 5;
        int x0 = width - panelWidth - 4, y0 = height - panelHeight - 4;
        g.fill(x0, y0, width - 4, height - 4, 0x90000000);

        int y = y0 + 4;
        for (Row row : rows) {
            g.drawString(font, row.label(), x0 + 4, y, row.color(), true);
            if (row.cooldown() >= 0) {
                int bx1 = width - 8, bx0 = bx1 - barWidth, by = y + 3;
                boolean ready = row.cooldown() <= 0.0f;
                g.fill(bx0, by, bx1, by + 3, 0xFF303030);
                g.fill(bx0, by, bx0 + Math.round(barWidth * (1.0f - row.cooldown())), by + 3, ready ? GREEN : YELLOW);
            }
            y += lineHeight;
        }
    }

    /** "> Missiles" for the selected secondary, plain otherwise. */
    private static Component marked(WeaponInput.Secondary group, String key) {
        boolean sel = WeaponInput.selected == group && WeaponInput.hasMissiles && WeaponInput.hasBombs;
        return sel ? Component.literal("> ").append(Component.translatable(key)) : Component.translatable(key);
    }

    private WeaponHud() {}
}
