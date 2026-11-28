package com.craftostudio.skyforce.space.cannon.client;

import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.space.cannon.PlasmaBallEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import static com.craftostudio.skyforce.space.cannon.client.SceneKit.smoothstep;

/**
 * The Jupiter cannon's space scene: starfield, Jupiter with a wide planetary ring in its equatorial plane (shadowed by the
 * planet), the cannon station ({@code skyforce:jupiter_station}, or a box station if the model is missing) sitting on the
 * ring among drifting ring rocks, energy running along the ring into the station, the charge at the muzzle (rotating
 * light rings, converging sparks, a growing core), the shot, and the plasma ball crossing space to the small blue
 * Minecraft planet. Animated from the ball's age (server ticks), so it stays in step with the real shot.
 * <p>Space frame (units about blocks): Jupiter at the origin, radius {@link #RJ}; the station on the ring at
 * {@link #RS}; the blue planet {@link #E_DIST} away along {@link #AIM}.
 */
final class CannonScene implements SceneRenderer {
    static final float RJ = 1200f, RING_IN = 1740f, RING_OUT = 2880f, RS = 2350f;
    static final float E_DIST = 6500f, RE = 220f;
    /** Ball flight in space: leaves the muzzle at CHARGE_TICKS, reaches the blue planet's air at FLIGHT_END. */
    static final float FLIGHT_END = 100f;
    static final float STATION_SIZE = 70f;

    /** Jupiter's poles (and the ring plane, its equator) lean 15 degrees: the ring is seen at an angle. */
    static final Matrix3f AXIS = new Matrix3f().rotateZ(-8f * Mth.DEG_TO_RAD).rotateX(15f * Mth.DEG_TO_RAD);
    static final Vector3f J = new Vector3f();
    /** Ring plane axes (equator) and normal (north). */
    static final Vector3f A = AXIS.transform(new Vector3f(1f, 0f, 0f)), B = AXIS.transform(new Vector3f(0f, 0f, 1f)),
            N = AXIS.transform(new Vector3f(0f, 1f, 0f));
    /** Station on the ring, its outward radial, the firing direction and the station frame. */
    static final Vector3f S = new Vector3f(B).mul(-RS), OUT = new Vector3f(B).negate();
    static final Vector3f AIM = new Vector3f(OUT).mul(0.92f).add(new Vector3f(A).mul(0.38f)).add(new Vector3f(N).mul(0.14f)).normalize();
    static final Vector3f UP = new Vector3f(N).sub(new Vector3f(AIM).mul(N.dot(AIM))).normalize();
    static final Vector3f RIGHT = new Vector3f(UP).cross(AIM).normalize();
    static final Vector3f E = SceneKit.along(S, AIM, E_DIST);
    static final Vector3f SUN = new Vector3f(OUT).mul(0.55f).add(new Vector3f(N).mul(0.5f)).add(new Vector3f(A).mul(-0.7f)).normalize();
    /** Station front (muzzle), computed from the model once it is known. */
    static float muzzleDistance = STATION_SIZE * 0.55f;

    private final PlasmaVisuals.Ball ball;
    private final SceneKit kit = new SceneKit();

    CannonScene(PlasmaVisuals.Ball ball) {
        this.ball = ball;
    }

    float time(float partialTick) {
        return ball.renderAge(partialTick);
    }

    static Vector3f muzzle() {
        return SceneKit.along(S, AIM, muzzleDistance);
    }

    /** Distance the space ball has flown from the muzzle at this age (0 before the shot). */
    static float flown(float age) {
        if (age <= PlasmaBallEntity.CHARGE_TICKS) return 0f;
        float u = Mth.clamp((age - PlasmaBallEntity.CHARGE_TICKS) / (FLIGHT_END - PlasmaBallEntity.CHARGE_TICKS), 0f, 1f);
        float d0 = E_DIST - muzzleDistance - RE, end = 30f;
        // remaining distance shrinks at a constant ratio (a steady zoom for the chase camera), eased in at the muzzle
        float remaining = d0 * (float) Math.pow(end / d0, u * u);
        return d0 - remaining;
    }

    static Vector3f ballAt(float age) {
        return SceneKit.along(muzzle(), AIM, flown(age));
    }

    @Override
    public void render(PoseStack view, MultiBufferSource.BufferSource buffers, CameraState cam, float partialTick) {
        float t = time(partialTick);
        kit.begin(view, cam, SUN);
        // 1. backdrop, then opaque bodies
        kit.stars(buffers);
        kit.gasGiant(buffers, J, RJ, AXIS, -0.12f + t * 0.0004f, SUN);
        kit.blockyPlanet(buffers, E, RE, 24, 48, t * 0.0008f, SUN, 41, SceneKit.EARTH, true);
        station(buffers, t);
        rocks(buffers, t);
        // 2. translucent ring (over the planet's far side, under the station's glow)
        ring(buffers);
        // 3. additive light last
        kit.clouds(buffers, E, RE * 1.02f, 24, 48, t * 0.0011f, SUN, 41);
        kit.atmosphere(buffers, J, RJ * 1.025f, 1f, 0.72f, 0.42f, 0.85f, SUN);
        kit.atmosphere(buffers, E, RE * 1.08f, 0.35f, 0.65f, 1f, 1.1f, SUN);
        energy(buffers, t);
        charge(buffers, t);
        plasmaBall(buffers, t);
    }

    // ---- bodies ---------------------------------------------------------------------------------

    private void station(MultiBufferSource buffers, float t) {
        BBModel model = ModelDraw.model("jupiter_station");
        float sway = 0.002f * Mth.sin(t * 0.05f);
        Vector3f up = new Vector3f(UP).add(new Vector3f(RIGHT).mul(sway)).normalize();
        Vector3f right = new Vector3f(up).cross(AIM).normalize();
        if (model != null) {
            ModelDraw.Bounds bb = ModelDraw.bounds(model);
            float scale = STATION_SIZE / bb.size();
            muzzleDistance = (bb.maxZ - bb.centerZ()) * scale + 2f;
            kit.pushModel(S, right, up, AIM, scale);
            kit.model(model, buffers, 0.3f);
            kit.view.popPose();
        } else {
            // fallback station: a deck, a hull, a dome and a long barrel along +Z (the shot axis)
            float h = STATION_SIZE / 2f;
            muzzleDistance = h * 1.25f + 2f;
            kit.pushModel(S, right, up, AIM, h);
            kit.box(buffers, -0.9f, -0.12f, -0.9f, 0.9f, 0.0f, 0.9f, 0.55f, 0.57f, 0.62f, 0.3f);
            kit.box(buffers, -0.45f, 0.0f, -0.6f, 0.45f, 0.35f, 0.5f, 0.72f, 0.74f, 0.78f, 0.3f);
            kit.box(buffers, -0.25f, 0.35f, -0.35f, 0.25f, 0.6f, 0.15f, 0.35f, 0.55f, 0.85f, 0.35f);
            kit.box(buffers, -0.12f, 0.12f, 0.4f, 0.12f, 0.34f, 1.25f, 0.4f, 0.42f, 0.46f, 0.3f);
            kit.box(buffers, -0.18f, 0.06f, 1.1f, 0.18f, 0.4f, 1.25f, 0.25f, 0.5f, 0.9f, 0.4f);
            kit.box(buffers, -0.85f, 0.0f, -0.85f, -0.7f, 0.5f, -0.7f, 0.5f, 0.52f, 0.56f, 0.3f);
            kit.box(buffers, 0.7f, 0.0f, -0.85f, 0.85f, 0.5f, -0.7f, 0.5f, 0.52f, 0.56f, 0.3f);
            kit.view.popPose();
        }
    }

    /** Ring rocks drifting around the station (blocky, tumbling slowly). */
    private void rocks(MultiBufferSource buffers, float t) {
        for (int i = 0; i < 46; i++) {
            float h1 = SceneKit.hash(i * 7 + 1), h2 = SceneKit.hash(i * 13 + 5), h3 = SceneKit.hash(i * 29 + 11);
            float ang = (-90f + (h1 - 0.5f) * 16f) * Mth.DEG_TO_RAD + t * 0.00004f * (1f + h3);
            float rad = RS + (h2 - 0.5f) * 520f;
            Vector3f p = new Vector3f(A).mul(Mth.cos(ang) * rad).add(new Vector3f(B).mul(Mth.sin(ang) * rad))
                    .add(new Vector3f(N).mul((h3 - 0.5f) * 30f));
            if (p.distance(S) < STATION_SIZE * 0.9f) continue;
            float size = 2f + 9f * h3 * h3;
            Vector3f axis = new Vector3f(h1 - 0.5f, h2 - 0.5f, h3 - 0.5f).normalize();
            float spin = t * (0.4f + h1) * Mth.DEG_TO_RAD;
            Vector3f fwd = rotate(new Vector3f(AIM), axis, spin + h2 * 6f);
            Vector3f upv = rotate(new Vector3f(UP), axis, spin + h2 * 6f);
            Vector3f right = new Vector3f(upv).cross(fwd).normalize();
            kit.pushModel(p, right, upv, fwd, size);
            float g = 0.45f + 0.25f * h1;
            kit.box(buffers, -0.5f, -0.4f, -0.6f, 0.5f, 0.4f, 0.6f, g, g * 0.95f, g * 0.88f, 0.25f);
            kit.view.popPose();
        }
    }

    private static Vector3f rotate(Vector3f v, Vector3f axis, float angle) {
        return v.rotateAxis(angle, axis.x, axis.y, axis.z);
    }

    private void ring(MultiBufferSource buffers) {
        boolean textured = SpaceTex.hasJupiterRing();
        VertexConsumer vc = buffers.getBuffer(BombRenderTypes.smoke(SpaceTex.jupiterRing()));
        kit.ring(vc, J, A, B, RING_IN, RING_OUT, 160, textured ? 4 : 24, textured ? 1f : 8f, 0f, SUN, RJ, (f, shadow, out) -> {
            float dim = shadow ? 0.18f : 1f;
            if (textured) {
                out[0] = 0.95f * dim;
                out[1] = 0.9f * dim;
                out[2] = 0.82f * dim;
                out[3] = 0.9f;
            } else {
                // banded dust and ice with a dark gap (no texture)
                float bands = 0.55f + 0.25f * Mth.sin(f * 37f) + 0.2f * Mth.sin(f * 91f + 1.3f);
                float gap = 1f - smoothstep(0.58f, 0.6f, f) * (1f - smoothstep(0.64f, 0.66f, f));
                float edge = smoothstep(0f, 0.05f, f) * (1f - smoothstep(0.94f, 1f, f));
                out[0] = (0.85f + 0.1f * f) * dim;
                out[1] = (0.78f + 0.08f * f) * dim;
                out[2] = (0.66f + 0.12f * f) * dim;
                out[3] = Mth.clamp(bands, 0f, 1f) * gap * edge * 0.75f;
            }
        });
    }

    // ---- energy --------------------------------------------------------------------------------

    /** Light pulses running along the ring into the station while it charges. */
    private void energy(MultiBufferSource buffers, float t) {
        if (t > PlasmaBallEntity.CHARGE_TICKS + 2f) return;
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.glow(SpaceTex.energyCore()));
        float strength = smoothstep(2f, 12f, t) * (1f - smoothstep(PlasmaBallEntity.CHARGE_TICKS - 2f, PlasmaBallEntity.CHARGE_TICKS + 2f, t));
        for (int k = 0; k < 8; k++) {
            float lead = (t * (0.012f + 0.0004f * t) + k / 8f) % 1f;      // 0 far, 1 at the station
            int side = (k & 1) == 0 ? 1 : -1;
            float arc = side * 150f * (1f - lead);                        // degrees from the station along the ring
            float ang = (-90f + arc) * Mth.DEG_TO_RAD;
            Vector3f p = new Vector3f(A).mul(Mth.cos(ang) * RS).add(new Vector3f(B).mul(Mth.sin(ang) * RS));
            float a = strength * Mth.sin(lead * Mth.PI) * 0.9f;
            kit.sprite(vc, p, 18f + 30f * lead, t * 4f, 0.5f, 0.8f, 1f, a);
            float back = (-90f + arc + side * 6f) * Mth.DEG_TO_RAD;
            Vector3f q = new Vector3f(A).mul(Mth.cos(back) * RS).add(new Vector3f(B).mul(Mth.sin(back) * RS));
            kit.ribbon(vc, q, p, 2f, 9f, 0f, 1f, 0.45f, 0.75f, 1f, 0f, a);
        }
    }

    /** The charge at the muzzle: a growing core, rotating light rings converging on it, sparks; the firing flash. */
    private void charge(MultiBufferSource buffers, float t) {
        float fire = PlasmaBallEntity.CHARGE_TICKS;
        if (t > fire + 14f) return;
        Vector3f m = muzzle();
        VertexConsumer core = buffers.getBuffer(CinemaRenderTypes.glow(SpaceTex.energyCore()));
        float k = smoothstep(4f, fire - 2f, t);
        float size = (2f + 12f * k) * (1f + 0.1f * Mth.sin(t * 1.9f));
        if (t < fire + 1f) {
            kit.sprite(core, m, size * 2.6f, t * 3f, 0.35f, 0.65f, 1f, 0.55f);
            kit.sprite(core, m, size, -t * 5f, 1f, 1f, 1f, 1f);
        }
        // firing flash
        if (t > fire - 1f) {
            float f = (float) Math.exp(-Math.max(0f, t - fire) / 3.5f);
            kit.sprite(core, m, 40f + 120f * (1f - f), t, 0.8f, 0.92f, 1f, f);
        }
        VertexConsumer rings = buffers.getBuffer(CinemaRenderTypes.glow(SceneKit.RING));
        for (int i = 0; i < 3; i++) {
            float appear = 6f + i * 10f;
            if (t < appear || t > fire + 1f) continue;
            float p = Mth.clamp((t - appear) / (fire - appear), 0f, 1f);
            float rad = Mth.lerp((float) Math.pow(p, 1.3), 36f - 6f * i, 7f + 2f * i);
            float w = 2.2f + i * 0.6f;
            float spin = (i % 2 == 0 ? 1 : -1) * (14f * (t - appear) + 0.5f * (t - appear) * (t - appear));
            Vector3f c = SceneKit.along(m, AIM, -4f - 7f * i * (1f - p));
            float alpha = Mth.clamp((t - appear) / 6f, 0f, 1f);
            float wh = smoothstep(0.6f, 1f, p);
            kit.halo(rings, c, RIGHT, UP, Math.max(0f, rad - w), rad + w, 64, spin, Mth.lerp(wh, 0.45f, 1f), Mth.lerp(wh, 0.8f, 1f), 1f, alpha);
        }
        // sparks spiralling into the muzzle (fetch the buffer again: another type was started since)
        if (t > 4f && t < fire) {
            core = buffers.getBuffer(CinemaRenderTypes.glow(SpaceTex.energyCore()));
            float strength = smoothstep(4f, 14f, t) * (1f - smoothstep(fire - 4f, fire, t));
            for (int s = 0; s < 28; s++) {
                float ph = (t * (0.025f + 0.001f * t) + s / 28f) % 1f;
                float rad = 60f * (1f - ph);
                float ang = (s * 137.5f + t * 11f) * Mth.DEG_TO_RAD;
                Vector3f q = new Vector3f(m).add(new Vector3f(RIGHT).mul(Mth.cos(ang) * rad)).add(new Vector3f(UP).mul(Mth.sin(ang) * rad))
                        .add(new Vector3f(AIM).mul((ph - 0.6f) * 20f));
                kit.sprite(core, q, 1.2f, 0f, 0.7f, 0.9f, 1f, Mth.sin(ph * Mth.PI) * strength);
            }
        }
    }

    /** The plasma ball in space, with its trail; a flash where it reaches the blue planet. */
    private void plasmaBall(MultiBufferSource buffers, float t) {
        if (t < PlasmaBallEntity.CHARGE_TICKS) return;
        Vector3f p = ballAt(t);
        float flown = flown(t);
        VertexConsumer trail = buffers.getBuffer(CinemaRenderTypes.glow(SpaceTex.plasmaTrail()));
        float len = Math.min(flown, 700f);
        if (len > 1f) {
            Vector3f tail = SceneKit.along(p, AIM, -len);
            kit.ribbon(trail, tail, p, 1f, 9f, 0f, 1f, 0.4f, 0.7f, 1f, 0f, 0.9f);
        }
        // one buffer at a time: getBuffer of another type ends the previous one (shared builder)
        float flicker = 1f + 0.06f * Mth.sin(t * 3.1f);
        VertexConsumer glow = buffers.getBuffer(CinemaRenderTypes.glow(SceneKit.FLARE));
        kit.sprite(glow, p, 34f * flicker, 0f, 0.3f, 0.55f, 1f, 0.5f);
        VertexConsumer plasma = buffers.getBuffer(CinemaRenderTypes.glow(SpaceTex.plasma()));
        kit.sprite(plasma, p, 14f * flicker, t * 6f, 0.55f, 0.82f, 1f, 1f);
        kit.sprite(plasma, p, 11f, -t * 9f, 0.75f, 0.9f, 1f, 0.8f);
        glow = buffers.getBuffer(CinemaRenderTypes.glow(SceneKit.FLARE));
        kit.sprite(glow, p, 6f, 0f, 1f, 1f, 1f, 1f);
        // entry flash on the blue planet
        if (t > FLIGHT_END - 3f) {
            float f = (float) Math.exp(-Math.max(0f, t - (FLIGHT_END - 3f)) / 4f);
            Vector3f hit = SceneKit.along(E, AIM, -RE);
            kit.sprite(glow, hit, 60f + 240f * (1f - f), t, 0.7f, 0.9f, 1f, f);
        }
    }
}
