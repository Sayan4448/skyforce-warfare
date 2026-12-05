package com.craftostudio.skyforce.cinema.client;

import com.craftostudio.skyforce.config.SkyClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * V9 cinematics of the player who fired (sent by CinemaHooks): missile launcher, nuclear blast, alien invasion.
 * They follow a script timed from the server's numbers; the missile and the ship are followed when their entity is
 * found near where the script expects it, and a guessed path is used otherwise.
 */
public final class SceneCinematics {
    private static final String K = "hud.skyforce.cinema.";

    /** Pad, ignition, tracked climb, high view, dive on the target, impact from afar. */
    public static void launcher(Vec3 pad, Vec3 target, int type, int hopTicks) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !SkyClientConfig.on(SkyClientConfig.CINEMATIC_LAUNCHER)) return;
        if (p.position().distanceToSqr(target) < 48 * 48) return; // defence in depth: free to run in the blast zone
        int hop = Mth.clamp(hopTicks, 50, 600);
        boolean near = loaded(target);
        Vec3 dir = ShotMath.horizontalDir(pad, target, p.getYRot());
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        int a = Math.max(8, hop * 12 / 100), b = Math.max(8, hop / 10), c = hop * (near ? 28 : 50) / 100, d = hop * 22 / 100;
        int e = Math.max(8, hop - 6 - a - b - c - d);
        Track up = new Track(), down = new Track();
        Vec3 apex = target.subtract(dir.scale(35)).add(0, 110, 0);

        List<Shot> shots = new ArrayList<>();
        shots.add(SimpleShot.of(a, (t, pt, out) -> {
            float k = ShotMath.smooth(t / a);
            out.pos(pad.add(side.scale(7 - 2 * k)).subtract(dir.scale(3)).add(0, 2.2, 0)).lookAt(pad.add(0, 1.2, 0)).fov(55f - 10f * k);
        }).title(K + "launcher.pad", "ON THE PAD").fadeIn(0x000000, 8));
        shots.add(SimpleShot.of(b, (t, pt, out) -> out.pos(pad.add(side.scale(3.5)).add(dir.scale(2)).add(0, 1.8, 0))
                .lookAt(pad.add(0, 2.5 + t * 0.5, 0)).fov(78f))
                .onTick(t -> up.seek(pad, 16, 0)).title(K + "launcher.ignition", "IGNITION").shake(0.9f, 0f).fadeIn(0xFFB060, 3));
        shots.add(SimpleShot.of(c, (t, pt, out) -> {
            float s = a + b + t; // ticks since the launch
            Vec3 guess = pad.add(dir.scale(s * 0.15)).add(0, Math.min(250.0, 0.6 * s + 0.035 * s * s), 0);
            out.pos(pad.subtract(dir.scale(18)).add(side.scale(12)).add(0, 5, 0)).lookAt(up.pos(pt, guess))
                    .fov(Mth.lerp(ShotMath.smooth(t / c), 62f, 38f));
        }).onTick(t -> up.seek(up.last != null ? up.last : pad, 24, 1)).title(K + "launcher.climb", "CLIMB").shake(0.25f, 0f));
        if (near) {
            shots.add(SimpleShot.of(d, (t, pt, out) -> out.pos(target.subtract(dir.scale(45)).add(0, 95 - 10 * t / d, 0))
                    .lookAt(target).fov(55f)).title(K + "launcher.high", "TARGET IN SIGHT"));
            shots.add(SimpleShot.of(e, (t, pt, out) -> {
                Vec3 m = down.pos(pt, diveGuess(apex, target, t / e));
                out.pos(m.subtract(dir.scale(14)).add(side.scale(4)).add(0, 9, 0)).lookAt(target).fov(75f);
            }).onTick(t -> down.seek(down.last != null ? down.last : diveGuess(apex, target, (float) t / e), 70, -1))
                    .title(K + "launcher.dive", "TERMINAL DIVE").shake(0.3f, 0f).fadeOut(0xFFFFFF, 0));
            shots.add(SimpleShot.of(90, (t, pt, out) -> out.pos(target.subtract(dir.scale(70)).add(side.scale(22)).add(0, 24, 0))
                    .lookAt(target.add(0, 4, 0)).fov(60f + 6f * ShotMath.smooth(t / 90f)))
                    .title(K + "impact", "IMPACT").slow(0.35f, 12).shake(1.4f, 40f).fadeIn(0xFFFFFF, 4));
        } else {
            // target out of the loaded world: stay with the launcher and watch the horizon
            shots.add(SimpleShot.of(hop - a - b - c + 60, (t, pt, out) -> {
                Vec3 cam = pad.subtract(dir.scale(30)).add(0, 14, 0);
                out.pos(cam).lookAt(target.x, cam.y + 12, target.z).fov(50f);
            }).title(K + "launcher.high", "TARGET IN SIGHT"));
        }
        CinematicDirector.play(Cinematic.of(shots));
    }

    /** Flash, fireball, the mushroom climbing seen from afar, the shockwave reaching the player. */
    public static void nuke(Vec3 center, float radius) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !SkyClientConfig.on(SkyClientConfig.CINEMATIC_NUKE)) return;
        double dist = p.position().distanceTo(center);
        if (dist < radius * 1.5 + 16.0) return; // defence in depth
        Vec3 to = ShotMath.horizontalDir(center, p.position(), p.getYRot() + 180f); // from the blast toward the player
        Vec3 side = new Vec3(-to.z, 0, to.x);
        double far = Math.min(dist, Math.max(radius * 3.2, 130.0)), close = Math.min(dist, Math.max(radius * 2.0, 80.0));
        Vec3 home = p.position();

        CinematicDirector.play(Cinematic.of(
                SimpleShot.of(12, (t, pt, out) -> out.pos(center.add(to.scale(far)).add(0, 18, 0)).lookAt(center.add(0, 6, 0)).fov(50f))
                        .title(K + "nuke.flash", "FLASH").slow(0.4f, 8).fadeIn(0xFFFFFF, 12).fadeOut(0xFFFFFF, 2),
                SimpleShot.of(45, (t, pt, out) -> out.pos(center.add(to.scale(close)).add(side.scale(close * 0.25)).add(0, 10, 0))
                        .lookAt(center.add(0, radius * 0.3, 0)).fov(48f - 6f * ShotMath.smooth(t / 45f)))
                        .title(K + "nuke.fireball", "FIREBALL").shake(0.6f, 0f).fadeIn(0xFFFFFF, 4),
                SimpleShot.of(130, (t, pt, out) -> out.pos(center.add(to.scale(far)).add(side.scale(far * 0.3)).add(0, 26, 0))
                        .lookAt(center.add(0, Mth.lerp(ShotMath.smooth(t / 110f), radius * 0.3, radius * 1.7), 0))
                        .fov(62f + 10f * ShotMath.smooth(t / 130f)))
                        .title(K + "nuke.mushroom", "MUSHROOM CLOUD"),
                SimpleShot.of(70, (t, pt, out) -> out.pos(home.add(to.scale(5)).add(side.scale(2)).add(0, 3, 0))
                        .lookAt(center.add(0, radius * 0.8, 0)).fov(80f))
                        .title(K + "nuke.shockwave", "SHOCKWAVE").shake(1.8f, -1f)));
    }

    /** The sky twists, the wormhole opens, the ship comes out, the tripods reach the ground. */
    public static void aliens(Vec3 target, Vec3 wormhole, int mode) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !SkyClientConfig.on(SkyClientConfig.CINEMATIC_ALIENS)) return;
        if (p.position().distanceToSqr(target) < 32 * 32) return; // defence in depth
        boolean near = loaded(target);
        Vec3 dir = ShotMath.horizontalDir(p.position(), target, p.getYRot());
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        Vec3 base = near ? target.subtract(dir.scale(38)) : p.position();
        Track ship = new Track();

        List<Shot> shots = new ArrayList<>();
        shots.add(SimpleShot.of(50, (t, pt, out) -> out.pos(base.add(0, 3, 0)).lookAt(wormhole).fov(72f).roll(5f * Mth.sin(t * 0.12f)))
                .title(K + "aliens.sky", "THE SKY TWISTS").shake(0.35f, 0f).fadeIn(0x000000, 8));
        shots.add(SimpleShot.of(60, (t, pt, out) -> out.pos(wormhole.subtract(dir.scale(50)).add(side.scale(10)).add(0, -14, 0))
                .lookAt(wormhole).fov(Mth.lerp(ShotMath.smooth(t / 60f), 62f, 44f)))
                .onTick(t -> ship.seek(wormhole, 48, 0)).title(K + "aliens.wormhole", "WORMHOLE"));
        shots.add(SimpleShot.of(90, (t, pt, out) -> out.pos(wormhole.add(side.scale(55)).subtract(dir.scale(10)).add(0, -6, 0))
                .lookAt(ship.pos(pt, wormhole.lerp(target, 0.35 * ShotMath.smooth(t / 90f)))).fov(55f))
                .onTick(t -> ship.seek(ship.last != null ? ship.last : wormhole, 48, 0)).title(K + "aliens.ship", "THE SHIP EMERGES"));
        if (near) {
            shots.add(SimpleShot.of(110, (t, pt, out) -> out.pos(target.add(side.scale(24)).subtract(dir.scale(14)).add(0, 2.5, 0))
                    .lookAt(target.add(0, 7, 0)).fov(68f))
                    .title(K + "aliens.tripods", "TRIPODS ON THE GROUND").shake(0.8f, -1f));
        }
        CinematicDirector.play(Cinematic.of(shots));
    }

    private static Vec3 diveGuess(Vec3 apex, Vec3 target, float k) {
        k = Mth.clamp(k, 0f, 1f);
        return apex.lerp(target, k * k);
    }

    private static boolean loaded(Vec3 v) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.hasChunk(Mth.floor(v.x) >> 4, Mth.floor(v.z) >> 4);
    }

    /** Follows one moving entity (the missile, the ship) without knowing its class: the gameplay modules own those. */
    private static final class Track {
        private int id = -1;
        @Nullable Vec3 last;

        @Nullable
        private Entity entity() {
            ClientLevel level = Minecraft.getInstance().level;
            Entity e = level == null || id < 0 ? null : level.getEntity(id);
            return e == null || e.isRemoved() ? null : e;
        }

        /**
         * Once per tick: keeps the followed entity, or takes the nearest moving one within {@code radius} of
         * {@code around} ({@code vertical} > 0: only rising, < 0: only falling).
         */
        void seek(Vec3 around, double radius, int vertical) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null) return;
            Entity e = entity();
            if (e != null) {
                last = e.position();
                return;
            }
            id = -1;
            double best = radius * radius;
            for (Entity c : level.entitiesForRendering()) {
                if (c instanceof Player || c instanceof Marker || c instanceof ItemEntity) continue;
                double dy = c.getY() - c.yo;
                double moved = Mth.square(c.getX() - c.xo) + dy * dy + Mth.square(c.getZ() - c.zo);
                if (moved < 0.04 || (vertical > 0 && dy <= 0) || (vertical < 0 && dy >= 0)) continue;
                double dist = c.position().distanceToSqr(around);
                if (dist < best) {
                    best = dist;
                    id = c.getId();
                    last = c.position();
                }
            }
        }

        Vec3 pos(float partialTick, Vec3 guess) {
            Entity e = entity();
            return e != null ? e.getPosition(partialTick) : guess;
        }
    }

    private SceneCinematics() {}
}
