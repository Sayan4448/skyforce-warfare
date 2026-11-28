package com.craftostudio.skyforce.space.cannon.client;

import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.cannon.PlasmaBallEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import static com.craftostudio.skyforce.space.cannon.client.SceneKit.smoothstep;

/**
 * The shooter's Jupiter cannon cinematic (client config cinematicSpace), timed on the plasma ball's own age:
 * <ol>
 * <li>age 0-60: from deep space onto the station on Jupiter's ring, energy running along the ring into it, the charge
 * building at the muzzle;</li>
 * <li>60-76: behind the station as it fires (flash, recoil), the ball shooting away toward the small blue planet;</li>
 * <li>76-100: chasing the ball across space, the blue planet growing until it hits its sky (white fade);</li>
 * <li>then the world: the plasma ball coming down across the sky and the impact, from a safe distance.</li>
 * </ol>
 * Never started when the shooter is in the blast zone (server decision + client check in {@link PlasmaVisuals}).
 */
public final class CannonCinematic {
    private static final int CHARGE_END = PlasmaBallEntity.CHARGE_TICKS, FIRE_END = 76;
    private static final int FLIGHT_END = (int) CannonScene.FLIGHT_END;

    static void start(PlasmaVisuals.Ball ball) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        CannonScene scene = new CannonScene(ball);
        CinematicDirector.play(Cinematic.of(
                new ChargeShot(ball, scene),
                new FireShot(ball, scene),
                new CrossShot(ball, scene),
                new GroundShot(ball, player.position(), player.getYRot())));
    }

    private abstract static class SpaceShot implements Shot {
        final PlasmaVisuals.Ball ball;
        final CannonScene scene;
        private final int endAge;

        SpaceShot(PlasmaVisuals.Ball ball, CannonScene scene, int endAge) {
            this.ball = ball;
            this.scene = scene;
            this.endAge = endAge;
        }

        @Override
        public boolean tick(int t) {
            // an early impact (terrain in the way) jumps straight to the ground shot
            return !PlasmaVisuals.alive(ball) || ball.impacted() || ball.clock.age() >= endAge;
        }

        @Nullable
        @Override
        public SceneRenderer scene() {
            return scene;
        }

        static void at(CameraState out, Vector3f p) {
            out.pos(p.x, p.y, p.z);
        }

        static void look(CameraState out, Vector3f p) {
            out.lookAt(p.x, p.y, p.z);
        }
    }

    /** 1: a long constant-ratio zoom from deep space onto the station, Jupiter and its ring behind it. */
    private static final class ChargeShot extends SpaceShot {
        ChargeShot(PlasmaVisuals.Ball ball, CannonScene scene) {
            super(ball, scene, CHARGE_END);
        }

        @Override
        public int maxTicks() {
            return 90;
        }

        @Override
        public boolean tick(int t) {
            if (t == 1) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SkySounds.ORBITAL_CHARGE.get(), 0.75f, 0.8f));
            return super.tick(t);
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float u = Mth.clamp(age / (CHARGE_END + 2f), 0f, 1f);
            float e = smoothstep(0f, 1f, u);
            float dist = 1500f * (float) Math.pow(150f / 1500f, e);
            float phi = Mth.lerp(e, 38f, 18f) * Mth.DEG_TO_RAD;
            float h = Mth.lerp(e, 0.55f, 0.22f);
            Vector3f w = new Vector3f(CannonScene.OUT).mul(Mth.cos(phi)).add(new Vector3f(CannonScene.A).mul(Mth.sin(phi)))
                    .add(new Vector3f(CannonScene.N).mul(h)).normalize();
            at(out, SceneKit.along(CannonScene.S, w, dist));
            // first the whole system (station, ring and Jupiter), then onto the muzzle
            Vector3f wide = new Vector3f(CannonScene.S).mul(0.45f);
            Vector3f close = CannonScene.muzzle();
            float k = smoothstep(0.15f, 0.75f, u);
            look(out, new Vector3f(wide).lerp(close, k));
            out.fov(Mth.lerp(e, 58f, 50f)).roll(5f * (1f - e));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.cannon.charge", "JUPITER CANNON - CHARGING - POWER %s/5", ball.power);
        }

        @Override
        public int fadeInTicks() {
            return 8;
        }

        @Override
        public int fadeOutTicks() {
            return 2;
        }
    }

    /** 2: behind the station, down the barrel, as it fires. */
    private static final class FireShot extends SpaceShot {
        FireShot(PlasmaVisuals.Ball ball, CannonScene scene) {
            super(ball, scene, FIRE_END);
        }

        @Override
        public int maxTicks() {
            return 40;
        }

        @Override
        public boolean tick(int t) {
            if (t == 1) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SkySounds.JUPITER_CANNON_FIRE.get(), 0.85f, 1.0f));
            return super.tick(t);
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float punch = smoothstep(CHARGE_END - 1f, CHARGE_END + 2f, age);
            float back = CannonScene.STATION_SIZE * 1.6f + 25f * punch;
            Vector3f p = SceneKit.along(CannonScene.S, CannonScene.AIM, -back)
                    .add(new Vector3f(CannonScene.UP).mul(CannonScene.STATION_SIZE * 0.55f))
                    .add(new Vector3f(CannonScene.RIGHT).mul(CannonScene.STATION_SIZE * 0.35f));
            at(out, p);
            look(out, SceneKit.along(CannonScene.muzzle(), CannonScene.AIM, 600f));
            float kick = punch * (float) Math.exp(-Math.max(0f, age - CHARGE_END) / 4f);
            out.yaw += kick * 2f * Mth.sin(age * 7.1f);
            out.pitch += kick * 1.6f * Mth.sin(age * 5.3f + 1f);
            out.fov(Mth.lerp(punch, 60f, 74f)).roll(-3f * punch);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.cannon.fire", "FIRE");
        }

        @Override
        public int fadeInTicks() {
            return 2;
        }

        @Override
        public int fadeOutTicks() {
            return 2;
        }
    }

    /** 3: chasing the ball across space to the blue planet. */
    private static final class CrossShot extends SpaceShot {
        CrossShot(PlasmaVisuals.Ball ball, CannonScene scene) {
            super(ball, scene, FLIGHT_END);
        }

        @Override
        public int maxTicks() {
            return 40;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            Vector3f b = CannonScene.ballAt(age);
            Vector3f p = SceneKit.along(b, CannonScene.AIM, -60f).add(new Vector3f(CannonScene.UP).mul(14f))
                    .add(new Vector3f(CannonScene.RIGHT).mul(10f));
            at(out, p);
            look(out, SceneKit.along(b, CannonScene.AIM, 400f));
            float k = Mth.clamp((age - FIRE_END) / (FLIGHT_END - FIRE_END), 0f, 1f);
            out.fov(Mth.lerp(k, 68f, 82f)).roll(4f * Mth.sin(k * Mth.PI));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.cannon.cross", "PLASMA INBOUND");
        }

        @Override
        public int fadeInTicks() {
            return 2;
        }

        @Override
        public int fadeOutColor() {
            return 0xCFE6FF;
        }

        @Override
        public int fadeOutTicks() {
            return 4;
        }
    }

    /** 4: the world: the ball comes down across the sky onto the target, seen from the side at a safe distance. */
    private static final class GroundShot implements Shot {
        private final PlasmaVisuals.Ball ball;
        private final Vec3 shooter;
        private final float shooterYaw;
        @Nullable private Vec3 base;
        private double lift;

        GroundShot(PlasmaVisuals.Ball ball, Vec3 shooter, float shooterYaw) {
            this.ball = ball;
            this.shooter = shooter;
            this.shooterYaw = shooterYaw;
        }

        @Override
        public int maxTicks() {
            return 170;
        }

        @Override
        public boolean tick(int t) {
            return !PlasmaVisuals.alive(ball) || ball.impacted() && ball.clock.ageF() > ball.impactAge + 40f;
        }

        private Vec3 base() {
            if (base == null) {
                Vec3 target = ball.target;
                Vec3 from = ShotMath.horizontalDir(target, ball.start, shooterYaw);   // where the ball comes from
                Vec3 side = new Vec3(-from.z, 0.0, from.x);
                if (side.dot(shooter.subtract(target)) < 0.0) side = side.scale(-1.0); // the shooter's side
                double r = ball.radius;
                double dist = r * 2.4 + 34.0;
                base = target.add(side.scale(dist * 0.85)).subtract(from.scale(dist * 0.45)).add(0.0, r * 0.5 + 12.0, 0.0);
                lift = ShotMath.clearLift(base, 40);
            }
            return base;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = ball.renderAge(partialTick);
            Vec3 b = base();
            out.pos(b.add(0.0, lift, 0.0));
            Vec3 target = ball.impacted() ? ball.impactPos : ball.target;
            Vec3 look;
            if (ball.impacted() && age >= ball.impactAge) {
                look = target.add(0.0, ball.radius * 0.35, 0.0);
            } else {
                // follow the ball down, easing toward the target as it closes in
                float w = 0.25f + 0.55f * smoothstep(PlasmaBallEntity.IMPACT_AGE - 30f, PlasmaBallEntity.IMPACT_AGE - 2f, age);
                look = ball.position(age).scale(1.0 - w).add(target.scale(w));
            }
            out.lookAt(look.x, look.y, look.z).fov(72f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.cannon.impact", "IMPACT");
        }

        @Override
        public int fadeInColor() {
            return 0xCFE6FF;
        }

        @Override
        public int fadeInTicks() {
            return 6;
        }
    }

    private CannonCinematic() {}
}
