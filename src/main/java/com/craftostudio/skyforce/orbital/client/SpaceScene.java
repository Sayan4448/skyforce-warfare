package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import immersive_aircraft.util.Utils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.craftostudio.skyforce.orbital.OrbitalTimeline.smoothstep;

/**
 * The orbital cinematic's space scene: starfield, a huge Jupiter-like gas giant (banded texture, Great Red Spot, glowing
 * atmosphere) with two moons, and the combat satellite above it. Rings of energy form around the satellite and spin
 * faster and faster, then it fires its beam down into the planet. Animated from the strike's age {@code T} (ticks), so
 * the scene stays in step with the real strike (rings until {@link OrbitalTimeline#CHARGE_END}, beam right after).
 * <p>
 * Space frame (arbitrary units, about blocks): satellite at the origin, view axis +Z, the planet 3000 away, 30 degrees
 * below that axis, radius 1500: its upper limb crosses the middle of the frame behind the satellite.
 */
public final class SpaceScene implements SceneRenderer {
    static final float PLANET_DISTANCE = 3000f, PLANET_RADIUS = 1500f;
    /** Beam / lens direction: toward the planet centre (30 degrees below +Z). */
    static final Vector3f D = new Vector3f(0f, -0.5f, 0.8660254f);
    /** Ring plane basis (both perpendicular to D): E1 = +X, E2 = D-rotated up. */
    static final Vector3f E1 = new Vector3f(1f, 0f, 0f), E2 = new Vector3f(0f, 0.8660254f, 0.5f);
    static final Vector3f PLANET = new Vector3f(D).mul(PLANET_DISTANCE);
    /** Toward the sun: behind and left of the cameras, so the planet's day side faces them. */
    static final Vector3f SUN = new Vector3f(-0.55f, 0.45f, -0.70f).normalize();
    /** The satellite model (2.75 blocks wide) drawn twice as big. */
    static final float SATELLITE_SCALE = 2f;
    /** Where the rings and the beam start: just in front of the satellite lens (lens front at 0.5 x scale). */
    static final float EMITTER_DISTANCE = 1.2f * SATELLITE_SCALE;
    static final Vector3f EMITTER = new Vector3f(D).mul(EMITTER_DISTANCE);

    private static final ResourceLocation JUPITER = cinema("jupiter"), STARS = cinema("stars"), IO = cinema("io"),
            EUROPA = cinema("europa"), FLARE = cinema("flare"), WHITE = cinema("white");
    private static final ResourceLocation RING = OrbitalEffectRenderer.RING, BEAM = OrbitalEffectRenderer.BEAM;
    private static final ResourceLocation SATELLITE = new ResourceLocation(SkyForce.MOD_ID, "orbital_satellite");
    private static final Vector3f MOON_IO = new Vector3f(-1150f, 60f, 2250f), MOON_EUROPA = new Vector3f(980f, 300f, 3350f);
    /**
     * The planet's poles lean 28 degrees away from the cameras (and a little sideways), so the belts cross its face like
     * the classic Jupiter view instead of circling a pole seen from above.
     */
    private static final Matrix3f PLANET_AXIS = new Matrix3f().rotateZ(-12f * Mth.DEG_TO_RAD).rotateX(28f * Mth.DEG_TO_RAD);
    private static final float[] RING_TINT = {0.55f, 0.9f, 1f, 1f, 0.82f, 0.45f, 0.62f, 0.7f, 1f, 0.75f, 1f, 0.95f};
    private static final int RING_SEGMENTS = 96;

    private final OrbitalVisual strike;
    private final Vector3f sunView = new Vector3f();
    private final Vector3f tmp = new Vector3f();
    private float camX, camY, camZ;

    public SpaceScene(OrbitalVisual strike) {
        this.strike = strike;
    }

    private static ResourceLocation cinema(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, "textures/effect/cinema/" + name + ".png");
    }

    /** Strike age used by the scene. */
    float time(float partialTick) {
        return strike.renderAge(partialTick);
    }

    @Override
    public void render(PoseStack view, MultiBufferSource.BufferSource buffers, CameraState cam, float partialTick) {
        float t = time(partialTick);
        camX = (float) cam.x;
        camY = (float) cam.y;
        camZ = (float) cam.z;
        Matrix4f m = view.last().pose();
        sunView.set(SUN);
        view.last().normal().transform(sunView);

        // 1. backdrop (no depth): covers the world rendered underneath
        stars(buffers.getBuffer(CinemaRenderTypes.backdrop(STARS)), m);
        // 2. planet and moons (opaque, depth)
        planet(buffers.getBuffer(CinemaRenderTypes.solid(JUPITER)), m, t);
        moon(buffers.getBuffer(CinemaRenderTypes.solid(IO)), m, MOON_IO, 70f, t * 0.002f);
        moon(buffers.getBuffer(CinemaRenderTypes.solid(EUROPA)), m, MOON_EUROPA, 45f, t * 0.0015f);
        // 3. the satellite
        satellite(view, buffers, t);
        // 4. additive light: atmosphere, rings, beam, glows (after every opaque thing)
        atmosphere(buffers.getBuffer(CinemaRenderTypes.glow(WHITE)), m);
        rings(buffers.getBuffer(CinemaRenderTypes.glow(RING)), m, t, false);
        rings(buffers.getBuffer(CinemaRenderTypes.glow(BEAM)), m, t, true);
        beam(buffers.getBuffer(CinemaRenderTypes.glow(BEAM)), m, t);
        glows(buffers.getBuffer(CinemaRenderTypes.glow(FLARE)), view, t);
    }

    // ---- backdrop, planet, moons ----------------------------------------------------------------

    private void stars(VertexConsumer vc, Matrix4f m) {
        // centred on the camera: no parallax, like a sky
        sphere(vc, m, camX, camY, camZ, 20000f, 16, 32, 2f, 1f, 0f, (nx, ny, nz, out) -> {
            out[0] = 0.85f;
            out[1] = 0.88f;
            out[2] = 1f;
            out[3] = 1f;
        });
    }

    private void planet(VertexConsumer vc, Matrix4f m, float t) {
        float px = PLANET.x, py = PLANET.y, pz = PLANET.z, r = PLANET_RADIUS;
        // -0.09: turns the Great Red Spot (texture u 0.62) a little off the centre of the face the cameras see
        sphere(vc, m, px, py, pz, r, 48, 96, 1f, 1f, -0.09f + t * 0.0004f, PLANET_AXIS, (nx, ny, nz, out) -> {
            float lit = smoothstep(-0.12f, 0.5f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            float vx = camX - (px + nx * r), vy = camY - (py + ny * r), vz = camZ - (pz + nz * r);
            float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            float facing = Math.max(0f, (nx * vx + ny * vy + nz * vz) / Math.max(len, 1e-3f));
            float limb = 0.55f + 0.45f * Mth.sqrt(facing);
            float s = (0.04f + 0.96f * lit) * limb;
            out[0] = s;
            out[1] = s * 0.97f;
            out[2] = s * 0.94f;
            out[3] = 1f;
        });
    }

    private void moon(VertexConsumer vc, Matrix4f m, Vector3f c, float r, float spin) {
        sphere(vc, m, c.x, c.y, c.z, r, 16, 32, 1f, 1f, spin, (nx, ny, nz, out) -> {
            float lit = smoothstep(-0.05f, 0.4f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            float s = 0.05f + 0.95f * lit;
            out[0] = s;
            out[1] = s;
            out[2] = s;
            out[3] = 1f;
        });
    }

    /** Additive rim glow around the planet (bright edge, warm on the day side). */
    private void atmosphere(VertexConsumer vc, Matrix4f m) {
        float px = PLANET.x, py = PLANET.y, pz = PLANET.z, r = PLANET_RADIUS * 1.025f;
        sphere(vc, m, px, py, pz, r, 32, 64, 1f, 1f, 0f, (nx, ny, nz, out) -> {
            float vx = camX - (px + nx * r), vy = camY - (py + ny * r), vz = camZ - (pz + nz * r);
            float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            float facing = Math.abs((nx * vx + ny * vy + nz * vz) / Math.max(len, 1e-3f));
            float rim = (float) Math.pow(1f - facing, 3.0);
            float lit = 0.25f + 0.75f * smoothstep(-0.3f, 0.4f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            out[0] = 1f;
            out[1] = 0.72f;
            out[2] = 0.42f;
            out[3] = rim * lit * 0.85f;
        });
    }

    interface Shade {
        /** out = r, g, b, a for the unit normal (nx, ny, nz). */
        void apply(float nx, float ny, float nz, float[] out);
    }

    private void sphere(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float r, int stacks, int slices,
                        float uRepeat, float vRepeat, float uOffset, Shade shade) {
        sphere(vc, m, cx, cy, cz, r, stacks, slices, uRepeat, vRepeat, uOffset, null, shade);
    }

    /**
     * UV sphere around (cx, cy, cz) (space coordinates); U = longitude (+ uOffset), V = north (0) to south (1);
     * {@code axis}: rotation of the sphere's poles (null = +Y up). The shade gets the rotated (space) normal.
     */
    private void sphere(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float r, int stacks, int slices,
                        float uRepeat, float vRepeat, float uOffset, @Nullable Matrix3f axis, Shade shade) {
        float[] c = new float[4];
        for (int i = 0; i < stacks; i++) {
            float v0 = i / (float) stacks, v1 = (i + 1) / (float) stacks;
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices, u1 = (j + 1) / (float) slices;
                sphereVertex(vc, m, cx, cy, cz, r, u0, v0, uRepeat, vRepeat, uOffset, axis, shade, c);
                sphereVertex(vc, m, cx, cy, cz, r, u1, v0, uRepeat, vRepeat, uOffset, axis, shade, c);
                sphereVertex(vc, m, cx, cy, cz, r, u1, v1, uRepeat, vRepeat, uOffset, axis, shade, c);
                sphereVertex(vc, m, cx, cy, cz, r, u0, v1, uRepeat, vRepeat, uOffset, axis, shade, c);
            }
        }
    }

    private void sphereVertex(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float r, float u, float v,
                              float uRepeat, float vRepeat, float uOffset, @Nullable Matrix3f axis, Shade shade, float[] c) {
        float lat = Mth.PI * (0.5f - v), lon = Mth.TWO_PI * u;
        float cl = Mth.cos(lat);
        float nx = cl * Mth.cos(lon), ny = Mth.sin(lat), nz = cl * Mth.sin(lon);
        if (axis != null) {
            tmp.set(nx, ny, nz);
            axis.transform(tmp);
            nx = tmp.x;
            ny = tmp.y;
            nz = tmp.z;
        }
        shade.apply(nx, ny, nz, c);
        vert(vc, m, cx + nx * r - camX, cy + ny * r - camY, cz + nz * r - camZ, c[0], c[1], c[2], c[3],
                u * uRepeat + uOffset, v * vRepeat);
    }

    // ---- satellite ------------------------------------------------------------------------------

    private void satellite(PoseStack view, MultiBufferSource buffers, float t) {
        BBModel model = BBModelLoader.MODELS.get(SATELLITE);
        if (model == null) return;
        view.pushPose();
        view.translate(-camX, -camY, -camZ);
        // lens (+Z) toward the planet, dish (+Y) up: a 30 degree pitch about X; a slow sway while it aims
        view.mulPose(Axis.XP.rotationDegrees(30f));
        view.mulPose(Axis.ZP.rotationDegrees(3f * Mth.sin(t * 0.05f)));
        view.scale(SATELLITE_SCALE, SATELLITE_SCALE, SATELLITE_SCALE);
        for (BBObject object : model.root) renderObject(object, view, buffers);
        view.popPose();
    }

    /** Same transform chain as IA's BBModelRenderer.renderObject, with flat CPU lighting (no entity, no lightmap). */
    private void renderObject(BBObject object, PoseStack pose, MultiBufferSource buffers) {
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        pose.mulPose(Utils.fromXYZ(object.rotation));
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        if (object instanceof BBFaceContainer container) {
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            for (BBFace face : container.getFaces()) {
                VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.cutout(face.texture.location));
                BBFace.BBVertex first = face.vertices[0];
                tmp.set(first.nx, first.ny, first.nz);
                n.transform(tmp);
                float s = 0.28f + 0.72f * Math.max(0f, tmp.dot(sunView));
                for (BBFace.BBVertex v : face.vertices) {
                    vert(vc, m, v.x, v.y, v.z, s, s, s * 1.03f, 1f, v.u, v.v);
                }
            }
        } else if (object instanceof BBBone bone && bone.visibility) {
            for (BBObject child : bone.children) renderObject(child, pose, buffers);
        }
        pose.popPose();
    }

    // ---- charge rings -------------------------------------------------------------------------

    /** {@code halo}: the wide soft band (beam texture, U across) instead of the crisp ring (ring texture, U around). */
    private void rings(VertexConsumer vc, Matrix4f m, float t, boolean halo) {
        if (t > OrbitalTimeline.CHARGE_END + 3) return;
        for (int i = 0; i < 4; i++) {
            float appear = 3f + i * 6f;
            if (t < appear) continue;
            float dt = t - appear;
            float fadeIn = Mth.clamp(dt / 6f, 0f, 1f);
            float p = Mth.clamp((t - appear) / (58f - appear), 0f, 1f);
            float alpha = fadeIn * (1f - smoothstep(57f, 61f, t));
            if (alpha <= 0.01f) continue;
            float radius = Mth.lerp((float) Math.pow(p, 1.4), 9f + 2.4f * i, 2.4f + 0.7f * i)
                    * (1f + 0.5f * (1f - OrbitalTimeline.easeOut(fadeIn)));
            float width = (0.45f + 0.15f * i) * (0.6f + 0.4f * (1f - p));
            float tilt = (40f + 15f * i) * (1f - smoothstep(0f, 0.75f, p));
            float tiltAxis = i * 95f + t * 3f;
            int dir = (i & 1) == 0 ? 1 : -1;
            float speed = 18f + 1.1f * dt;                       // degrees per tick: faster and faster
            float spin = dir * (18f * dt + 0.55f * dt * dt);
            float w = smoothstep(40f, 58f, t);                   // whitens as it converges
            float r = Mth.lerp(w, RING_TINT[i * 3], 1f), g = Mth.lerp(w, RING_TINT[i * 3 + 1], 1f), b = Mth.lerp(w, RING_TINT[i * 3 + 2], 1f);
            if (halo) {
                float h = width * 2.6f;
                ringBand(vc, m, Math.max(0f, radius - h), radius + h, spin, tilt, tiltAxis, true, r, g, b, alpha * 0.35f);
            } else {
                ringBand(vc, m, Math.max(0f, radius - width / 2), radius + width / 2, spin, tilt, tiltAxis, false, r, g, b, alpha);
                // motion-blur ghosts once it spins fast
                float ghost = Mth.clamp((speed - 25f) / 30f, 0f, 1f);
                if (ghost > 0f) {
                    ringBand(vc, m, Math.max(0f, radius - width / 2), radius + width / 2, spin - dir * speed * 0.33f, tilt, tiltAxis, false, r, g, b, alpha * 0.45f * ghost);
                    ringBand(vc, m, Math.max(0f, radius - width / 2), radius + width / 2, spin - dir * speed * 0.66f, tilt, tiltAxis, false, r, g, b, alpha * 0.2f * ghost);
                }
            }
        }
    }

    private final float[] rp = new float[3];

    /** Point at angle {@code angDeg} / radius {@code rad} on a ring around EMITTER in the E1/E2 plane, tilted about an in-plane axis. */
    private void ringPoint(float angDeg, float rad, float tiltDeg, float tiltAxisDeg) {
        float a = angDeg * Mth.DEG_TO_RAD;
        float ca = Mth.cos(a) * rad, sa = Mth.sin(a) * rad;
        // in-plane vector v = E1 * ca + E2 * sa
        float vx = E1.x * ca + E2.x * sa, vy = E1.y * ca + E2.y * sa, vz = E1.z * ca + E2.z * sa;
        // Rodrigues about k (in the plane): v' = v cos + (k x v) sin + k (k.v)(1 - cos)
        float ka = tiltAxisDeg * Mth.DEG_TO_RAD;
        float kx = E1.x * Mth.cos(ka) + E2.x * Mth.sin(ka), ky = E1.y * Mth.cos(ka) + E2.y * Mth.sin(ka), kz = E1.z * Mth.cos(ka) + E2.z * Mth.sin(ka);
        float al = tiltDeg * Mth.DEG_TO_RAD, c = Mth.cos(al), s = Mth.sin(al);
        float cx = ky * vz - kz * vy, cy = kz * vx - kx * vz, cz = kx * vy - ky * vx;
        float kv = kx * vx + ky * vy + kz * vz;
        rp[0] = EMITTER.x + vx * c + cx * s + kx * kv * (1 - c);
        rp[1] = EMITTER.y + vy * c + cy * s + ky * kv * (1 - c);
        rp[2] = EMITTER.z + vz * c + cz * s + kz * kv * (1 - c);
    }

    private void ringBand(VertexConsumer vc, Matrix4f m, float in, float out, float spin, float tilt, float tiltAxis,
                          boolean radialU, float r, float g, float b, float a) {
        if (a <= 0.005f) return;
        for (int k = 0; k < RING_SEGMENTS; k++) {
            float a0 = 360f * k / RING_SEGMENTS + spin, a1 = 360f * (k + 1) / RING_SEGMENTS + spin;
            float t0 = k * 6f / RING_SEGMENTS, t1 = (k + 1) * 6f / RING_SEGMENTS;
            ringPoint(a0, in, tilt, tiltAxis);
            float x0 = rp[0], y0 = rp[1], z0 = rp[2];
            ringPoint(a1, in, tilt, tiltAxis);
            float x1 = rp[0], y1 = rp[1], z1 = rp[2];
            ringPoint(a1, out, tilt, tiltAxis);
            float x2 = rp[0], y2 = rp[1], z2 = rp[2];
            ringPoint(a0, out, tilt, tiltAxis);
            float x3 = rp[0], y3 = rp[1], z3 = rp[2];
            if (radialU) {
                vert(vc, m, x0 - camX, y0 - camY, z0 - camZ, r, g, b, a, 0f, t0);
                vert(vc, m, x1 - camX, y1 - camY, z1 - camZ, r, g, b, a, 0f, t1);
                vert(vc, m, x2 - camX, y2 - camY, z2 - camZ, r, g, b, a, 1f, t1);
                vert(vc, m, x3 - camX, y3 - camY, z3 - camZ, r, g, b, a, 1f, t0);
            } else {
                vert(vc, m, x0 - camX, y0 - camY, z0 - camZ, r, g, b, a, t0, 0f);
                vert(vc, m, x1 - camX, y1 - camY, z1 - camZ, r, g, b, a, t1, 0f);
                vert(vc, m, x2 - camX, y2 - camY, z2 - camZ, r, g, b, a, t1, 1f);
                vert(vc, m, x3 - camX, y3 - camY, z3 - camZ, r, g, b, a, t0, 1f);
            }
        }
    }

    // ---- beam and glows -------------------------------------------------------------------------

    /** Distance from the emitter to the planet surface along D. */
    static float beamLength() {
        return PLANET_DISTANCE - EMITTER_DISTANCE - PLANET_RADIUS;
    }

    /** 0 before the shot, 1 once the beam reached the planet (fires at CHARGE_END, lands 2.5 ticks later). */
    static float beamReach(float t) {
        return smoothstep(OrbitalTimeline.CHARGE_END - 0.5f, OrbitalTimeline.CHARGE_END + 2f, t);
    }

    private void beam(VertexConsumer vc, Matrix4f m, float t) {
        float reach = beamReach(t);
        if (reach <= 0f) return;
        float len = beamLength() * (float) Math.pow(reach, 0.6);
        float pulse = 1f + 0.12f * Mth.sin(t * 2.3f);
        float scroll = t * 0.5f;
        beamRibbon(vc, m, len, 1.4f * pulse, 1f, 1f, 1f, 1f, scroll);
        beamRibbon(vc, m, len, 3.6f * pulse, 0.45f, 0.9f, 1f, 0.8f, scroll * 0.7f);
        beamRibbon(vc, m, len, 9f, 0.25f, 0.5f, 1f, 0.4f, scroll * 0.4f);
    }

    /** A ribbon along D from the emitter, turned toward the camera around its axis; widens with distance so it stays visible. */
    private void beamRibbon(VertexConsumer vc, Matrix4f m, float len, float width, float r, float g, float b, float a, float scroll) {
        // side = normalize(D x (camera - emitter))
        float tx = camX - EMITTER.x, ty = camY - EMITTER.y, tz = camZ - EMITTER.z;
        float sx = D.y * tz - D.z * ty, sy = D.z * tx - D.x * tz, sz = D.x * ty - D.y * tx;
        float sl = Mth.sqrt(sx * sx + sy * sy + sz * sz);
        if (sl < 1e-4f) {
            sx = E1.x;
            sy = E1.y;
            sz = E1.z;
        } else {
            sx /= sl;
            sy /= sl;
            sz /= sl;
        }
        int pieces = 8;
        for (int k = 0; k < pieces; k++) {
            float d0 = len * k / pieces, d1 = len * (k + 1) / pieces;
            float w0 = width * (1f + d0 / 120f) / 2f, w1 = width * (1f + d1 / 120f) / 2f; // perspective-friendly widening
            float a0 = a * (1f - 0.4f * k / pieces), a1 = a * (1f - 0.4f * (k + 1) / pieces);
            float x0 = EMITTER.x + D.x * d0, y0 = EMITTER.y + D.y * d0, z0 = EMITTER.z + D.z * d0;
            float x1 = EMITTER.x + D.x * d1, y1 = EMITTER.y + D.y * d1, z1 = EMITTER.z + D.z * d1;
            float v0 = d0 / 16f + scroll, v1 = d1 / 16f + scroll;
            vert(vc, m, x0 - sx * w0 - camX, y0 - sy * w0 - camY, z0 - sz * w0 - camZ, r, g, b, a0, 0f, v0);
            vert(vc, m, x0 + sx * w0 - camX, y0 + sy * w0 - camY, z0 + sz * w0 - camZ, r, g, b, a0, 1f, v0);
            vert(vc, m, x1 + sx * w1 - camX, y1 + sy * w1 - camY, z1 + sz * w1 - camZ, r, g, b, a1, 1f, v1);
            vert(vc, m, x1 - sx * w1 - camX, y1 - sy * w1 - camY, z1 - sz * w1 - camZ, r, g, b, a1, 0f, v1);
        }
    }

    private void glows(VertexConsumer vc, PoseStack view, float t) {
        // energy core in front of the lens: grows with the charge, flares when it fires
        float core = 0.25f + 1.4f * smoothstep(8f, 56f, t);
        if (t > 57f) core += 6f * (1f - Math.abs(t - 60.5f) / 3.5f) * (t < 64f ? 1f : 0f);
        core *= 1f + 0.12f * Mth.sin(t * 1.7f);
        if (t < OrbitalTimeline.CHARGE_END + 10f) {
            sprite(vc, view, EMITTER.x, EMITTER.y, EMITTER.z, core * 2.6f, t * 3f, 0.35f, 0.8f, 1f, 0.55f);
            sprite(vc, view, EMITTER.x, EMITTER.y, EMITTER.z, core, -t * 5f, 1f, 1f, 1f, 1f);
        }
        // motes spiralling into the core while it charges
        if (t > 8f && t < 58f) {
            float strength = smoothstep(8f, 20f, t) * (1f - smoothstep(54f, 58f, t));
            for (int k = 0; k < 24; k++) {
                float phase = (t * (0.03f + 0.0012f * t) + k / 24f) % 1f;
                float rad = 11f * (1f - phase);
                float ang = (k * 137.5f + t * 9f) * Mth.DEG_TO_RAD;
                float px = EMITTER.x + (E1.x * Mth.cos(ang) + E2.x * Mth.sin(ang)) * rad + D.x * (phase - 0.5f) * 2f;
                float py = EMITTER.y + (E1.y * Mth.cos(ang) + E2.y * Mth.sin(ang)) * rad + D.y * (phase - 0.5f) * 2f;
                float pz = EMITTER.z + (E1.z * Mth.cos(ang) + E2.z * Mth.sin(ang)) * rad + D.z * (phase - 0.5f) * 2f;
                float a = Mth.sin(phase * Mth.PI) * strength;
                sprite(vc, view, px, py, pz, 0.22f, 0f, 0.7f, 0.95f, 1f, a);
            }
        }
        // impact flash on the planet where the beam lands
        float reach = beamReach(t);
        if (reach >= 0.99f) {
            float since = t - (OrbitalTimeline.CHARGE_END + 2f);
            float flash = (float) Math.exp(-Math.max(0f, since) / 5f);
            float len = beamLength();
            float hx = EMITTER.x + D.x * len, hy = EMITTER.y + D.y * len, hz = EMITTER.z + D.z * len;
            sprite(vc, view, hx, hy, hz, 60f + 260f * (1f - flash), t * 2f, 1f, 0.95f, 0.85f, 0.35f + 0.65f * flash);
            sprite(vc, view, hx, hy, hz, 140f + 500f * (1f - flash), -t, 0.45f, 0.8f, 1f, 0.3f * flash + 0.15f);
        }
    }

    /** Camera-facing quad at a space point, {@code size} = half extent. */
    private void sprite(VertexConsumer vc, PoseStack view, float x, float y, float z, float size, float rollDeg,
                        float r, float g, float b, float a) {
        if (size <= 0f || a <= 0.005f) return;
        // view holds the camera rotation only: undo it for a billboard (inverse rotation = conjugate)
        Quaternionf inverse = view.last().pose().getNormalizedRotation(new Quaternionf()).conjugate();
        view.pushPose();
        view.translate(x - camX, y - camY, z - camZ);
        view.mulPose(inverse);
        view.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        Matrix4f m = view.last().pose();
        vert(vc, m, -size, -size, 0f, r, g, b, a, 0f, 1f);
        vert(vc, m, size, -size, 0f, r, g, b, a, 1f, 1f);
        vert(vc, m, size, size, 0f, r, g, b, a, 1f, 0f);
        vert(vc, m, -size, size, 0f, r, g, b, a, 0f, 0f);
        view.popPose();
    }

    private static void vert(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        vc.vertex(m, x, y, z).color(Mth.clamp(r, 0f, 1f), Mth.clamp(g, 0f, 1f), Mth.clamp(b, 0f, 1f), Mth.clamp(a, 0f, 1f)).uv(u, v).endVertex();
    }
}
