package com.craftostudio.skyforce.aliens.client;

import com.craftostudio.skyforce.aliens.AlienInvasionRemoteItem;
import com.craftostudio.skyforce.aliens.AlienTripodEntity;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.Cinematic;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.cinema.client.Shot;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The user's invasion cinematic (client config CINEMATIC_SPACE, never inside the danger zone): the tripod stepping out
 * of the wormhole, a low tracking shot of it striding, then over its shoulder until the heat ray fires.
 */
final class AlienCinematic {
    static void start(AlienTripodEntity t) {
        Vec3 gate = t.position();
        float yaw = t.getYRot() * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 side = new Vec3(fwd.z, 0, -fwd.x);
        Component mode = AlienInvasionRemoteItem.modeName(t.wide() ? 1 : 0);
        CinematicDirector.play(Cinematic.of(
                new Shot() { // 1. the gate: wide establishing shot from in front of it
                    @Override public int maxTicks() { return 60; }
                    @Override public boolean tick(int tick) { return t.isRemoved(); }
                    @Override public void camera(float time, float pt, CameraState out) {
                        Vec3 p = gate.add(fwd.scale(34.0 - time * 0.12)).add(side.scale(6.0)).add(0, 5.0, 0);
                        out.pos(p).lookAt(t.getPosition(pt).add(0, 8.0, 0)).fov(60f);
                    }
                    @Override public Component caption() {
                        return Component.translatableWithFallback("hud.skyforce.cinema.alien.arrival",
                                "ALIEN INVASION - POWER %s/5 - %s", t.power(), mode);
                    }
                },
                new Shot() { // 2. low tracking shot of the striding legs
                    @Override public int maxTicks() { return 70; }
                    @Override public boolean tick(int tick) { return t.isRemoved(); }
                    @Override public void camera(float time, float pt, CameraState out) {
                        Vec3 at = t.getPosition(pt);
                        double a = yaw + Math.PI * 0.5 + time * 0.006;
                        out.pos(at.add(Math.cos(a) * 15.0, 1.2, Math.sin(a) * 15.0)).lookAt(at.add(0, 9.0, 0)).fov(75f);
                    }
                    @Override public Component caption() {
                        return Component.translatableWithFallback("hud.skyforce.cinema.alien.walker", "TRIPOD WALKER");
                    }
                },
                new Shot() { // 3. over the shoulder until the ray has fired a moment
                    private int fired = -1;
                    @Override public int maxTicks() { return 110; }
                    @Override public boolean tick(int tick) {
                        if (t.isRemoved()) return true;
                        if (fired < 0 && t.rayPhase(0f) >= 1f) fired = tick;
                        return fired >= 0 && tick - fired > 18;
                    }
                    @Override public void camera(float time, float pt, CameraState out) {
                        float y = Mth.rotLerp(pt, t.yRotO, t.getYRot()) * Mth.DEG_TO_RAD;
                        Vec3 back = new Vec3(Mth.sin(y), 0, -Mth.cos(y));
                        Vec3 right = new Vec3(-back.z, 0, back.x);
                        Vec3 head = t.head(pt);
                        Vec3 look = t.rayPhase(pt) > 0f ? t.aim() : head.add(back.scale(-30.0)).add(0, -8.0, 0);
                        out.pos(head.add(back.scale(9.0)).add(right.scale(3.0)).add(0, 2.5, 0)).lookAt(look).fov(65f);
                    }
                    @Override public Component caption() {
                        return Component.translatableWithFallback("hud.skyforce.cinema.alien.ray", "HEAT RAY");
                    }
                }));
    }

    private AlienCinematic() {}
}
