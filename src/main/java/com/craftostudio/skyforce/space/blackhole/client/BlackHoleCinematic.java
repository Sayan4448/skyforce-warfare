package com.craftostudio.skyforce.space.blackhole.client;

import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.space.blackhole.BlackHoleEntity;
import com.craftostudio.skyforce.space.blackhole.BlackHoleRemoteItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The user's black hole cinematic (client config {@code cinematicSpace}), timed on the hole's own clock:
 * <ol>
 * <li>"SINGULARITY": from the user's side, a slow push in while the hole tears open;</li>
 * <li>"GRAVITATIONAL PULL": a slow orbit around the core while it swallows blocks and creatures;</li>
 * <li>"COLLAPSE": pulled back, the core shrinks, implodes (flash, shock ring) and the crater forms, until it fades.</li>
 * </ol>
 * Never started inside the blast zone (decided by the server, checked again here). The director holds the player still
 * and gives the view back at once if he is hurt; Shift skips.
 */
public final class BlackHoleCinematic {
    public static void start(BlackHoleVisuals.Hole hole) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (BlackHoleRemoteItem.inDanger(player.position(), hole.target, hole.core, hole.radius)) return; // defence in depth
        Vec3 dir = ShotMath.horizontalDir(player.position(), hole.target, player.getYRot());
        CinematicDirector.play(Cinematic.of(
                new OpenShot(hole, dir),
                new PullShot(hole, dir),
                new CollapseShot(hole, dir)));
    }

    /** Shared: ends when the hole is gone or its clock passes {@code until}. */
    private abstract static class HoleShot implements Shot {
        final BlackHoleVisuals.Hole hole;
        final Vec3 dir, side;
        double lift = Double.NaN;

        HoleShot(BlackHoleVisuals.Hole hole, Vec3 dir) {
            this.hole = hole;
            this.dir = dir;
            this.side = new Vec3(-dir.z, 0.0, dir.x);
        }

        float time(float partialTick) {
            return hole.clock.render(partialTick);
        }

        abstract float until();

        @Override
        public boolean tick(int t) {
            return !hole.alive() || hole.clock.age() >= until();
        }

        /** Raises the camera out of the ground once per shot. */
        Vec3 clear(Vec3 p) {
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(p, 30);
            return p.add(0.0, lift, 0.0);
        }
    }

    /** 1: the rift opens. */
    private static final class OpenShot extends HoleShot {
        OpenShot(BlackHoleVisuals.Hole hole, Vec3 dir) {
            super(hole, dir);
        }

        @Override
        float until() {
            return BlackHoleEntity.OPEN_TICKS + 20;
        }

        @Override
        public int maxTicks() {
            return 80;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            float k = Mth.clamp(age / until(), 0.0f, 1.0f);
            float e = ShotMath.smooth(k);
            double dist = Math.max(18.0, hole.radius * 1.6) * (1.25 - 0.3 * e);
            Vec3 base = hole.core.subtract(dir.scale(dist)).add(side.scale(dist * 0.25)).add(0.0, -hole.coreMax() * 0.5 + 2.0 * e, 0.0);
            out.pos(clear(base));
            out.lookAt(hole.core).fov(Mth.lerp(e, 62.0f, 54.0f)).roll(3.0f * (1.0f - e));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.black_hole.open", "SINGULARITY");
        }

        @Override
        public int fadeInTicks() {
            return 8;
        }

        @Override
        public int fadeOutTicks() {
            return 3;
        }
    }

    /** 2: orbit around the core while it pulls. */
    private static final class PullShot extends HoleShot {
        PullShot(BlackHoleVisuals.Hole hole, Vec3 dir) {
            super(hole, dir);
        }

        @Override
        float until() {
            return hole.collapseAt - 10;
        }

        @Override
        public int maxTicks() {
            return 400;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            float span = Math.max(1.0f, until() - (BlackHoleEntity.OPEN_TICKS + 20));
            float k = Mth.clamp((age - BlackHoleEntity.OPEN_TICKS - 20) / span, 0.0f, 1.0f);
            double ang = Math.toRadians(-35.0 + 110.0 * k);
            double r = Math.max(14.0, hole.radius * 1.05) * (1.0 - 0.15 * k);
            Vec3 back = dir.scale(-1.0);
            Vec3 around = back.scale(Math.cos(ang)).add(side.scale(Math.sin(ang)));
            Vec3 base = hole.core.add(around.scale(r)).add(0.0, hole.coreMax() * (1.2 + 0.6 * Mth.sin(k * Mth.PI)), 0.0);
            out.pos(clear(base));
            out.lookAt(hole.core).fov(58.0f).roll(-4.0f * Mth.sin(k * Mth.PI));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.black_hole.pull", "GRAVITATIONAL PULL - POWER %s/5", hole.power);
        }

        @Override
        public int fadeInTicks() {
            return 3;
        }

        @Override
        public int fadeOutTicks() {
            return 2;
        }
    }

    /** 3: collapse and implosion, from farther back, until the effect fades. */
    private static final class CollapseShot extends HoleShot {
        CollapseShot(BlackHoleVisuals.Hole hole, Vec3 dir) {
            super(hole, dir);
        }

        @Override
        float until() {
            return hole.endAt() - 6;
        }

        @Override
        public int maxTicks() {
            return 140;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            float since = age - hole.implodeAt();
            float k = Mth.clamp((age - (hole.collapseAt - 10)) / 70.0f, 0.0f, 1.0f);
            double dist = (hole.radius * 2.0 + 22.0) * (1.0 + 0.1 * k);
            Vec3 base = hole.target.subtract(dir.scale(dist)).add(side.scale(dist * 0.3)).add(0.0, hole.radius * 0.6 + 10.0, 0.0);
            out.pos(clear(base));
            // look at the core, then down at the crater once it implodes
            float down = BlackHoleVisuals.smooth(0.0f, 20.0f, since);
            Vec3 look = hole.core.lerp(hole.target, down * 0.7);
            out.lookAt(look);
            float punch = since > 0.0f ? (float) Math.exp(-since / 6.0) : 0.0f;
            out.fov(66.0f + 10.0f * punch);
            out.yaw += punch * 1.4f * Mth.sin(age * 6.3f);
            out.pitch += punch * 1.1f * Mth.sin(age * 4.9f + 1.0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.black_hole.collapse", "COLLAPSE");
        }

        @Override
        public int fadeInTicks() {
            return 3;
        }
    }

    private BlackHoleCinematic() {}
}
