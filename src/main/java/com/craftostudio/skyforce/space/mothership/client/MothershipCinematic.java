package com.craftostudio.skyforce.space.mothership.client;

import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.mothership.MothershipTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * The user's mothership cinematic (client config {@code cinematicSpace}), timed on the ship's own clock
 * ({@link MothershipTimeline}):
 * <ol>
 * <li>space: a vortex tears open near the small blue planet and the gigantic ship rushes out of it, past the camera;</li>
 * <li>the sky above the user: the ship comes out of the portal and glides over the target;</li>
 * <li>under the ship: its core opens, light rings spin up;</li>
 * <li>from a safe distance: the green beam and the giant explosion;</li>
 * <li>the ship rises back into the portal, which closes.</li>
 * </ol>
 * Never started inside the blast zone (server decision, checked again here); the director holds the player still, gives
 * the view back if he is hurt, Shift skips.
 */
public final class MothershipCinematic {
    private static final int SPACE_END = MothershipTimeline.EMERGE_END - 10;

    public static void start(MothershipVisuals.Ship ship) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (SpaceRemoteItem.withinDanger(player.position(), ship.target, ship.radius)) return; // defence in depth
        Vec3 user = player.position();
        Vec3 dir = ShotMath.horizontalDir(user, ship.target, player.getYRot());
        MothershipSpaceScene scene = new MothershipSpaceScene(ship);
        CinematicDirector.play(Cinematic.of(
                new SpaceShot(ship, scene),
                new ArrivalShot(ship, dir, user),
                new ChargeShot(ship, dir),
                new FireShot(ship, dir),
                new DepartureShot(ship, dir)));
    }

    /** Ends when the ship is gone or its clock reaches {@link #until()}. */
    private abstract static class ShipShot implements Shot {
        final MothershipVisuals.Ship ship;
        final Vec3 dir, side;
        double lift = Double.NaN;

        ShipShot(MothershipVisuals.Ship ship, Vec3 dir) {
            this.ship = ship;
            this.dir = dir;
            this.side = new Vec3(-dir.z, 0.0, dir.x);
        }

        float time(float partialTick) {
            return ship.clock.render(partialTick);
        }

        abstract float until();

        @Override
        public boolean tick(int t) {
            return !ship.alive() || ship.clock.age() >= until();
        }

        Vec3 clear(Vec3 p) {
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(p, 40);
            return p.add(0.0, lift, 0.0);
        }
    }

    /** 1: space, the ship coming out of the vortex. */
    private static final class SpaceShot extends ShipShot {
        private final MothershipSpaceScene scene;

        SpaceShot(MothershipVisuals.Ship ship, MothershipSpaceScene scene) {
            super(ship, Vec3.ZERO);
            this.scene = scene;
        }

        @Override
        float until() {
            return SPACE_END;
        }

        @Override
        public int maxTicks() {
            return 100;
        }

        @Nullable
        @Override
        public SceneRenderer scene() {
            return scene;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            float w = ship.width();
            float drift = Mth.clamp(age / SPACE_END, 0.0f, 1.0f);
            out.pos(70.0 + 20.0 * drift, 22.0 + 6.0 * drift, -130.0 - 25.0 * drift);
            // the portal, then the ship once it is out (a whip pan as it rushes past), the planet behind it
            Vector3f s = MothershipSpaceScene.shipAt(age, w);
            float follow = MothershipTimeline.smooth((age - MothershipSpaceScene.EMERGE_START - 6.0f) / 14.0f);
            Vector3f p = MothershipSpaceScene.PORTAL;
            out.lookAt(Mth.lerp(follow, p.x, s.x), Mth.lerp(follow, p.y, s.y), Mth.lerp(follow, p.z, s.z - 40.0f));
            out.fov(Mth.lerp(follow, 58.0f, 74.0f)).roll(-5.0f * follow);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mothership.arrive", "UNKNOWN SIGNAL - ALIEN MOTHERSHIP");
        }

        @Override
        public int fadeInTicks() {
            return 8;
        }

        @Override
        public int fadeOutTicks() {
            return 4;
        }
    }

    /** 2: from beside the user, the ship leaving the portal and gliding over the target. */
    private static final class ArrivalShot extends ShipShot {
        private final Vec3 user;

        ArrivalShot(MothershipVisuals.Ship ship, Vec3 dir, Vec3 user) {
            super(ship, dir);
            this.user = user;
        }

        @Override
        float until() {
            return MothershipTimeline.GLIDE_END;
        }

        @Override
        public int maxTicks() {
            return 120;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            Vec3 base = user.subtract(dir.scale(8.0)).add(side.scale(5.0)).add(0.0, 3.0, 0.0);
            out.pos(clear(base));
            Vec3 ship = this.ship.position(age);
            out.lookAt(ship.x, ship.y - this.ship.width() * 0.1, ship.z);
            float k = Mth.clamp((age - SPACE_END) / (MothershipTimeline.GLIDE_END - SPACE_END), 0.0f, 1.0f);
            out.fov(Mth.lerp(ShotMath.smooth(k), 80.0f, 62.0f));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mothership.portal", "PORTAL OPEN");
        }

        @Override
        public int fadeInTicks() {
            return 4;
        }

        @Override
        public int fadeOutTicks() {
            return 3;
        }
    }

    /** 3: under the ship, looking up at the core while it charges. */
    private static final class ChargeShot extends ShipShot {
        ChargeShot(MothershipVisuals.Ship ship, Vec3 dir) {
            super(ship, dir);
        }

        @Override
        float until() {
            return MothershipTimeline.CHARGE_END - 2;
        }

        @Override
        public int maxTicks() {
            return 110;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            float w = ship.width();
            float k = Mth.clamp((age - MothershipTimeline.GLIDE_END) / (MothershipTimeline.CHARGE_END - MothershipTimeline.GLIDE_END), 0.0f, 1.0f);
            double ang = Math.toRadians(-30.0 + 60.0 * k);
            Vec3 around = dir.scale(-Math.cos(ang)).add(side.scale(Math.sin(ang)));
            Vec3 hover = ship.hoverPos();
            Vec3 base = hover.add(around.scale(w * 0.75)).add(0.0, -ship.hover * 0.45, 0.0);
            out.pos(clear(base));
            Vec3 core = ship.core(age);
            out.lookAt(core.x, core.y - 4.0, core.z);
            float shake = 0.4f * k * k;
            out.yaw += shake * Mth.sin(age * 5.1f);
            out.pitch += shake * Mth.sin(age * 4.3f + 1.0f);
            out.fov(Mth.lerp(k, 70.0f, 58.0f)).roll(3.0f * Mth.sin(k * Mth.PI));
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mothership.charge", "CHARGING - POWER %s/5", ship.power);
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

    /** 4: the beam and the explosion, from a safe distance. */
    private static final class FireShot extends ShipShot {
        FireShot(MothershipVisuals.Ship ship, Vec3 dir) {
            super(ship, dir);
        }

        @Override
        float until() {
            return MothershipTimeline.COOL_END;
        }

        @Override
        public int maxTicks() {
            return 90;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            float r = ship.radius;
            double dist = r * 2.4 + 40.0;
            Vec3 base = ship.target.subtract(dir.scale(dist)).add(side.scale(dist * 0.35)).add(0.0, r * 0.6 + 14.0, 0.0);
            out.pos(clear(base));
            float since = age - MothershipTimeline.BLAST_AT;
            Vec3 look = ship.target.add(0.0, ship.hover * 0.45, 0.0);
            out.lookAt(look);
            float punch = since > 0.0f ? (float) Math.exp(-since / 7.0) : 0.0f;
            out.yaw += punch * 1.6f * Mth.sin(age * 6.7f);
            out.pitch += punch * 1.2f * Mth.sin(age * 5.2f + 1.0f);
            out.fov(76.0f + 8.0f * punch);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mothership.fire", "FIRE");
        }

        @Override
        public int fadeInColor() {
            return 0xCCFFDD;
        }

        @Override
        public int fadeInTicks() {
            return 3;
        }

        @Override
        public int fadeOutTicks() {
            return 3;
        }
    }

    /** 5: the ship rising back into the portal, which closes. */
    private static final class DepartureShot extends ShipShot {
        DepartureShot(MothershipVisuals.Ship ship, Vec3 dir) {
            super(ship, dir);
        }

        @Override
        float until() {
            return MothershipTimeline.CLOSE_END + 6;
        }

        @Override
        public int maxTicks() {
            return 130;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            float age = time(partialTick);
            double dist = ship.radius * 2.0 + 36.0;
            Vec3 base = ship.target.subtract(dir.scale(dist)).subtract(side.scale(dist * 0.3)).add(0.0, 10.0, 0.0);
            out.pos(clear(base));
            Vec3 ship = this.ship.position(age);
            Vec3 look = ship.lerp(this.ship.portal, MothershipTimeline.smooth((age - MothershipTimeline.RETURN_END) / 30.0f));
            out.lookAt(look);
            out.fov(64.0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mothership.leave", "DEPARTURE");
        }

        @Override
        public int fadeInTicks() {
            return 4;
        }
    }

    private MothershipCinematic() {}
}
