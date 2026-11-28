package com.craftostudio.skyforce.strike.client;

import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkyItems;
import com.craftostudio.skyforce.strike.AirstrikeRemoteItem;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The caller's airstrike cinematic (client config "cinematicAirstrike"):
 * <ol>
 *   <li>the bomber arriving, seen from beside its path (it overtakes the camera);</li>
 *   <li>the release in close-up, following the bomb down;</li>
 *   <li>the impact seen from afar (farther and longer for the nuke).</li>
 * </ol>
 * Driven by the server's START / RELEASE messages and by the bomb entity disappearing (impact).
 */
public final class AirstrikeCinematic {
    @Nullable private static Session session;

    /** What one airstrike cinematic knows about its strike. */
    private static final class Session {
        final int planeId;
        final Vec3 target, dir, side;
        final BombType type;
        int bombId = -1;
        boolean released;
        @Nullable Vec3 impact;

        Session(int planeId, Vec3 target, Vec3 dir, BombType type) {
            this.planeId = planeId;
            this.target = target;
            this.dir = dir;
            this.side = new Vec3(-dir.z, 0, dir.x);
            this.type = type;
        }

        @Nullable
        Entity entity(int id) {
            var level = Minecraft.getInstance().level;
            if (level == null || id < 0) return null;
            Entity e = level.getEntity(id);
            return e == null || e.isRemoved() ? null : e;
        }

        Component bombName() {
            return Component.translatable(SkyItems.BOMBS.get(type).get().getDescriptionId());
        }
    }

    public static void start(int planeId, Vec3 target, int bombType, float dirX, float dirZ) {
        if (!enabled()) return;
        BombType[] types = BombType.values();
        BombType type = bombType >= 0 && bombType < types.length ? types[bombType] : BombType.NUKE;
        // Defence in depth (the server already sends no START then): never hold the caller still in the blast zone.
        var player = Minecraft.getInstance().player;
        if (player == null || AirstrikeRemoteItem.inDangerZone(player.position(), target, type)) return;
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        Vec3 dir = len < 1e-3 ? new Vec3(0, 0, 1) : new Vec3(dirX / len, 0, dirZ / len);
        Session s = new Session(planeId, target, dir, type);
        if (CinematicDirector.play(Cinematic.of(new ApproachShot(s), new ReleaseShot(s), new ImpactShot(s)))) session = s;
    }

    public static void released(int planeId, int bombId) {
        Session s = session;
        if (s != null && s.planeId == planeId) {
            s.bombId = bombId;
            s.released = true;
        }
    }

    private static boolean enabled() {
        try {
            return SkyClientConfig.CINEMATIC_AIRSTRIKE.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    /** 1: beside the flight path, the bomber coming in and slowly overtaking the camera. */
    private static final class ApproachShot implements Shot {
        private final Session s;
        @Nullable private Vec3 anchor;
        private double speed = 2.4;
        private int missing;

        ApproachShot(Session s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 220;
        }

        @Override
        public boolean tick(int t) {
            missing = s.entity(s.planeId) == null ? missing + 1 : 0;
            return (s.released && t >= 4) || missing > 30;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            Entity plane = s.entity(s.planeId);
            if (plane == null && anchor == null) {
                // not tracked (yet): look along the approach toward the target from above
                Vec3 p = s.target.subtract(s.dir.scale(70)).add(0, 35, 0);
                out.pos(p).lookAt(s.target.add(0, 10, 0)).fov(60f).roll(0f);
                return;
            }
            if (anchor == null && plane != null) {
                anchor = plane.position();
                speed = Math.max(0.8, plane.getDeltaMovement().length());
            }
            // the camera glides along the path at 82 % of the plane's speed: the plane comes from behind and passes it
            Vec3 cam = anchor.add(s.dir.scale(30 + 0.82 * speed * t)).add(s.side.scale(15)).add(0, -3 + 0.03 * t, 0);
            out.pos(cam);
            Vec3 look = plane != null ? plane.getPosition(partialTick).add(s.dir.scale(3)) : cam.add(s.dir.scale(-10));
            out.lookAt(look).fov(55f).roll(0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.inbound", "AIR SUPPORT INBOUND - %s", s.bombName());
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

    /** 2: close-up on the bomb, following it down; ends at the impact (the bomb entity is gone). */
    private static final class ReleaseShot implements Shot {
        private final Session s;
        private boolean seen;
        @Nullable private Vec3 last;

        ReleaseShot(Session s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 200;
        }

        @Override
        public boolean tick(int t) {
            Entity bomb = s.entity(s.bombId);
            if (bomb != null) {
                seen = true;
                last = bomb.position();
                return false;
            }
            if (seen) {
                s.impact = last;
                return true;
            }
            return t > 25; // never got the bomb (not tracked): go to the impact view
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            Entity bomb = s.entity(s.bombId);
            Vec3 b = bomb != null ? bomb.getPosition(partialTick) : last != null ? last : s.target.add(0, 30, 0);
            Vec3 cam = b.subtract(s.dir.scale(5.5)).add(s.side.scale(2.2)).add(0, 2.4, 0);
            // stop above the ground so the impact is seen below, not from inside it
            double floor = s.target.y + 7.0;
            if (cam.y < floor) cam = new Vec3(cam.x, floor, cam.z);
            out.pos(cam).lookAt(b.add(0, -0.5, 0)).fov(65f).roll(-4f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.release", "BOMB AWAY");
        }

        @Override
        public int fadeInTicks() {
            return 3;
        }

        @Override
        public int fadeOutTicks() {
            return 0; // hard cut on the impact
        }
    }

    /** 3: the impact from a safe distance (farther and longer for big bombs). */
    private static final class ImpactShot implements Shot {
        private final Session s;
        private double lift = Double.NaN;

        ImpactShot(Session s) {
            this.s = s;
        }

        private double distance() {
            return switch (s.type) {
                case NUKE -> Math.max(110.0, nukeRadius() * 2.6);
                case TITAN -> 70.0;
                case THERMOBARIC, SINGULARITY, SHRAPNEL -> 58.0;
                default -> 50.0;
            };
        }

        @Override
        public int maxTicks() {
            return switch (s.type) {
                case NUKE -> 160;
                case TITAN, SINGULARITY, SMOKE -> 110;
                default -> 90;
            };
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            Vec3 at = s.impact != null ? s.impact : s.target;
            double dist = distance() * (1.0 - 0.08 * Mth.clamp(t / maxTicks(), 0f, 1f));
            Vec3 base = at.subtract(s.dir.scale(dist * 0.75)).add(s.side.scale(dist * 0.66)).add(0, dist * 0.42, 0);
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(base, 40);
            out.pos(base.add(0, lift, 0));
            // the nuke's cloud climbs: follow it up
            double lookY = s.type == BombType.NUKE ? Mth.lerp(ShotMath.smooth(t / 120f), 6.0, 45.0) : 4.0;
            out.lookAt(at.add(0, lookY, 0)).fov(70f).roll(0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.impact", "IMPACT");
        }

        @Override
        public int fadeInColor() {
            return 0xFFFFFF;
        }

        @Override
        public int fadeInTicks() {
            return 5;
        }
    }

    /** Nuke radius times SkyConfig.EXPLOSION_SCALE (V5), as the bomb really blows. */
    private static double nukeRadius() {
        int radius;
        try {
            radius = SkyConfig.NUKE_RADIUS.get();
        } catch (IllegalStateException notLoaded) {
            radius = 40;
        }
        return SkyConfig.scaled((double) radius);
    }

    private AirstrikeCinematic() {}
}
