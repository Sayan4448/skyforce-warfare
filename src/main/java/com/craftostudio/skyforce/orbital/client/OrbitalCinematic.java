package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.orbital.OrbitalRemoteItem;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import static com.craftostudio.skyforce.orbital.OrbitalTimeline.smoothstep;

/**
 * The shooter's orbital strike cinematic (client config "cinematicOrbital"), timed on the strike's own age:
 * <ol>
 *   <li>age 0-22: zoom through space on the giant planet, the satellite above it;</li>
 *   <li>age 22-54: a ring forms around the satellite, then more, spinning faster and faster;</li>
 *   <li>age 54-64: it fires, the beam goes down into the planet (white flash);</li>
 *   <li>then the ground: the beam hitting and the dome explosion seen from a safe distance, until it fades.</li>
 * </ol>
 */
public final class OrbitalCinematic {
    private static final int SPACE_END = 22, CHARGE_SHOT_END = 54, FIRE_END = 64;

    public static void start(OrbitalVisual strike) {
        if (!enabled()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        // Defence in depth (the server already sends no cue then): never hold a shooter still inside his own blast zone.
        if (OrbitalRemoteItem.withinRadiusDanger(player.position(), strike.position(), strike.radius)) return;
        SpaceScene scene = new SpaceScene(strike);
        CinematicDirector.play(Cinematic.of(
                new ApproachShot(strike, scene),
                new ChargeShot(strike, scene),
                new FireShot(strike, scene),
                new GroundShot(strike, player.position(), player.getYRot())));
    }

    private static boolean enabled() {
        try {
            return SkyClientConfig.CINEMATIC_ORBITAL.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    private static boolean alive(OrbitalVisual strike) {
        return OrbitalVisuals.all().contains(strike);
    }

    /** Space shots share the scene and end on the strike's age. */
    private abstract static class SpaceShot implements Shot {
        final OrbitalVisual strike;
        final SpaceScene scene;
        private final int endAge;

        SpaceShot(OrbitalVisual strike, SpaceScene scene, int endAge) {
            this.strike = strike;
            this.scene = scene;
            this.endAge = endAge;
        }

        @Override
        public boolean tick(int t) {
            return !alive(strike) || strike.age() >= endAge;
        }

        @Nullable
        @Override
        public SceneRenderer scene() {
            return scene;
        }

        static void at(CameraState out, Vector3f p) {
            out.pos(p.x, p.y, p.z);
        }
    }

    /** 1: from far away to the satellite, the planet's limb filling the bottom of the frame. */
    private static final class ApproachShot extends SpaceShot {
        ApproachShot(OrbitalVisual strike, SpaceScene scene) {
            super(strike, scene, SPACE_END);
        }

        @Override
        public int maxTicks() {
            return 50;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float u = Mth.clamp(age / (SPACE_END + 2f), 0f, 1f);
            float e = smoothstep(0f, 1f, u);
            float dist = 700f * (float) Math.pow(18f / 700f, e);       // constant-ratio zoom
            Vector3f w = new Vector3f(Mth.lerp(e, -0.45f, -0.25f), Mth.lerp(e, 0.30f, 0.12f), -1f).normalize().mul(dist);
            at(out, w);
            out.lookAt(0, dist * 0.03f, 0).fov(Mth.lerp(e, 45f, 60f)).roll(6f * (1f - e));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.orbital.link", "SATELLITE UPLINK");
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

    /** 2: slow orbit around the satellite while the rings form and spin up. */
    private static final class ChargeShot extends SpaceShot {
        ChargeShot(OrbitalVisual strike, SpaceScene scene) {
            super(strike, scene, CHARGE_SHOT_END);
        }

        @Override
        public int maxTicks() {
            return 60;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float k = Mth.clamp((age - SPACE_END) / (CHARGE_SHOT_END - SPACE_END), 0f, 1f);
            float theta = Mth.lerp(k, -40f, 22f) * Mth.DEG_TO_RAD;
            float r = Mth.lerp(k, 16f, 11.5f);
            out.pos(Mth.sin(theta) * r, 2.6f + 1.2f * k, -Mth.cos(theta) * r);
            Vector3f c = SpaceScene.EMITTER;
            out.lookAt(c.x, c.y + 0.6f, c.z).fov(58f).roll(-4f * Mth.sin(k * Mth.PI));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.orbital.charge", "CHARGING - POWER %s/5",
                    strike.timeline.level);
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

    /** 3: behind the satellite, looking down the beam into the planet. */
    private static final class FireShot extends SpaceShot {
        FireShot(OrbitalVisual strike, SpaceScene scene) {
            super(strike, scene, FIRE_END);
        }

        @Override
        public int maxTicks() {
            return 30;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            Vector3f d = SpaceScene.D, up = SpaceScene.E2, side = SpaceScene.E1;
            float punch = smoothstep(OrbitalTimeline.CHARGE_END - 1f, OrbitalTimeline.CHARGE_END + 2f, age);
            float back = 9f + 2f * punch;
            out.pos(-d.x * back + up.x * 3.2f + side.x * 1.8f, -d.y * back + up.y * 3.2f + side.y * 1.8f,
                    -d.z * back + up.z * 3.2f + side.z * 1.8f);
            out.lookAt(d.x * 80f, d.y * 80f, d.z * 80f);
            // recoil shake when it fires
            float kick = punch * (float) Math.exp(-Math.max(0f, age - OrbitalTimeline.CHARGE_END) / 4f);
            out.yaw += kick * 1.5f * Mth.sin(age * 7.1f);
            out.pitch += kick * 1.2f * Mth.sin(age * 5.3f + 1f);
            out.fov(Mth.lerp(punch, 60f, 78f)).roll(-3f * punch);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.orbital.fire", "FIRE");
        }

        @Override
        public int fadeInTicks() {
            return 2;
        }

        @Override
        public int fadeOutColor() {
            return 0xFFFFFF;
        }

        @Override
        public int fadeOutTicks() {
            return 4;
        }
    }

    /** 4: the impact from the ground, at a safe distance, until the dome fades. */
    private static final class GroundShot implements Shot {
        private final OrbitalVisual strike;
        private final Vec3 dir, side;
        private double lift = Double.NaN;

        GroundShot(OrbitalVisual strike, Vec3 shooter, float shooterYaw) {
            this.strike = strike;
            this.dir = ShotMath.horizontalDir(shooter, strike.position(), shooterYaw);
            this.side = new Vec3(-dir.z, 0, dir.x);
        }

        @Override
        public int maxTicks() {
            return 260;
        }

        @Override
        public boolean tick(int t) {
            return !alive(strike) || strike.age() >= strike.timeline.fadeEnd - 6;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            OrbitalTimeline tl = strike.timeline;
            float age = strike.renderAge(partialTick);
            float r = strike.radius;
            float k = Mth.clamp(t / 110f, 0f, 1f);
            double dist = (r * 2.3 + 26) * (1 + 0.12 * k);
            double height = r * 0.75 + 16 + 4 * k;
            Vec3 target = strike.position();
            Vec3 base = target.subtract(dir.scale(dist)).add(side.scale(dist * (0.35 - 0.15 * k))).add(0, height, 0);
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(base, 40);
            out.pos(base.add(0, lift, 0));
            // look up the beam while it burns, then down onto the dome as it bursts
            float burst = smoothstep(tl.beamEnd - 4f, tl.beamEnd + 10f, age);
            float lookY = Mth.lerp(burst, 24f, r * 0.35f);
            out.lookAt(target.x, target.y + lookY, target.z).fov(72f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.orbital.impact", "IMPACT");
        }

        @Override
        public int fadeInColor() {
            return 0xFFFFFF;
        }

        @Override
        public int fadeInTicks() {
            return 8;
        }
    }

    private OrbitalCinematic() {}
}
