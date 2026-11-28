package com.craftostudio.skyforce.space.meteor.client;

import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.cannon.client.SceneKit;
import com.craftostudio.skyforce.space.meteor.MeteorEntity;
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
 * The shooter's planetary strike cinematic (client config cinematicSpace), timed on the meteor's own age:
 * <ol>
 * <li>age 0-40: by the blocky moon of the blue planet, a fragment breaks off in a flash and leaves its orbit;</li>
 * <li>40-74: alongside the fragment as it falls toward the planet, which grows ahead;</li>
 * <li>74-104: close behind it as it enters the atmosphere, glowing, fire trail, shaking (fade to orange);</li>
 * <li>then the world, from afar: the meteor crossing the sky slowly, the impact, the dust cloud rising.</li>
 * </ol>
 * Never started when the shooter is in the blast zone (server decision + client check in {@link MeteorVisuals}).
 */
public final class MeteorCinematic {
    private static final int ORBIT_END = MeteorEntity.PUSH_TICKS, DRIFT_END = 74;
    private static final int ENTRY_END = (int) MeteorScene.ENTRY_END;

    static void start(MeteorVisuals.Rock rock) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        MeteorScene scene = new MeteorScene(rock);
        CinematicDirector.play(Cinematic.of(
                new OrbitShot(rock, scene),
                new DriftShot(rock, scene),
                new EntryShot(rock, scene),
                new GroundShot(rock, player.position(), player.getYRot())));
    }

    private abstract static class SpaceShot implements Shot {
        final MeteorVisuals.Rock rock;
        final MeteorScene scene;
        private final int endAge;

        SpaceShot(MeteorVisuals.Rock rock, MeteorScene scene, int endAge) {
            this.rock = rock;
            this.scene = scene;
            this.endAge = endAge;
        }

        @Override
        public boolean tick(int t) {
            // an early impact (terrain in the way) jumps straight to the ground shot
            return !MeteorVisuals.alive(rock) || rock.impacted() || rock.clock.age() >= endAge;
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

    /** 1: beside the moon, the planet behind: the fragment breaks off. */
    private static final class OrbitShot extends SpaceShot {
        OrbitShot(MeteorVisuals.Rock rock, MeteorScene scene) {
            super(rock, scene, ORBIT_END);
        }

        @Override
        public int maxTicks() {
            return 60;
        }

        @Override
        public boolean tick(int t) {
            if (t == 3) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SkySounds.QUAKE_RUMBLE.get(), 0.7f, 0.9f));
            return super.tick(t);
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float k = smoothstep(0f, ORBIT_END + 4f, age);
            Vector3f p = new Vector3f(MeteorScene.F0)
                    .add(new Vector3f(MeteorScene.SIDE).mul(Mth.lerp(k, 300f, 200f)))
                    .add(new Vector3f(MeteorScene.LIFT).mul(Mth.lerp(k, 140f, 90f)))
                    .add(new Vector3f(MeteorScene.FD).mul(Mth.lerp(k, -180f, -110f)));
            at(out, p);
            Vector3f f = MeteorScene.fragmentAt(age);
            look(out, SceneKit.along(f, MeteorScene.FD, 260f));
            out.fov(Mth.lerp(k, 55f, 60f)).roll(-4f * (1f - k));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.meteor.orbit", "PLANETARY STRIKE - POWER %s/5", rock.power);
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

    /** 2: alongside the falling fragment, the planet growing ahead. */
    private static final class DriftShot extends SpaceShot {
        DriftShot(MeteorVisuals.Rock rock, MeteorScene scene) {
            super(rock, scene, DRIFT_END);
        }

        @Override
        public int maxTicks() {
            return 50;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            float k = Mth.clamp((age - ORBIT_END) / (DRIFT_END - ORBIT_END), 0f, 1f);
            Vector3f f = MeteorScene.fragmentAt(age);
            Vector3f p = new Vector3f(f).add(new Vector3f(MeteorScene.SIDE).mul(Mth.lerp(k, 230f, 150f)))
                    .add(new Vector3f(MeteorScene.LIFT).mul(50f)).add(new Vector3f(MeteorScene.FD).mul(-120f));
            at(out, p);
            look(out, SceneKit.along(f, MeteorScene.FD, 160f));
            out.fov(62f).roll(3f * Mth.sin(k * Mth.PI));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.meteor.drift", "OUT OF ORBIT");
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

    /** 3: close behind it through the atmosphere, burning, the camera shaking. */
    private static final class EntryShot extends SpaceShot {
        EntryShot(MeteorVisuals.Rock rock, MeteorScene scene) {
            super(rock, scene, ENTRY_END);
        }

        @Override
        public int maxTicks() {
            return 45;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = scene.time(partialTick);
            Vector3f f = MeteorScene.fragmentAt(age);
            float h = MeteorScene.heatAt(f);
            Vector3f p = new Vector3f(f).add(new Vector3f(MeteorScene.FD).mul(-95f)).add(new Vector3f(MeteorScene.LIFT).mul(32f))
                    .add(new Vector3f(MeteorScene.SIDE).mul(26f));
            at(out, p);
            look(out, SceneKit.along(f, MeteorScene.FD, 120f));
            out.yaw += h * 1.4f * Mth.sin(age * 6.7f);
            out.pitch += h * 1.1f * Mth.sin(age * 5.1f + 1f);
            out.fov(Mth.lerp(h, 66f, 76f)).roll(h * 3f * Mth.sin(age * 0.7f));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.meteor.entry", "ATMOSPHERIC ENTRY");
        }

        @Override
        public int fadeInTicks() {
            return 2;
        }

        @Override
        public int fadeOutColor() {
            return 0xFFB36B;
        }

        @Override
        public int fadeOutTicks() {
            return 5;
        }
    }

    /** 4: the world, from afar: the meteor crosses the sky slowly, hits, the dust rises. */
    private static final class GroundShot implements Shot {
        private final MeteorVisuals.Rock rock;
        private final Vec3 shooter;
        private final float shooterYaw;
        @Nullable private Vec3 base;
        private double lift;

        GroundShot(MeteorVisuals.Rock rock, Vec3 shooter, float shooterYaw) {
            this.rock = rock;
            this.shooter = shooter;
            this.shooterYaw = shooterYaw;
        }

        @Override
        public int maxTicks() {
            return 260;
        }

        @Override
        public boolean tick(int t) {
            return !MeteorVisuals.alive(rock) || rock.impacted() && rock.clock.ageF() > rock.impactAge + 80f;
        }

        private Vec3 base() {
            if (base == null) {
                Vec3 target = rock.target;
                Vec3 from = ShotMath.horizontalDir(target, rock.start, shooterYaw);   // where the meteor comes from
                Vec3 side = new Vec3(-from.z, 0.0, from.x);
                if (side.dot(shooter.subtract(target)) < 0.0) side = side.scale(-1.0); // the shooter's side
                double r = rock.radius;
                double dist = r * 3.2 + 70.0;
                base = target.add(side.scale(dist * 0.9)).subtract(from.scale(dist * 0.4)).add(0.0, r * 0.6 + 18.0, 0.0);
                lift = ShotMath.clearLift(base, 48);
            }
            return base;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = rock.renderAge(partialTick);
            Vec3 b = base();
            out.pos(b.add(0.0, lift, 0.0));
            Vec3 target = rock.impacted() ? rock.impactPos : rock.target;
            Vec3 look;
            if (rock.impacted() && age >= rock.impactAge) {
                // the dust column rising
                float since = age - rock.impactAge;
                look = target.add(0.0, rock.radius * (0.3 + 0.5 * smoothstep(0f, 80f, since)), 0.0);
            } else {
                float w = 0.2f + 0.6f * smoothstep(MeteorEntity.IMPACT_AGE - 40f, MeteorEntity.IMPACT_AGE - 2f, age);
                look = rock.position(age).scale(1.0 - w).add(target.scale(w));
            }
            out.lookAt(look.x, look.y, look.z).fov(70f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.meteor.impact", "IMPACT");
        }

        @Override
        public int fadeInColor() {
            return 0xFFB36B;
        }

        @Override
        public int fadeInTicks() {
            return 8;
        }
    }

    private MeteorCinematic() {}
}
