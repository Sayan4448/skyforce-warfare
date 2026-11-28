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
 * The shooter's orbital strike cinematic (client config "cinematicOrbital"), timed on the strike's own age (see
 * {@link SpaceScene} for the scene and its timeline):
 * <ol>
 *   <li>age 0-57, one camera move: close on Jupiter's ring where sparks gather into an energy core (0-11), a pull-back
 *   revealing Jupiter and its whole ring (5-20), then the wide view while the core races around Jupiter, 7 laps and a
 *   quarter, faster and faster (12-54); it leaves the ring at 54 and the shot holds 3 ticks on it flying off toward the
 *   small blue planet, the aim leaning after it;</li>
 *   <li>age 57-66: from beside the small blue Minecraft planet, Jupiter far behind: the core streaks in and hits it at
 *   {@link OrbitalTimeline#BEAM_LAND}, when the beam lands in the world (flash, shake, a shockwave over its surface),
 *   then a white fade;</li>
 *   <li>then the ground: the beam and the dome seen from a safe distance, until it fades.</li>
 * </ol>
 * {@code docs/orbital-v5-preview.py} ray-traces these cameras for framing checks: keep it in sync.
 */
public final class OrbitalCinematic {
    /**
     * End of the ring shot (3 ticks after the core leaves the ring, so its departure is seen) and of the impact shot
     * (3 ticks after the hit, so the flash and the shockwave play out before the white fade).
     */
    private static final int RING_SHOT_END = (int) SpaceScene.RELEASE + 3, IMPACT_SHOT_END = (int) SpaceScene.IMPACT + 3;

    public static void start(OrbitalVisual strike) {
        if (!enabled()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        // Defence in depth (the server already sends no cue then): never hold a shooter still inside his own blast zone.
        if (OrbitalRemoteItem.withinRadiusDanger(player.position(), strike.position(), strike.radius)) return;
        SpaceScene scene = new SpaceScene(strike);
        CinematicDirector.play(Cinematic.of(
                new RingShot(strike, scene),
                new ImpactShot(strike, scene),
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
        final Vector3f p = new Vector3f(), q = new Vector3f();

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
    }

    // ---- 1: the ring ----------------------------------------------------------------------------------

    /** Where the wide view aims: Jupiter's centre, a little up and back, so the whole ring is framed. */
    private static final Vector3f WIDE_LOOK = new Vector3f(0f, 120f, 250f);
    /** Close-up on the core's birth point: from the camera side of the ring, a little above it, Jupiter behind. */
    private static final Vector3f CLOSE_DIR = new Vector3f(0.15f, 0.30f, -0.94f).normalize();
    private static final float CLOSE_DIST = 380f;
    /** Once released, how far the aim leans from the ring's centre toward the departing core (the blue planet's way). */
    private static final float FOLLOW = 0.15f;

    /** Direction from the aim point to the wide camera: 22-27 degrees above the ring side, sweeping 28 degrees around. */
    static Vector3f wideDir(float age, Vector3f out) {
        float k = smoothstep(6f, RING_SHOT_END, age);
        float az = (-18f + 28f * k) * Mth.DEG_TO_RAD, el = (22f + 5f * k) * Mth.DEG_TO_RAD;
        float ce = (float) Math.cos(el);
        return out.set((float) -Math.sin(az) * ce, (float) Math.sin(el), (float) -Math.cos(az) * ce);
    }

    static float wideDist(float age) {
        return 5000f - 600f * smoothstep(6f, RING_SHOT_END, age);
    }

    /** Sparks and birth close up, pull back to the whole ring (constant-ratio zoom), then the laps in a slow arc. */
    private static final class RingShot extends SpaceShot {
        RingShot(OrbitalVisual strike, SpaceScene scene) {
            super(strike, scene, RING_SHOT_END);
        }

        @Override
        public int maxTicks() {
            return 150; // 57 ages: still whole on a server down to about 8 TPS
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float pull = smoothstep(5f, 20f, age), aim = smoothstep(8f, 22f, age);
            SpaceScene.corePos(age, p);
            // aim: from the core (still at its birth point until 12) to the ring's centre
            p.lerp(WIDE_LOOK, aim);
            wideDir(age, q).mul(pull).add(CLOSE_DIR.x * (1f - pull), CLOSE_DIR.y * (1f - pull), CLOSE_DIR.z * (1f - pull)).normalize();
            float dist = CLOSE_DIST * (float) Math.pow(wideDist(age) / CLOSE_DIST, pull);
            out.pos(p.x + q.x * dist, p.y + q.y * dist, p.z + q.z * dist);
            // once released, the aim leans after the core flying off toward the small blue planet (camera stays on its arc)
            float follow = FOLLOW * smoothstep(SpaceScene.RELEASE, RING_SHOT_END, age);
            if (follow > 0f) p.lerp(SpaceScene.corePos(age, q), follow);
            out.lookAt(p.x, p.y, p.z).fov(56f + 6f * (1f - pull)).roll(0f);
        }

        @Override
        public Component caption() {
            int age = strike.age();
            if (age < SpaceScene.RACE_START) {
                return Component.translatableWithFallback("hud.skyforce.cinema.orbital.form", "JUPITER'S RING - CORE FORMING");
            }
            int lap = Math.min((int) SpaceScene.lapsDone(age) + 1, Mth.ceil(SpaceScene.LAPS));
            return Component.translatableWithFallback("hud.skyforce.cinema.orbital.laps", "CHARGING - POWER %s/5 - LAP %s",
                    strike.timeline.level, lap);
        }

        @Override
        public int fadeInTicks() {
            return 3; // short: the sparks start gathering at age 0.5
        }

        @Override
        public int fadeOutTicks() {
            return 0; // hard cut once the core is on its way
        }
    }

    // ---- 2: the impact on the blue planet --------------------------------------------------------------

    /** Camera offsets from the blue planet's centre: past it along the flight, to its side, above the ring plane. */
    private static final float IMPACT_BEYOND = 620f, IMPACT_SIDE = 700f, IMPACT_UP = 120f;

    /**
     * Beside and a little past the blue planet, looking back between it and Jupiter: the core streaks in from Jupiter
     * and hits the planet's face seen by the camera.
     */
    private static final class ImpactShot extends SpaceShot {
        ImpactShot(OrbitalVisual strike, SpaceScene scene) {
            super(strike, scene, IMPACT_SHOT_END);
        }

        @Override
        public int maxTicks() {
            return 40;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float k = smoothstep(RING_SHOT_END, SpaceScene.IMPACT + 1f, age);
            Vector3f blue = SpaceScene.BLUE;
            float beyond = IMPACT_BEYOND - 250f * k;
            float cx = blue.x + SpaceScene.U2.x * beyond + SpaceScene.U1.x * IMPACT_SIDE + SpaceScene.N.x * IMPACT_UP;
            float cy = blue.y + SpaceScene.U2.y * beyond + SpaceScene.U1.y * IMPACT_SIDE + SpaceScene.N.y * IMPACT_UP;
            float cz = blue.z + SpaceScene.U2.z * beyond + SpaceScene.U1.z * IMPACT_SIDE + SpaceScene.N.z * IMPACT_UP;
            out.pos(cx, cy, cz);
            // aim between the blue planet and Jupiter (origin), drifting toward the planet
            p.set(SpaceScene.BLUE).sub(cx, cy, cz).normalize().mul(0.5f + 0.1f * k);
            q.set(-cx, -cy, -cz).normalize().mul(0.5f - 0.1f * k);
            p.add(q).normalize().mul(1000f);
            out.lookAt(cx + p.x, cy + p.y, cz + p.z).fov(64f).roll(0f);
            // the hit shakes the camera
            float since = age - SpaceScene.IMPACT;
            if (since > 0f) {
                float kick = (float) Math.exp(-since / 3f);
                out.yaw += kick * 1.6f * Mth.sin(age * 7.1f);
                out.pitch += kick * 1.2f * Mth.sin(age * 5.3f + 1f);
                out.fov(64f + 6f * (1f - kick));
            }
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.orbital.fire", "FIRE");
        }

        @Override
        public int fadeInTicks() {
            return 0;
        }

        @Override
        public int fadeOutColor() {
            return 0xFFFFFF;
        }

        @Override
        public int fadeOutTicks() {
            return 3;
        }
    }

    // ---- 3: the ground ----------------------------------------------------------------------------------

    /** The impact from the ground, at a safe distance, until the dome fades. */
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
