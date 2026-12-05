package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.bombs.BombChoice;
import com.craftostudio.skyforce.bombs.EmpEffect;
import com.craftostudio.skyforce.bombs.client.BombClientState;
import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.weapon.OrbitalBeaconRack;
import com.craftostudio.skyforce.weapon.WeaponGroup;
import com.mojang.math.Axis;
import immersive_aircraft.entity.EngineVehicle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Weapon HUD: lock brackets on the target with a big LOCK, an arrow at the screen edge toward a target out of view,
 * missile warning, and a compact bottom-right panel (secondary, cooldowns, lock state, key hints). Every text falls
 * back to English when the language file lacks its key.
 * <p>
 * V4 (bombs module): the bombs row shows the selected bomb type and its count, with the N / wheel hint; an EMP'd
 * vehicle loses the target brackets and shows the EMP time left.
 */
public final class WeaponHud {
    private static final int YELLOW = 0xFFFFD23C, RED = 0xFFFF3030, DARK_RED = 0xFFB02020, GREEN = 0xFF55FF55,
            GRAY = 0xFFAAAAAA, WHITE = 0xFFFFFFFF, ORANGE = 0xFFFF9A2E;

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 cameraPos = Vec3.ZERO;
    // V6: lock-tone flash (when the lock was gained) and the CCIP impact point, recomputed once per tick
    private static int flashTarget = -1;
    private static long flashStart;
    private static long ccipTick = Long.MIN_VALUE;
    @Nullable private static Vec3 ccipImpact;

    /** Called from the level render: keeps this frame's camera matrices for world -> screen projection. */
    static void capture(RenderLevelStageEvent event) {
        VIEW.set(event.getPoseStack().last().pose());
        PROJECTION.set(event.getProjectionMatrix());
        cameraPos = event.getCamera().getPosition();
    }

    static MutableComponent text(String key, String fallback, Object... args) {
        return Component.translatableWithFallback(key, fallback, args);
    }

    public static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null) return;
        missileWarning(mc, g, width, height);
        if (!WeaponInput.active) return;
        boolean emp = EmpEffect.isDisabled(mc.player);
        if (!emp) target(mc, g, partialTick, width, height); // the EMP blinds the seeker display
        if (!emp && (bombsSelected() || WeaponInput.selected == WeaponGroup.CLUSTER && WeaponInput.has(WeaponGroup.CLUSTER))) {
            ccip(mc, g, partialTick, width, height);
        }
        panel(mc, g, partialTick, width, height, emp);
    }

    /** V4 (bombs module): the local player mans a plain bomb rack aboard (N picks the bomb type). */
    public static boolean bombsAvailable() {
        return WeaponInput.active && WeaponInput.has(WeaponGroup.BOMBS);
    }

    /** V4 (bombs module): the bombs are the selected secondary group (the mouse wheel picks the bomb type). */
    public static boolean bombsSelected() {
        return bombsAvailable() && WeaponInput.selected == WeaponGroup.BOMBS;
    }

    private static void missileWarning(Minecraft mc, GuiGraphics g, int width, int height) {
        if (mc.player.getRootVehicle() instanceof EngineVehicle v && v.mslWarning > 0 && (mc.level.getGameTime() / 4) % 2 == 0) {
            big(g, mc.font, text("hud.skyforce.missile_warning", "MISSILE INCOMING!"), width / 2, height / 2 - 56, RED, 1.5f);
        }
    }

    /** Brackets and LOCK on the tracked target, or an edge arrow toward it when it is out of view. */
    private static void target(Minecraft mc, GuiGraphics g, float pt, int width, int height) {
        int id = WeaponInput.trackedTargetId();
        if (id < 0) return;
        Entity target = mc.level.getEntity(id);
        if (target == null) return;
        boolean locked = WeaponInput.lockedId >= 0;
        int color = locked ? RED : YELLOW;
        double dist = mc.player.position().distanceTo(target.position());

        AABB bb = target.getBoundingBox().move(Mth.lerp(pt, target.xOld, target.getX()) - target.getX(),
                Mth.lerp(pt, target.yOld, target.getY()) - target.getY(), Mth.lerp(pt, target.zOld, target.getZ()) - target.getZ());
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        boolean visible = true;
        for (int i = 0; i < 8 && visible; i++) {
            float[] p = project(new Vec3((i & 1) == 0 ? bb.minX : bb.maxX, (i & 2) == 0 ? bb.minY : bb.maxY, (i & 4) == 0 ? bb.minZ : bb.maxZ), width, height);
            if (p == null) {
                visible = false;
            } else {
                x0 = Math.min(x0, p[0]); y0 = Math.min(y0, p[1]); x1 = Math.max(x1, p[0]); y1 = Math.max(y1, p[1]);
            }
        }
        float cx = (x0 + x1) * 0.5f, cy = (y0 + y1) * 0.5f;
        if (!visible || cx < 0 || cx > width || cy < 0 || cy > height) {
            edgeArrow(mc, g, bb.getCenter(), width, height, color, dist);
            return;
        }
        // At least 20 px, and wide brackets that close in while the seeker locks on (slower against stealth).
        float pad = 4.0f + (locked ? 0.0f : 16.0f * (1.0f - WeaponInput.lockTicks / (float) Math.max(1, WeaponInput.lockRequired)));
        float hw = Math.max(10.0f, (x1 - x0) * 0.5f) + pad, hh = Math.max(10.0f, (y1 - y0) * 0.5f) + pad;
        int l = Math.round(cx - hw), t = Math.round(cy - hh), r = Math.round(cx + hw), b = Math.round(cy + hh);
        int len = Math.max(5, Math.min(r - l, b - t) / 4), th = locked ? 2 : 1;
        g.fill(l, t, l + len, t + th, color);      g.fill(l, t, l + th, t + len, color);
        g.fill(r - len, t, r, t + th, color);      g.fill(r - th, t, r, t + len, color);
        g.fill(l, b - th, l + len, b, color);      g.fill(l, b - len, l + th, b, color);
        g.fill(r - len, b - th, r, b, color);      g.fill(r - th, b - len, r, b, color);
        if (locked && flashTarget != id) {
            flashTarget = id;
            flashStart = mc.level.getGameTime();
        } else if (!locked) {
            flashTarget = -1;
        }
        long flash = mc.level.getGameTime() - flashStart;
        if (locked && flash < 8) { // lock tone flash: a box that snaps in on the target
            int grow = (int) ((8 - flash) * 4);
            g.renderOutline(l - grow, t - grow, r - l + 2 * grow, b - t + 2 * grow, (flash % 2 == 0) ? WHITE : RED);
        }
        if (WeaponInput.has(WeaponGroup.GUN) && dist < 400.0) leadPipper(mc, g, pt, target, dist, width, height);
        if (locked) {
            boolean blink = (mc.level.getGameTime() / 3) % 2 == 0;
            big(g, mc.font, text("hud.skyforce.lock.big", "LOCK"), (l + r) / 2, t - 20, blink ? RED : DARK_RED, 2.0f);
            g.fill((l + r) / 2 - 2, (t + b) / 2 - 2, (l + r) / 2 + 2, (t + b) / 2 + 2, RED); // pipper
        }
        g.drawCenteredString(mc.font, String.format("%.0f m", dist), (l + r) / 2, b + 3, color);
    }

    /**
     * Gun lead pipper: where to point the nose so a round (5 b/t on top of the vehicle speed, straight line) meets the
     * target, from both velocities. Diamond with a dot; drawn only when it projects on screen.
     */
    private static void leadPipper(Minecraft mc, GuiGraphics g, float pt, Entity target, double dist, int width, int height) {
        Entity own = mc.player.getRootVehicle();
        double t = dist / 5.0;  // shortcut: JetGun muzzle speed, no drop; upgrade if guns get gravity
        Vec3 rel = target.getDeltaMovement().subtract(own.getDeltaMovement());
        Vec3 aim = target.getPosition(pt).add(0.0, target.getBbHeight() * 0.5, 0.0).add(rel.scale(t));
        float[] p = project(aim, width, height);
        if (p == null) return;
        int x = Math.round(p[0]), y = Math.round(p[1]);
        for (int i = 0; i < 5; i++) {
            g.fill(x - 5 + i, y - i, x - 4 + i, y - i + 1, GREEN);
            g.fill(x + 4 - i, y - i, x + 5 - i, y - i + 1, GREEN);
            g.fill(x - 5 + i, y + i, x - 4 + i, y + i + 1, GREEN);
            g.fill(x + 4 - i, y + i, x + 5 - i, y + i + 1, GREEN);
        }
        g.fill(x, y, x + 1, y + 1, GREEN);
    }

    /**
     * CCIP for bombs: the impact point of a bomb released now (vehicle velocity, ThrowableProjectile drag 0.99 and
     * gravity 0.05 b/t^2 as in FallingOrdnance), an impact cross there and a dotted fall line up to it.
     */
    private static void ccip(Minecraft mc, GuiGraphics g, float pt, int width, int height) {
        Entity own = mc.player.getRootVehicle();
        long now = mc.level.getGameTime();
        if (now != ccipTick) {
            ccipTick = now;
            ccipImpact = null;
            Vec3 pos = own.position().add(0.0, -1.0, 0.0), vel = own.getDeltaMovement();
            for (int i = 0; i < 300 && pos.y > mc.level.getMinBuildHeight(); i++) {
                pos = pos.add(vel);
                vel = vel.scale(0.99).add(0.0, -0.05, 0.0);
                BlockPos bp = BlockPos.containing(pos);
                if (!mc.level.isLoaded(bp)) break;
                if (!mc.level.getBlockState(bp).isAir() || !mc.level.getFluidState(bp).isEmpty()) {
                    ccipImpact = pos;
                    break;
                }
            }
        }
        if (ccipImpact == null) return;
        float[] p = project(ccipImpact, width, height);
        if (p == null) return;
        int x = Math.round(p[0]), y = Math.round(p[1]);
        // dotted fall line from ahead of the vehicle down to the impact point
        float[] top = project(own.getPosition(pt).add(own.getDeltaMovement().scale(40.0)), width, height);
        int x0 = top != null ? Math.round(top[0]) : x, y0 = top != null ? Math.round(top[1]) : y - 60;
        int steps = Math.max(1, (int) (Math.hypot(x - x0, y - y0) / 4));
        for (int i = 0; i < steps; i += 2) {
            int px = x0 + (x - x0) * i / steps, py = y0 + (y - y0) * i / steps;
            g.fill(px, py, px + 1, py + 2, GREEN);
        }
        g.fill(x - 7, y, x - 2, y + 1, GREEN);
        g.fill(x + 3, y, x + 8, y + 1, GREEN);
        g.fill(x, y - 7, x + 1, y - 2, GREEN);
        g.fill(x, y + 3, x + 1, y + 8, GREEN);
        g.renderOutline(x - 3, y - 3, 7, 7, GREEN);
        g.drawCenteredString(mc.font, text("hud.skyforce.ccip", "CCIP"), x, y + 10, GREEN);
    }

    /** Arrow on the screen edge pointing toward a world position (also when it is behind the camera). */
    private static void edgeArrow(Minecraft mc, GuiGraphics g, Vec3 world, int width, int height, int color, double dist) {
        Vector4f v = new Vector4f((float) (world.x - cameraPos.x), (float) (world.y - cameraPos.y), (float) (world.z - cameraPos.z), 1.0f);
        VIEW.transform(v); // view space: x right, y up, the camera looks down -z
        float dx = v.x(), dy = -v.y();
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1.0e-4f) {
            dx = 0.0f;
            dy = 1.0f;
            len = 1.0f;
        }
        float ux = dx / len, uy = dy / len;
        float hw = width * 0.5f - 22.0f, hh = height * 0.5f - 22.0f;
        float k = Math.min(hw / Math.max(1.0e-4f, Math.abs(ux)), hh / Math.max(1.0e-4f, Math.abs(uy)));
        float x = width * 0.5f + ux * k, y = height * 0.5f + uy * k;
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0f);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(uy, ux)));
        for (int i = 0; i < 12; i++) { // filled triangle, tip at +x
            int half = Math.max(1, i * 7 / 12);
            g.fill(-i - 1, -half, -i, half + 1, color);
        }
        g.pose().popPose();
        g.drawCenteredString(mc.font, String.format("%.0f m", dist), Math.round(x - ux * 22.0f), Math.round(y - uy * 22.0f) - 4, color);
    }

    /** World position -> GUI coordinates, or null when behind the camera. */
    @Nullable
    private static float[] project(Vec3 world, int width, int height) {
        Vector4f v = new Vector4f((float) (world.x - cameraPos.x), (float) (world.y - cameraPos.y), (float) (world.z - cameraPos.z), 1.0f);
        VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w() <= 0.05f) return null;
        return new float[]{(v.x() / v.w() * 0.5f + 0.5f) * width, (0.5f - v.y() / v.w() * 0.5f) * height};
    }

    /** Centered text drawn {@code scale} times larger. */
    static void big(GuiGraphics g, Font font, Component text, int x, int y, int color, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0f);
        g.pose().scale(scale, scale, 1.0f);
        g.drawCenteredString(font, text, 0, 0, color);
        g.pose().popPose();
    }

    private record Row(Component label, int color, float cooldown, boolean selected) { // cooldown < 0: text only
        Row(Component label, int color, float cooldown) {
            this(label, color, cooldown, false);
        }
    }

    private static void panel(Minecraft mc, GuiGraphics g, float partialTick, int width, int height, boolean emp) {
        Font font = mc.font;
        long now = mc.level.getGameTime();
        boolean blink = (now / 5) % 2 == 0;
        int secondaries = WeaponInput.secondaryCount();
        List<Row> rows = new ArrayList<>();

        if (emp) {
            int seconds = (EmpEffect.ticksLeft(mc.player) + 19) / 20;
            rows.add(new Row(text("hud.skyforce.emp.short", "EMP: systems down %s s", seconds), blink ? RED : DARK_RED, -1));
        }
        Component secondary = secondaries > 0 ? WeaponInput.selected.displayName() : WeaponGroup.NONE.displayName();
        rows.add(new Row(text("hud.skyforce.secondary", "Secondary: %s", secondary), WHITE, -1));

        for (WeaponGroup group : WeaponInput.SECONDARIES) {
            if (!WeaponInput.has(group)) continue;
            if (group == WeaponGroup.BOMBS) {
                bombRows(mc, rows, now, secondaries);
            } else if (group == WeaponGroup.BEACON) {
                // Server-synced recharge mirror: the gunner's item cooldown on the rack.
                float left = mc.player.getCooldowns().getCooldownPercent(SkyItems.ORBITAL_BEACON_RACK.get(), partialTick);
                MutableComponent label = marked(group, secondaries);
                if (left > 0.0f) label.append(Component.literal(" " + (int) Math.ceil(left * OrbitalBeaconRack.rechargeTicks() / 20.0f) + " s"));
                rows.add(new Row(label, WHITE, left, WeaponInput.selected == group));
            } else {
                rows.add(new Row(marked(group, secondaries), WHITE, WeaponInput.groupCooldown(now, WeaponInput.last(group), group.cooldown()),
                        WeaponInput.selected == group));
            }
        }
        if (WeaponInput.has(WeaponGroup.FLARES)) {
            rows.add(new Row(WeaponGroup.FLARES.displayName(SkyKeys.FLARES.getTranslatedKeyMessage()), WHITE,
                    WeaponInput.groupCooldown(now, WeaponInput.last(WeaponGroup.FLARES), WeaponGroup.FLARES.cooldown())));
        }
        if (WeaponInput.has(WeaponGroup.MISSILES) && WeaponInput.selected == WeaponGroup.MISSILES) {
            rows.add(new Row(text("hud.skyforce.missile_salvo", "Salvo x%s (wheel)", WeaponInput.salvo), GRAY, -1));
            if (WeaponInput.lockedId >= 0) {
                rows.add(new Row(stealthy(text("hud.skyforce.lock.locked", "LOCKED")), blink ? RED : DARK_RED, -1));
            } else if (WeaponInput.candidateId >= 0 && WeaponInput.lockTicks > 0) {
                int pct = WeaponInput.lockTicks * 100 / Math.max(1, WeaponInput.lockRequired);
                rows.add(new Row(stealthy(text("hud.skyforce.lock.locking", "LOCKING %s%%", pct)), YELLOW, -1));
            } else {
                rows.add(new Row(text("hud.skyforce.lock.search", "SEARCH"), GRAY, -1));
            }
            if (WeaponInput.candidateCount >= 2) {
                rows.add(new Row(text("hud.skyforce.lock.cycle_hint", "%s: next target (%s)",
                        SkyKeys.CYCLE_TARGET.getTranslatedKeyMessage(), WeaponInput.candidateCount), GRAY, -1));
            }
        }
        if (WeaponInput.has(WeaponGroup.BEACON)) {
            boolean away = now - WeaponInput.beaconReleased < WeaponInput.BEACON_AWAY_TICKS && now >= WeaponInput.beaconReleased
                    && mc.player.getCooldowns().isOnCooldown(SkyItems.ORBITAL_BEACON_RACK.get()); // the server took it
            if (away) {
                rows.add(new Row(text("hud.skyforce.beacon.away", "BEACON AWAY: strike on impact"), ORANGE, -1));
            } else if (WeaponInput.selected == WeaponGroup.BEACON) {
                rows.add(new Row(text("hud.skyforce.beacon.warning", "ORBITAL STRIKE ARMED: drop it far from you!"), blink ? RED : DARK_RED, -1));
            }
        }
        rows.add(new Row(keyHint(secondaries), GRAY, -1));

        // V6 panel: header strip, selected slot highlighted (accent bar), segmented reload bars.
        final int barWidth = 34, lineHeight = 11, header = 12;
        Component title = text("hud.skyforce.panel.title", "WEAPONS");
        int textWidth = font.width(title);
        for (Row row : rows) textWidth = Math.max(textWidth, font.width(row.label()) + (row.cooldown() >= 0 ? barWidth + 6 : 0));
        int panelWidth = textWidth + 12, panelHeight = rows.size() * lineHeight + 6 + header;
        int x0 = width - panelWidth - 4, y0 = height - panelHeight - 4;
        g.fill(x0, y0, width - 4, height - 4, 0xA0060A0E);
        g.fill(x0, y0, width - 4, y0 + header, 0xC0142028);
        g.renderOutline(x0, y0, panelWidth, panelHeight, 0x80A0C8DC);
        g.fill(x0, y0 + header, width - 4, y0 + header + 1, 0x80A0C8DC);
        g.drawString(font, title, x0 + 6, y0 + 2, 0xFFA0C8DC, true);

        int y = y0 + header + 4;
        for (Row row : rows) {
            if (row.selected()) {
                g.fill(x0 + 1, y - 2, width - 5, y + lineHeight - 2, 0x4055FF55);
                g.fill(x0 + 1, y - 2, x0 + 3, y + lineHeight - 2, GREEN);
            }
            g.drawString(font, row.label(), x0 + 6, y, row.color(), true);
            if (row.cooldown() >= 0) {
                int bx1 = width - 9, bx0 = bx1 - barWidth, by = y + 2;
                boolean ready = row.cooldown() <= 0.0f;
                g.fill(bx0 - 1, by - 1, bx1 + 1, by + 5, 0xFF101010);
                g.fill(bx0, by, bx1, by + 4, 0xFF303030);
                g.fill(bx0, by, bx0 + Math.round(barWidth * (1.0f - row.cooldown())), by + 4, ready ? GREEN : YELLOW);
                for (int i = 1; i < 5; i++) g.fill(bx0 + barWidth * i / 5, by, bx0 + barWidth * i / 5 + 1, by + 4, 0x80000000);
            }
            y += lineHeight;
        }
    }

    /**
     * V4 bombs: "> Bombs: Nuclear bomb x1" (type colour, cooldown bar), then while bombs are selected and there is a
     * choice "N / wheel: next bomb (k types)". Before the server's stock arrives, the plain row.
     */
    private static void bombRows(Minecraft mc, List<Row> rows, long now, int secondaries) {
        float cooldown = WeaponInput.groupCooldown(now, WeaponInput.last(WeaponGroup.BOMBS), WeaponGroup.BOMBS.cooldown());
        Entity vehicle = mc.player.getVehicle();
        if (vehicle == null || !BombClientState.known(vehicle.getId())) {
            rows.add(new Row(marked(WeaponGroup.BOMBS, secondaries), WHITE, cooldown, WeaponInput.selected == WeaponGroup.BOMBS));
            return;
        }
        // only the selected type drops (never the next one in stock): show it even when it is empty
        int choice = BombClientState.choice();
        boolean inStock = BombClientState.available(choice);
        MutableComponent label = marked(WeaponGroup.BOMBS, secondaries).append(": ").append(BombChoice.name(choice));
        if (inStock) {
            int count = BombClientState.count(choice);
            label.append(count == BombChoice.UNLIMITED ? " ∞" : " ×" + count);
            boolean low = count != BombChoice.UNLIMITED && count <= 1 && (now / 5) % 2 == 0; // low-stock blink
            rows.add(new Row(label, low ? RED : BombChoice.color(choice), cooldown, WeaponInput.selected == WeaponGroup.BOMBS));
        } else {
            label.append(" ").append(text("hud.skyforce.bomb.empty", "empty"));
            rows.add(new Row(label, GRAY, cooldown, WeaponInput.selected == WeaponGroup.BOMBS));
        }
        int types = BombClientState.availableTypes();
        if (WeaponInput.selected == WeaponGroup.BOMBS && (types >= 2 || types >= 1 && !inStock)) {
            rows.add(new Row(text("hud.skyforce.bomb.next", "%s / wheel: next bomb (%s types)",
                    SkyKeys.NEXT_BOMB.getTranslatedKeyMessage(), types), GRAY, -1));
        }
    }

    /** "F fire · C secondary · X switch" with the live key names (switch only with a choice). */
    private static Component keyHint(int secondaries) {
        MutableComponent hint = text("hud.skyforce.keys.fire", "%s fire", SkyKeys.FIRE_PRIMARY.getTranslatedKeyMessage());
        if (secondaries > 0) {
            hint.append(" · ").append(text("hud.skyforce.keys.secondary", "%s secondary", SkyKeys.FIRE_SECONDARY.getTranslatedKeyMessage()));
        }
        if (secondaries >= 2) {
            hint.append(" · ").append(text("hud.skyforce.keys.switch", "%s switch", SkyKeys.NEXT_WEAPON.getTranslatedKeyMessage()));
        }
        return hint;
    }

    /** "> Missiles" for the selected secondary when there is a choice, plain otherwise. */
    private static MutableComponent marked(WeaponGroup group, int secondaries) {
        boolean sel = WeaponInput.selected == group && secondaries >= 2;
        return sel ? Component.literal("> ").append(group.displayName()) : group.displayName();
    }

    /** Appends the stealth tag while the seeker works on a stealthy target. */
    private static Component stealthy(MutableComponent label) {
        return WeaponInput.stealthTarget ? label.append(" ").append(text("hud.skyforce.lock.stealth", "(STEALTH)")) : label;
    }

    private WeaponHud() {}
}
