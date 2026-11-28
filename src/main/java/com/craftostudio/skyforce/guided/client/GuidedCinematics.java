package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.Shot;
import com.craftostudio.skyforce.cinema.client.ShotMath;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.guided.MirvMissileEntity;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Cinematics of the guided weapons for the player who fires (client config CINEMATIC_SPACE; never inside the blast
 * zone: decided by the server, checked again here), played by cinema.client.CinematicDirector (Shift skips, being hurt
 * stops it):
 * <ul>
 * <li>MIRV: (1) the ICBM lifting off from the ground beside its pad and climbing out of the sky; (2) high above the
 * target, the bus re-entering and releasing its warheads one by one; (3) from the ground outside the zone, the rain of
 * fire and the chain of explosions;</li>
 * <li>cruise missile: one short impact view from a safe distance once the camera is back on the pilot.</li>
 * </ul>
 * Positions come from the entities, else from their far visuals ({@link GuidedVisuals}).
 */
public final class GuidedCinematics {
    private static boolean enabled() {
        return SkyClientConfig.cinematicSpace();
    }

    // ---- MIRV ------------------------------------------------------------------------------------------

    private static final class Mirv {
        final int id, count;
        final Vec3 pad, target, dir, side, away;
        final float zone, ring;
        @Nullable Vec3 lastBus;

        Mirv(int id, Vec3 pad, Vec3 target, float zone, float ring, int count, Vec3 player, float playerYaw) {
            this.id = id;
            this.pad = pad;
            this.target = target;
            this.zone = zone;
            this.ring = ring;
            this.count = count;
            this.dir = ShotMath.horizontalDir(pad, target, playerYaw);
            this.side = new Vec3(-dir.z, 0.0, dir.x);
            this.away = ShotMath.horizontalDir(target, player, playerYaw + 180.0f);
        }

        int phase() {
            return GuidedVisuals.mirvPhase(id);
        }

        @Nullable
        Vec3 missile(float partialTick) {
            return GuidedVisuals.position(id, partialTick);
        }
    }

    /** Server message: the user's MIRV left its pad (he is outside the zone). */
    public static void mirv(int id, Vec3 pad, Vec3 target, float zone, float ring, int count, int power) {
        if (!enabled()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || SpaceRemoteItem.withinDanger(player.position(), target, zone)) return;
        Mirv s = new Mirv(id, pad, target, zone, ring, count, player.position(), player.getYRot());
        CinematicDirector.play(Cinematic.of(new LaunchShot(s), new BusShot(s), new RainShot(s)));
    }

    /** 1: low on the ground behind the pad, the ICBM lifting off and climbing out of the sky. */
    private static final class LaunchShot implements Shot {
        private final Mirv s;
        private double lift = Double.NaN;

        LaunchShot(Mirv s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 200;
        }

        @Override
        public boolean tick(int t) {
            int phase = s.phase();
            return phase >= MirvMissileEntity.SPACE && t > 30 || phase < 0 && t > 60;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            Vec3 base = s.pad.subtract(s.dir.scale(24.0)).add(s.side.scale(9.0)).add(0.0, 1.6, 0.0);
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(base, 24);
            out.pos(base.add(0.0, lift, 0.0));
            Vec3 m = s.missile(partialTick);
            Vec3 look = m != null ? m.add(0.0, 5.0, 0.0) : s.pad.add(0.0, 6.0 + Math.max(0.0, t - 30.0) * 1.2, 0.0);
            float zoom = ShotMath.smooth((t - 40.0f) / 120.0f);
            out.lookAt(look).fov(Mth.lerp(zoom, 72.0f, 48.0f)).roll(0.0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mirv.launch", "ICBM LAUNCH");
        }

        @Override
        public int fadeInTicks() {
            return 8;
        }

        @Override
        public int fadeOutTicks() {
            return 6;
        }
    }

    /**
     * 2: high above the target, level with the separation point: the bus falls in glowing and drops its warheads. It
     * cuts to the ground {@link #HOLD} ticks after the first release, before the first impact (a warhead takes about 41
     * ticks to fall the {@link MirvMissileEntity#SPLIT_HEIGHT} blocks), so shot 3 sees the whole chain land.
     */
    private static final class BusShot implements Shot {
        /** Ticks kept after the first release: with both fades, shot 3 is on screen ~12 ticks before the first impact. */
        private static final int HOLD = 20;
        private final Mirv s;
        private int firstAt = -1, doneAt = -1;

        BusShot(Mirv s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 280;
        }

        @Override
        public boolean tick(int t) {
            if (firstAt < 0 && GuidedVisuals.mirvReleased(s.id) >= 1) firstAt = t;
            if (doneAt < 0) {
                if (firstAt >= 0) doneAt = firstAt + HOLD;
                else if (s.phase() < 0 && t > 20) doneAt = t; // the missile is gone (or out of sight)
            }
            return doneAt >= 0 && t >= doneAt;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            double split = s.target.y + MirvMissileEntity.SPLIT_HEIGHT;
            double dist = s.ring + 34.0;
            Vec3 cam = s.target.add(s.side.scale(dist)).subtract(s.dir.scale(dist * 0.4)).add(0.0, MirvMissileEntity.SPLIT_HEIGHT - 6.0, 0.0);
            out.pos(cam);
            Vec3 bus = s.phase() >= MirvMissileEntity.REENTRY ? s.missile(partialTick) : null;
            if (bus != null) s.lastBus = bus;
            Vec3 look = s.lastBus != null ? s.lastBus : new Vec3(s.target.x, split + 30.0, s.target.z);
            // once the warheads go, tilt down to follow them toward the ground
            float down = firstAt < 0 ? 0.0f : ShotMath.smooth((t - firstAt) / (float) HOLD);
            look = look.lerp(s.target.add(0.0, 20.0, 0.0), down * 0.45);
            out.lookAt(look).fov(62.0f).roll(0.0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mirv.split", "SEPARATION - %s WARHEADS", s.count);
        }

        @Override
        public int fadeInTicks() {
            return 6;
        }

        @Override
        public int fadeOutTicks() {
            return 4;
        }
    }

    /** 3: on the ground outside the zone, looking at the target: the rain of fire and the chain of explosions. */
    private static final class RainShot implements Shot {
        private final Mirv s;
        private double lift = Double.NaN;

        RainShot(Mirv s) {
            this.s = s;
        }

        @Override
        public int maxTicks() {
            return 150;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            double dist = s.zone + 30.0;
            Vec3 base = s.target.add(s.away.scale(dist)).add(s.side.scale(dist * 0.25)).add(0.0, 7.0, 0.0);
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(base, 40);
            out.pos(base.add(0.0, lift, 0.0));
            float k = ShotMath.smooth(t / 60.0f);
            Vec3 look = s.target.add(0.0, Mth.lerp(k, s.ring * 0.6 + 30.0, 6.0), 0.0);
            out.lookAt(look).fov(74.0f).roll(0.0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.mirv.rain", "IMPACT");
        }

        @Override
        public int fadeInTicks() {
            return 4;
        }
    }

    // ---- cruise missile ------------------------------------------------------------------------------

    /** The pilot's view is back: one short impact view from a safe distance. */
    public static void cruiseImpact(Vec3 at, float radius, Vec3 flight) {
        if (!enabled()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || SpaceRemoteItem.withinDanger(player.position(), at, radius)) return;
        Vec3 dir = new Vec3(flight.x, 0.0, flight.z);
        dir = dir.lengthSqr() < 1.0e-4 ? ShotMath.horizontalDir(player.position(), at, player.getYRot()) : dir.normalize();
        CinematicDirector.play(Cinematic.of(new CruiseImpactShot(at, radius, dir)));
    }

    private static final class CruiseImpactShot implements Shot {
        private final Vec3 at, dir, side;
        private final float radius;
        private double lift = Double.NaN;

        CruiseImpactShot(Vec3 at, float radius, Vec3 dir) {
            this.at = at;
            this.radius = radius;
            this.dir = dir;
            this.side = new Vec3(-dir.z, 0.0, dir.x);
        }

        @Override
        public int maxTicks() {
            return 70;
        }

        @Override
        public void camera(float t, float partialTick, CameraState out) {
            double dist = radius * 2.2 + 18.0;
            double drift = 1.0 - 0.06 * Mth.clamp(t / maxTicks(), 0.0f, 1.0f);
            Vec3 base = at.subtract(dir.scale(dist * 0.8 * drift)).add(side.scale(dist * 0.5)).add(0.0, radius * 0.9 + 9.0, 0.0);
            if (Double.isNaN(lift)) lift = ShotMath.clearLift(base, 30);
            out.pos(base.add(0.0, lift, 0.0)).lookAt(at.add(0.0, 2.0, 0.0)).fov(70.0f).roll(0.0f);
        }

        @Override
        public Component caption() {
            return Component.translatableWithFallback("hud.skyforce.cinema.cruise.impact", "TARGET HIT");
        }

        @Override
        public int fadeInColor() {
            return 0xFFFFFF;
        }

        @Override
        public int fadeInTicks() {
            return 6;
        }
    }

    private GuidedCinematics() {}
}
