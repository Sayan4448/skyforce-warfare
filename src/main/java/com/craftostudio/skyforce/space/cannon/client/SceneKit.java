package com.craftostudio.skyforce.space.cannon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Drawing kit of the cannon and meteor space scenes (cinema.client.SceneRenderer): star backdrop, shaded spheres (the
 * textured gas giant), blocky Minecraft-style planets and moons (one flat colour per quad, from value noise), additive
 * atmosphere rims, tilted ring annuli, billboards, ribbons and bbmodels. Space coordinates are arbitrary units (about
 * blocks); the view pose holds the camera rotation only, everything is drawn at (point - camera).
 * <p>Parts copied from the V4 orbital SpaceScene (sphere and sprite maths), which another module is rewriting.
 */
public final class SceneKit {
    public static final ResourceLocation STARS = SpaceTex.cinema("stars"), JUPITER = SpaceTex.cinema("jupiter"),
            FLARE = SpaceTex.cinema("flare"), WHITE = SpaceTex.WHITE;
    public static final ResourceLocation RING = new ResourceLocation(SkyForce.MOD_ID, "textures/effect/ring.png"),
            BEAM = new ResourceLocation(SkyForce.MOD_ID, "textures/effect/beam.png"),
            GLOW = new ResourceLocation(SkyForce.MOD_ID, "textures/effect/glow.png");

    /** RGBA from a unit normal (space frame). */
    @FunctionalInterface
    public interface Shade {
        void apply(float nx, float ny, float nz, float[] out);
    }

    public PoseStack view = new PoseStack();
    public Matrix4f m = new Matrix4f();
    public float camX, camY, camZ;
    /** The scene's sun direction in the view frame (for bbmodel faces, whose normals come out in the view frame). */
    public final Vector3f sunView = new Vector3f();
    private final Vector3f tmp = new Vector3f();
    private final float[] c4 = new float[4];

    /** Start of a frame: camera position and view pose; {@code sun} is the space-frame sun direction (unit). */
    public void begin(PoseStack view, CameraState cam, Vector3f sun) {
        this.view = view;
        this.m = view.last().pose();
        camX = (float) cam.x;
        camY = (float) cam.y;
        camZ = (float) cam.z;
        sunView.set(sun);
        view.last().normal().transform(sunView);
    }

    // ---- backdrop and spheres -------------------------------------------------------------------

    /** Star backdrop, centred on the camera (no parallax); draw it first with the backdrop render type. */
    public void stars(MultiBufferSource buffers) {
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.backdrop(STARS));
        sphere(vc, camX, camY, camZ, 20000f, 16, 32, 2f, 1f, 0f, null, (nx, ny, nz, out) -> {
            out[0] = 0.85f;
            out[1] = 0.88f;
            out[2] = 1f;
            out[3] = 1f;
        });
    }

    /**
     * UV sphere around (cx, cy, cz); U = longitude (+ uOffset), V = north (0) to south (1); {@code axis}: rotation of the
     * poles (null = +Y up). The shade gets the rotated (space) normal.
     */
    public void sphere(VertexConsumer vc, float cx, float cy, float cz, float r, int stacks, int slices,
                       float uRepeat, float vRepeat, float uOffset, @Nullable Matrix3f axis, Shade shade) {
        for (int i = 0; i < stacks; i++) {
            float v0 = i / (float) stacks, v1 = (i + 1) / (float) stacks;
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices, u1 = (j + 1) / (float) slices;
                sphereVertex(vc, cx, cy, cz, r, u0, v0, uRepeat, vRepeat, uOffset, axis, shade);
                sphereVertex(vc, cx, cy, cz, r, u1, v0, uRepeat, vRepeat, uOffset, axis, shade);
                sphereVertex(vc, cx, cy, cz, r, u1, v1, uRepeat, vRepeat, uOffset, axis, shade);
                sphereVertex(vc, cx, cy, cz, r, u0, v1, uRepeat, vRepeat, uOffset, axis, shade);
            }
        }
    }

    private void sphereVertex(VertexConsumer vc, float cx, float cy, float cz, float r, float u, float v,
                              float uRepeat, float vRepeat, float uOffset, @Nullable Matrix3f axis, Shade shade) {
        unit(u, v, axis);
        shade.apply(tmp.x, tmp.y, tmp.z, c4);
        vert(vc, cx + tmp.x * r - camX, cy + tmp.y * r - camY, cz + tmp.z * r - camZ, c4[0], c4[1], c4[2], c4[3],
                u * uRepeat + uOffset, v * vRepeat);
    }

    /** Unit vector of sphere coordinates (u, v) into {@link #tmp}. */
    private void unit(float u, float v, @Nullable Matrix3f axis) {
        float lat = Mth.PI * (0.5f - v), lon = Mth.TWO_PI * u;
        float cl = Mth.cos(lat);
        tmp.set(cl * Mth.cos(lon), Mth.sin(lat), cl * Mth.sin(lon));
        if (axis != null) axis.transform(tmp);
    }

    /** Textured gas giant (cinema jupiter texture) lit by {@code sun}, with a soft limb darkening. */
    public void gasGiant(MultiBufferSource buffers, Vector3f c, float r, Matrix3f axis, float spin, Vector3f sun) {
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.solid(JUPITER));
        sphere(vc, c.x, c.y, c.z, r, 48, 96, 1f, 1f, spin, axis, (nx, ny, nz, out) -> {
            float lit = smoothstep(-0.12f, 0.5f, nx * sun.x + ny * sun.y + nz * sun.z);
            float vx = camX - (c.x + nx * r), vy = camY - (c.y + ny * r), vz = camZ - (c.z + nz * r);
            float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            float facing = Math.max(0f, (nx * vx + ny * vy + nz * vz) / Math.max(len, 1e-3f));
            float s = (0.04f + 0.96f * lit) * (0.55f + 0.45f * Mth.sqrt(facing));
            out[0] = s;
            out[1] = s * 0.97f;
            out[2] = s * 0.94f;
            out[3] = 1f;
        });
    }

    /** Palette of a blocky planet: deep / shallow water, two land colours, sand, ice. */
    public static final float[][] EARTH = {
            {0.13f, 0.30f, 0.72f}, {0.20f, 0.45f, 0.86f}, {0.30f, 0.62f, 0.22f}, {0.22f, 0.50f, 0.16f},
            {0.82f, 0.78f, 0.52f}, {0.94f, 0.96f, 1.0f}};
    public static final float[][] MOON = {
            {0.42f, 0.42f, 0.44f}, {0.50f, 0.50f, 0.52f}, {0.60f, 0.60f, 0.62f}, {0.55f, 0.55f, 0.56f},
            {0.33f, 0.33f, 0.35f}, {0.70f, 0.70f, 0.72f}};

    /**
     * A blocky planet, Minecraft style: one flat colour per quad from two octaves of value noise (oceans and continents
     * for {@link #EARTH}, maria and craters for {@link #MOON}), ice at the poles, each quad lit by its centre normal.
     * Opaque (cinema solid type on the white texture).
     */
    public void blockyPlanet(MultiBufferSource buffers, Vector3f c, float r, int stacks, int slices, float spin,
                             Vector3f sun, int seed, float[][] palette, boolean polarIce) {
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.solid(WHITE));
        for (int i = 0; i < stacks; i++) {
            float v0 = i / (float) stacks, v1 = (i + 1) / (float) stacks;
            float lat = 90f - 180f * (i + 0.5f) / stacks;
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices + spin, u1 = (j + 1) / (float) slices + spin;
                unit((u0 + u1) * 0.5f, (v0 + v1) * 0.5f, null);
                float lit = smoothstep(-0.15f, 0.45f, tmp.x * sun.x + tmp.y * sun.y + tmp.z * sun.z);
                float s = 0.05f + 0.95f * lit;
                float[] col = cell(palette, i, j, slices, seed, Math.abs(lat), polarIce);
                float jitter = 0.94f + 0.12f * hash(i * 131 + j * 71 + seed);
                float cr = col[0] * s * jitter, cg = col[1] * s * jitter, cb = col[2] * s * jitter;
                quadOnSphere(vc, c, r, u0, v0, u1, v1, cr, cg, cb, 1f);
            }
        }
    }

    /** Thin cloud shell (additive, day side only) over a blocky planet. */
    public void clouds(MultiBufferSource buffers, Vector3f c, float r, int stacks, int slices, float spin, Vector3f sun, int seed) {
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.glow(WHITE));
        for (int i = 0; i < stacks; i++) {
            float v0 = i / (float) stacks, v1 = (i + 1) / (float) stacks;
            for (int j = 0; j < slices; j++) {
                float n = noise(j * 0.35f + spin * slices * 0.35f, i * 0.35f, seed + 977);
                if (n < 0.62f) continue;
                float u0 = j / (float) slices + spin, u1 = (j + 1) / (float) slices + spin;
                unit((u0 + u1) * 0.5f, (v0 + v1) * 0.5f, null);
                float lit = smoothstep(-0.1f, 0.4f, tmp.x * sun.x + tmp.y * sun.y + tmp.z * sun.z);
                float a = Mth.clamp((n - 0.62f) * 4f, 0f, 0.7f) * lit;
                if (a > 0.01f) quadOnSphere(vc, c, r, u0, v0, u1, v1, 1f, 1f, 1f, a);
            }
        }
    }

    private void quadOnSphere(VertexConsumer vc, Vector3f c, float r, float u0, float v0, float u1, float v1,
                              float cr, float cg, float cb, float a) {
        cornerOnSphere(vc, c, r, u0, v0, cr, cg, cb, a, 0f, 0f);
        cornerOnSphere(vc, c, r, u1, v0, cr, cg, cb, a, 1f, 0f);
        cornerOnSphere(vc, c, r, u1, v1, cr, cg, cb, a, 1f, 1f);
        cornerOnSphere(vc, c, r, u0, v1, cr, cg, cb, a, 0f, 1f);
    }

    private void cornerOnSphere(VertexConsumer vc, Vector3f c, float r, float u, float v, float cr, float cg, float cb,
                                float a, float tu, float tv) {
        unit(u, v, null);
        vert(vc, c.x + tmp.x * r - camX, c.y + tmp.y * r - camY, c.z + tmp.z * r - camZ, cr, cg, cb, a, tu, tv);
    }

    private static float[] cell(float[][] palette, int i, int j, int slices, int seed, float absLat, boolean polarIce) {
        if (polarIce && absLat > 72f) return palette[5];
        // the noise wraps around the longitude so the seam does not show
        float ang = j / (float) slices * Mth.TWO_PI;
        float x = Mth.cos(ang) * slices * 0.12f, z = Mth.sin(ang) * slices * 0.12f;
        float n = 0.65f * noise(x + i * 0.0f, i * 0.26f + z, seed) + 0.35f * noise(x * 2.3f + 7f, i * 0.6f + z * 2.3f, seed + 17);
        if (palette == MOON) {
            if (n > 0.66f) return palette[4];      // dark maria / crater floors
            if (n < 0.32f) return palette[5];      // bright highlands
            return n > 0.5f ? palette[0] : palette[(i + j) % 2 == 0 ? 1 : 3];
        }
        if (n < 0.47f) return palette[0];
        if (n < 0.53f) return palette[1];
        if (n < 0.56f) return palette[4];
        return n > 0.66f ? palette[3] : palette[2];
    }

    /** Additive rim glow around a sphere (bright edge), tinted, stronger on the day side. */
    public void atmosphere(MultiBufferSource buffers, Vector3f c, float r, float cr, float cg, float cb, float strength, Vector3f sun) {
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.glow(WHITE));
        sphere(vc, c.x, c.y, c.z, r, 32, 64, 1f, 1f, 0f, null, (nx, ny, nz, out) -> {
            float vx = camX - (c.x + nx * r), vy = camY - (c.y + ny * r), vz = camZ - (c.z + nz * r);
            float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            float facing = Math.abs((nx * vx + ny * vy + nz * vz) / Math.max(len, 1e-3f));
            float rim = (float) Math.pow(1f - facing, 3.0);
            float lit = 0.2f + 0.8f * smoothstep(-0.3f, 0.4f, nx * sun.x + ny * sun.y + nz * sun.z);
            out[0] = cr;
            out[1] = cg;
            out[2] = cb;
            out[3] = rim * lit * strength;
        });
    }

    // ---- ring --------------------------------------------------------------------------------------

    /** Colour + alpha of a ring vertex at radius fraction {@code f} (0 inner .. 1 outer), in shadow or not. */
    @FunctionalInterface
    public interface RingShade {
        void apply(float f, boolean shadow, float[] out);
    }

    /**
     * Flat annulus around {@code c} in the plane of unit axes {@code a} / {@code b}, from {@code inner} to {@code outer},
     * in {@code bands} concentric strips; U = radius fraction across the whole ring, V around ({@code vRepeat} times).
     * Vertices in the shadow of the sphere {@code (c, shadowRadius)} (away from the sun) get {@code shadow} = true.
     */
    public void ring(VertexConsumer vc, Vector3f c, Vector3f a, Vector3f b, float inner, float outer, int segments, int bands,
                     float vRepeat, float spin, Vector3f sun, float shadowRadius, RingShade shade) {
        for (int k = 0; k < bands; k++) {
            float f0 = k / (float) bands, f1 = (k + 1) / (float) bands;
            float r0 = Mth.lerp(f0, inner, outer), r1 = Mth.lerp(f1, inner, outer);
            for (int s = 0; s < segments; s++) {
                float t0 = s / (float) segments, t1 = (s + 1) / (float) segments;
                ringVertex(vc, c, a, b, r0, t0, f0, vRepeat, spin, sun, shadowRadius, shade);
                ringVertex(vc, c, a, b, r0, t1, f0, vRepeat, spin, sun, shadowRadius, shade);
                ringVertex(vc, c, a, b, r1, t1, f1, vRepeat, spin, sun, shadowRadius, shade);
                ringVertex(vc, c, a, b, r1, t0, f1, vRepeat, spin, sun, shadowRadius, shade);
            }
        }
    }

    private void ringVertex(VertexConsumer vc, Vector3f c, Vector3f a, Vector3f b, float rad, float t, float f, float vRepeat,
                            float spin, Vector3f sun, float shadowRadius, RingShade shade) {
        float ang = t * Mth.TWO_PI + spin;
        float ca = Mth.cos(ang) * rad, sa = Mth.sin(ang) * rad;
        float px = a.x * ca + b.x * sa, py = a.y * ca + b.y * sa, pz = a.z * ca + b.z * sa;
        // shadow: the point is behind the sphere as seen from the sun
        float along = px * sun.x + py * sun.y + pz * sun.z;
        float ox = px - sun.x * along, oy = py - sun.y * along, oz = pz - sun.z * along;
        boolean shadow = along < 0f && ox * ox + oy * oy + oz * oz < shadowRadius * shadowRadius;
        shade.apply(f, shadow, c4);
        vert(vc, c.x + px - camX, c.y + py - camY, c.z + pz - camZ, c4[0], c4[1], c4[2], c4[3], f, t * vRepeat);
    }

    // ---- billboards and ribbons -------------------------------------------------------------------

    /** Camera-facing quad at a space point, {@code size} = half extent, rolled by {@code rollDeg}. */
    public void sprite(VertexConsumer vc, float x, float y, float z, float size, float rollDeg, float r, float g, float b, float a) {
        if (size <= 0f || a <= 0.005f) return;
        Quaternionf inverse = view.last().pose().getNormalizedRotation(new Quaternionf()).conjugate();
        view.pushPose();
        view.translate(x - camX, y - camY, z - camZ);
        view.mulPose(inverse);
        view.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        Matrix4f mm = view.last().pose();
        vert(vc, mm, -size, -size, 0f, r, g, b, a, 0f, 1f);
        vert(vc, mm, size, -size, 0f, r, g, b, a, 1f, 1f);
        vert(vc, mm, size, size, 0f, r, g, b, a, 1f, 0f);
        vert(vc, mm, -size, size, 0f, r, g, b, a, 0f, 0f);
        view.popPose();
    }

    public void sprite(VertexConsumer vc, Vector3f p, float size, float rollDeg, float r, float g, float b, float a) {
        sprite(vc, p.x, p.y, p.z, size, rollDeg, r, g, b, a);
    }

    /** Camera-facing ribbon from {@code from} (V = v0) to {@code to} (V = v1), U across. */
    public void ribbon(VertexConsumer vc, Vector3f from, Vector3f to, float w0, float w1, float v0, float v1,
                       float r, float g, float b, float a0, float a1) {
        float dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        float mx = (from.x + to.x) * 0.5f - camX, my = (from.y + to.y) * 0.5f - camY, mz = (from.z + to.z) * 0.5f - camZ;
        float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        float len = Mth.sqrt(sx * sx + sy * sy + sz * sz);
        if (len < 1e-6f || Math.max(a0, a1) <= 0.005f) return;
        sx /= len;
        sy /= len;
        sz /= len;
        vert(vc, from.x - sx * w0 - camX, from.y - sy * w0 - camY, from.z - sz * w0 - camZ, r, g, b, a0, 0f, v0);
        vert(vc, from.x + sx * w0 - camX, from.y + sy * w0 - camY, from.z + sz * w0 - camZ, r, g, b, a0, 1f, v0);
        vert(vc, to.x + sx * w1 - camX, to.y + sy * w1 - camY, to.z + sz * w1 - camZ, r, g, b, a1, 1f, v1);
        vert(vc, to.x - sx * w1 - camX, to.y - sy * w1 - camY, to.z - sz * w1 - camZ, r, g, b, a1, 0f, v1);
    }

    /**
     * A flat ring (annulus quad strip) around {@code c} in the plane of unit axes a / b: charge rings around a muzzle,
     * shock rings. UVs as {@code textures/effect/ring.png} (128x16, the V4 orbital rings) wants them: U around the ring
     * (6 repeats), V across it (0 inner, 1 outer).
     */
    public void halo(VertexConsumer vc, Vector3f c, Vector3f a, Vector3f b, float inner, float outer, int segments, float spinDeg,
                     float r, float g, float bl, float alpha) {
        if (alpha <= 0.005f || outer <= 0f) return;
        for (int s = 0; s < segments; s++) {
            float a0 = (s / (float) segments) * Mth.TWO_PI + spinDeg * Mth.DEG_TO_RAD;
            float a1 = ((s + 1) / (float) segments) * Mth.TWO_PI + spinDeg * Mth.DEG_TO_RAD;
            float t0 = s * 6f / segments, t1 = (s + 1) * 6f / segments;
            haloVertex(vc, c, a, b, inner, a0, r, g, bl, alpha, t0, 0f);
            haloVertex(vc, c, a, b, outer, a0, r, g, bl, alpha, t0, 1f);
            haloVertex(vc, c, a, b, outer, a1, r, g, bl, alpha, t1, 1f);
            haloVertex(vc, c, a, b, inner, a1, r, g, bl, alpha, t1, 0f);
        }
    }

    private void haloVertex(VertexConsumer vc, Vector3f c, Vector3f a, Vector3f b, float rad, float ang,
                            float r, float g, float bl, float alpha, float u, float v) {
        float ca = Mth.cos(ang) * rad, sa = Mth.sin(ang) * rad;
        vert(vc, c.x + a.x * ca + b.x * sa - camX, c.y + a.y * ca + b.y * sa - camY, c.z + a.z * ca + b.z * sa - camZ,
                r, g, bl, alpha, u, v);
    }

    // ---- models ------------------------------------------------------------------------------------

    /**
     * Pushes a pose at space point {@code p} with the given orientation (model +X = right, +Y = up, +Z = forward; the
     * three must be unit and orthogonal) and uniform scale. Pop it with {@code view.popPose()}.
     */
    public void pushModel(Vector3f p, Vector3f right, Vector3f up, Vector3f forward, float scale) {
        view.pushPose();
        view.translate(p.x - camX, p.y - camY, p.z - camZ);
        Matrix3f basis = new Matrix3f(right.x, right.y, right.z, up.x, up.y, up.z, forward.x, forward.y, forward.z);
        view.mulPose(new Quaternionf().setFromNormalized(basis));
        view.scale(scale, scale, scale);
    }

    /** Draws a bbmodel centred on the pushed pose (its measured centre at the origin), lit by the scene sun. */
    public void model(BBModel model, MultiBufferSource buffers, float ambient) {
        ModelDraw.Bounds bb = ModelDraw.bounds(model);
        view.pushPose();
        view.translate(-bb.centerX(), -bb.centerY(), -bb.centerZ());
        Vector3f sv = sunView;
        ModelDraw.render(model, view, buffers, true, (nx, ny, nz, out) -> {
            float s = ambient + (1f - ambient) * Math.max(0f, nx * sv.x + ny * sv.y + nz * sv.z);
            out[0] = s;
            out[1] = s;
            out[2] = s * 1.03f;
            out[3] = 1f;
        });
        view.popPose();
    }

    /** Lit box in the pushed model pose (fallback geometry), white texture tinted (r, g, b). */
    public void box(MultiBufferSource buffers, float x0, float y0, float z0, float x1, float y1, float z1,
                    float r, float g, float b, float ambient) {
        Vector3f sv = sunView;
        ModelDraw.box(buffers.getBuffer(CinemaRenderTypes.solid(WHITE)), view.last(), x0, y0, z0, x1, y1, z1, 1f, (nx, ny, nz, out) -> {
            float s = ambient + (1f - ambient) * Math.max(0f, nx * sv.x + ny * sv.y + nz * sv.z);
            out[0] = r * s;
            out[1] = g * s;
            out[2] = b * s;
            out[3] = 1f;
        });
    }

    // ---- low level ---------------------------------------------------------------------------------

    public void vert(VertexConsumer vc, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        vert(vc, m, x, y, z, r, g, b, a, u, v);
    }

    public static void vert(VertexConsumer vc, Matrix4f mm, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        vc.vertex(mm, x, y, z).color(Mth.clamp(r, 0f, 1f), Mth.clamp(g, 0f, 1f), Mth.clamp(b, 0f, 1f), Mth.clamp(a, 0f, 1f))
                .uv(u, v).endVertex();
    }

    public static float smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** 0..1 hash of an int. */
    public static float hash(int n) {
        n = (n << 13) ^ n;
        n = n * (n * n * 15731 + 789221) + 1376312589;
        return (n & 0x7fffffff) / (float) 0x7fffffff;
    }

    /** Smooth 2D value noise in 0..1. */
    public static float noise(float x, float y, int seed) {
        int ix = Mth.floor(x), iy = Mth.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3f - 2f * fx);
        fy = fy * fy * (3f - 2f * fy);
        float a = hash(ix * 374761393 + iy * 668265263 + seed * 1442695041);
        float b = hash((ix + 1) * 374761393 + iy * 668265263 + seed * 1442695041);
        float c = hash(ix * 374761393 + (iy + 1) * 668265263 + seed * 1442695041);
        float d = hash((ix + 1) * 374761393 + (iy + 1) * 668265263 + seed * 1442695041);
        return Mth.lerp(fy, Mth.lerp(fx, a, b), Mth.lerp(fx, c, d));
    }

    /** a x b into a new vector. */
    public static Vector3f cross(Vector3f a, Vector3f b) {
        return new Vector3f(a).cross(b);
    }

    /** start + dir * d into a new vector. */
    public static Vector3f along(Vector3f start, Vector3f dir, float d) {
        return new Vector3f(dir).mul(d).add(start);
    }
}
