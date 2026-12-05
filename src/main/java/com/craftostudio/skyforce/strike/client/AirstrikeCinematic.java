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
import com.craftostudio.skyforce.strike.StrikePlaneEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The caller's carpet-bombing cinematic (client config "cinematicAirstrike"):
 * <ol>
 *   <li>V9: the long approach, the camera flying ahead of the giant bomber;</li>
 *   <li>the bomber seen from the side of its path (it crosses the frame);</li>
 *   <li>V9: right under the bomb bay as its doors open and the first bombs leave;</li>
 *   <li>V9: the string of bombs falling, seen from the side;</li>
 *   <li>the whole carpet from afar (wide), the view walking along the line as the impacts follow one another.</li>
 * </ol>
 * Driven by the server's START / RELEASE messages and by the bomb entities disappearing (impacts).
 */
public final class AirstrikeCinematic {
    @Nullable private static Session session;

    /** What one airstrike cinematic knows about its strike. */
    private static final class Session {
        final int planeId, load;
        final Vec3 target, dir, side;
        final double half;
        final BombType type;
        final List<Bomb> bombs = new ArrayList<>();
        boolean allReleased;
        int ticks, allLandedAt = -1, firstLandedAt = -1;

        Session(int planeId, Vec3 target, Vec3 dir, BombType type, double half, int load) {
            this.planeId = planeId;
            this.target = target;
            this.dir = dir;
            this.side = new Vec3(-dir.z, 0, dir.x);
            this.type = type;
            this.half = half;
            this.load = Math.max(1, load);
        }

        @Nullable
        Entity entity(int id) {
            var level = Minecraft.getInstance().level;
            if (level == null || id < 0) return null;
            Entity e = level.getEntity(id);
            return e == null || e.isRemoved() ? null : e;
        }

        /** Once per tick, by the shot playing: which bombs have landed (seen, then gone; or never seen at all). */
        void update() {
            ticks++;
            int landed = 0;
            for (Bomb b : bombs) {
                if (!b.landed) {
                    Entity e = entity(b.id);
                    if (e != null) {
                        b.seen = true;
                        b.last = e.position();
                    } else if (b.seen || ticks - b.releasedAt > 25) {
                        b.landed = true;
                    }
                }
                if (b.landed) landed++;
            }
            if (landed > 0 && firstLandedAt < 0) firstLandedAt = ticks;
            if (allReleased && landed == bombs.size() && allLandedAt < 0) allLandedAt = ticks;
        }

        int landed() {
            int n = 0;
            for (Bomb b : bombs) if (b.landed) n++;
            return n;
        }

        /** Ground point of bomb {@code i} of the line (from the near end). */
        Vec3 aim(int i) {
            double off = load <= 1 ? 0 : -half + 2 * half * i / (load - 1);
            return target.add(dir.scale(off));
        }

        Component bombName() {
            return Component.translatable(SkyItems.BOMBS.get(type).get().getDescriptionId());
        }
    }

    private static final class Bomb {
        final int id, releasedAt;
        boolean seen, landed;
        @Nullable Vec3 last;

        Bomb(int id, int releasedAt) {
            this.id = id;
            this.releasedAt = releasedAt;
        }
    }

    public static void start(int planeId, Vec3 target, int bombType, float dirX, float dirZ, float half, int load) {
        if (!enabled()) return;
        BombType[] types = BombType.values();
        BombType type = bombType >= 0 && bombType < types.length ? types[bombType] : BombType.NUKE;
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        Vec3 dir = len < 1e-3 ? new Vec3(0, 0, 1) : new Vec3(dirX / len, 0, dirZ / len);
        // Defence in depth (the server already sends no START then): never hold the caller still in the blast zone.
        var player = Minecraft.getInstance().player;
        if (player == null || AirstrikeRemoteItem.inDangerZone(player.position(), target, type, dir, half)) return;
        Session s = new Session(planeId, target, dir, type, half, load);
        if (CinematicDirector.play(Cinematic.of(new ApproachShot(s), new ArrivalShot(s), new BayShot(s), new StringShot(s), new CarpetShot(s)))) session = s;
    }

    public static void released(int planeId, int bombId, boolean last) {
        Session s = session;
        if (s != null && s.planeId == planeId) {
            s.bombs.add(new Bomb(bombId, s.ticks));
            if (last) s.allReleased = true;
        }
    }

    private static boolean enabled() {
        try {
            return SkyClientConfig.CINEMATIC_AIRSTRIKE.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    @Nullable
    private static StrikePlaneEntity plane(Session s) {
        return s.entity(s.planeId) instanceof StrikePlaneEntity p ? p : null;
    }

    /** 0 (V9): the long approach, the camera flying ahead of the bomber and looking back at it. Ends 150 blocks before the line. */
    private static final class ApproachShot implements Shot {
        private final Session s;
        private int missing;

        ApproachShot(Session s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 140;
        }

        @Override
        public boolean tick(int t) {
            s.update();
            StrikePlaneEntity plane = plane(s);
            missing = plane == null ? missing + 1 : 0;
            boolean close = plane == null ? missing > 20
                    : plane.bayOpen() || s.target.subtract(plane.position()).dot(s.dir) < s.half + 150.0;
            return (close && t >= 4) || !s.bombs.isEmpty();
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            StrikePlaneEntity plane = plane(s);
            if (plane == null) {
                out.pos(s.target.subtract(s.dir.scale(70)).add(0, 35, 0)).lookAt(s.target.add(0, 10, 0)).fov(60f).roll(0f);
                return;
            }
            Vec3 p = plane.getPosition(partialTick);
            // ahead, off the wing tip and a little above, drifting closer: the bomber grows in the frame
            double ahead = 46.0 - 12.0 * ShotMath.smooth(t / maxTicks());
            out.pos(p.add(s.dir.scale(ahead)).subtract(s.side.scale(15)).add(0, 6, 0)).lookAt(p).fov(55f).roll(3f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.inbound", "AIR SUPPORT INBOUND - %s", s.bombName());
        }

        @Override
        public Component title() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.approach", "ON APPROACH");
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

    /** 1: from the side of the flight path, the huge bomber comes in and crosses the frame. Ends when its bay opens. */
    private static final class ArrivalShot implements Shot {
        private final Session s;
        @Nullable private Vec3 cam;
        private int missing;

        ArrivalShot(Session s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 300;
        }

        @Override
        public boolean tick(int t) {
            s.update();
            StrikePlaneEntity plane = plane(s);
            missing = plane == null ? missing + 1 : 0;
            boolean bay = (plane != null && plane.bayOpen()) || !s.bombs.isEmpty();
            return (bay && t >= 4) || missing > 30;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            StrikePlaneEntity plane = plane(s);
            if (plane == null && cam == null) {
                // not tracked (yet): look along the approach toward the target from above
                Vec3 p = s.target.subtract(s.dir.scale(70)).add(0, 35, 0);
                out.pos(p).lookAt(s.target.add(0, 10, 0)).fov(60f).roll(0f);
                return;
            }
            if (cam == null) {
                // abeam the start of the line, well to the side and a little below the bomber: it passes across the view
                Vec3 base = s.target.subtract(s.dir.scale(s.half + 25)).add(s.side.scale(70));
                base = new Vec3(base.x, Math.max(s.target.y + 8, plane.getY() - 14), base.z);
                cam = base.add(0, ShotMath.clearLift(base, 40), 0);
            }
            out.pos(cam);
            Vec3 look = plane != null ? plane.getPosition(partialTick).add(s.dir.scale(6)) : s.target.add(0, 20, 0);
            out.lookAt(look).fov(50f).roll(0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.inbound", "AIR SUPPORT INBOUND - %s", s.bombName());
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

    /** 2 (V9): right under the bomb bay, looking up as the doors open. Ends a moment after the first bombs left. */
    private static final class BayShot implements Shot {
        private final Session s;
        @Nullable private Vec3 lastPlane;
        private int missing, out = -1;

        BayShot(Session s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 120;
        }

        @Override
        public boolean tick(int t) {
            s.update();
            StrikePlaneEntity plane = plane(s);
            if (plane != null) lastPlane = plane.position();
            missing = plane == null ? missing + 1 : 0;
            if (out < 0 && s.bombs.size() >= Math.min(3, s.load)) out = t;
            return (out >= 0 && t - out >= 10) || s.firstLandedAt >= 0 || missing > 30;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            StrikePlaneEntity plane = plane(s);
            Vec3 p = plane != null ? plane.getPosition(partialTick) : lastPlane != null ? lastPlane : s.target.add(0, 50, 0);
            // just behind the bay and well under it, looking up: the doors and the first bombs come at the camera
            out.pos(p.subtract(s.dir.scale(5)).add(0, -10, 0)).lookAt(p.add(s.dir.scale(5))).fov(80f).roll(0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.carpet", "BOMB BAY OPEN - %s x%s",
                    s.bombName(), s.load);
        }

        @Override
        public Component title() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.bay", "BAY OPEN");
        }

        @Override
        public float shake(float t) {
            return 0.3f; // airframe rumble
        }

        @Override
        public int fadeInTicks() {
            return 3;
        }

        @Override
        public int fadeOutTicks() {
            return 0;
        }
    }

    /** 3 (V9): the string of bombs falling away from the belly, from behind and to the side. Ends at the first impact. */
    private static final class StringShot implements Shot {
        private final Session s;
        @Nullable private Vec3 lastPlane;
        private int missing, lastRelease = -1;

        StringShot(Session s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 240;
        }

        @Override
        public boolean tick(int t) {
            s.update();
            StrikePlaneEntity plane = plane(s);
            if (plane != null) lastPlane = plane.position();
            missing = plane == null ? missing + 1 : 0;
            if (s.allReleased && lastRelease < 0) lastRelease = t;
            boolean streamDone = s.allReleased && t - lastRelease >= 15;
            return s.firstLandedAt >= 0 || streamDone || missing > 30;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            StrikePlaneEntity plane = plane(s);
            Vec3 p = plane != null ? plane.getPosition(partialTick) : lastPlane != null ? lastPlane : s.target.add(0, 50, 0);
            // behind, below and a little to the side: the belly, the open bay and the falling bombs fill the frame
            Vec3 cam = p.subtract(s.dir.scale(30)).add(s.side.scale(22)).add(0, -13, 0);
            // aim between the bomber and the lowest bomb still falling: the whole string stays in frame
            double low = p.y - 7;
            for (Bomb b : s.bombs) if (!b.landed && b.last != null) low = Math.min(low, b.last.y);
            out.pos(cam).lookAt(p.x - s.dir.x * 6, (p.y + Math.max(low, p.y - 40)) * 0.5, p.z - s.dir.z * 6).fov(72f).roll(-5f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.carpet", "BOMB BAY OPEN - %s x%s",
                    s.bombName(), s.load);
        }

        @Override
        public Component title() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.string", "BOMBS AWAY");
        }

        @Override
        public int fadeInTicks() {
            return 3;
        }

        @Override
        public int fadeOutTicks() {
            return 0; // hard cut on the first impact
        }
    }

    /** 3: the line from a safe distance; the view walks along it as the impacts follow one another. */
    private static final class CarpetShot implements Shot {
        private final Session s;
        private double lift = Double.NaN;
        private double look, lookO;

        CarpetShot(Session s) {
            this.s = s;
            this.look = this.lookO = -s.half;
        }

        private double distance() {
            double d = switch (s.type) {
                case NUKE -> Math.max(110.0, nukeRadius() * 2.6);
                case TITAN -> 70.0;
                case THERMOBARIC, SINGULARITY, SHRAPNEL -> 58.0;
                default -> 50.0;
            };
            return d + s.half * 1.3; // V9: wide, the whole carpet in frame
        }

        private int tail() {
            return switch (s.type) {
                case NUKE -> 140;
                case TITAN, SINGULARITY, SMOKE -> 90;
                default -> 60;
            };
        }

        @Override
        public int maxTicks() {
            return 420;
        }

        @Override
        public boolean tick(int t) {
            s.update();
            // the view's aim: the next bomb to land (the last one once all are down)
            int next = Math.min(s.landed(), s.load - 1);
            double want = s.aim(next).subtract(s.target).dot(s.dir);
            lookO = look;
            look += (want - look) * 0.12;
            return s.allLandedAt >= 0 && s.ticks - s.allLandedAt > tail();
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            double dist = distance() * (1.0 - 0.06 * Mth.clamp(t / maxTicks(), 0f, 1f));
            Vec3 base = s.target.subtract(s.dir.scale(dist * 0.3)).add(s.side.scale(dist * 0.9)).add(0, dist * 0.4, 0);
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(base, 40);
            out.pos(base.add(0, lift, 0));
            Vec3 at = s.target.add(s.dir.scale(Mth.lerp(partialTick, lookO, look)));
            // the nuke's clouds climb: follow them up
            double lookY = s.type == BombType.NUKE ? Mth.lerp(ShotMath.smooth(t / 160f), 6.0, 45.0) : 4.0;
            out.lookAt(at.add(0, lookY, 0)).fov(76f).roll(0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.impact", "IMPACT");
        }

        @Override
        public Component title() {
            return Component.translatableWithFallback("hud.skyforce.cinema.airstrike.wide", "CARPET BOMBING");
        }

        @Override
        public float shake(float t) {
            return 1.2f * Math.max(0f, 1f - t / 60f);
        }

        @Override
        public float timeScale(int t) {
            return t < 12 ? 0.4f : 1f; // slow motion on the first impacts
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
