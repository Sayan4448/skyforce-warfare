package com.craftostudio.skyforce.space.blackhole.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Immediate textured-quad drawing for the black hole and mothership world visuals, in
 * {@code RenderLevelStageEvent.AFTER_PARTICLES} (the level pose already holds the camera rotation: positions are
 * camera-relative). Shapes are drawn in call order (each render type switch flushes the previous one; {@link #end}
 * flushes the last), so the caller layers them: back glow, black core, front glow...
 * <p>Far plane (V4 lesson, same fix as {@code bombs.client.BombDraw.flush}): a quad reaching past 90 % of the
 * projection's far plane would be clipped, so it is scaled toward the eye as a whole: a scaling centred on the eye keeps
 * every vertex on the same pixel, so it looks the same, only its depth moves (still past all terrain, which is drawn to a
 * quarter of the far plane). Near quads are never moved. {@link #focus} gives the same pull for a whole model.
 * <p>Group pull: shapes that overlap a depth-writing model (or each other) must all be pulled by the SAME factor, else
 * their depth order changes (a ring under a far hull lands behind it, a far portal in front of the ship). {@link #fix}
 * sets one factor (from {@link #pull} on the group's farthest point) for every quad until {@link #unfix}; a quad still
 * reaching past the limit then is pulled alone, as in the free mode.
 * Vertex format: position, colour, uv (the {@code bombs.client.BombRenderTypes} glow/smoke types).
 */
public final class FxDraw {
    /** Corners pulled in must stay at least this far from the eye, else only the far corners are pulled. */
    private static final float MIN_PULLED_DISTANCE = 16.0f;

    private MultiBufferSource.BufferSource buffers;
    private Matrix4f pose;
    private Vec3 cam = Vec3.ZERO;
    private final Vector3f left = new Vector3f(), up = new Vector3f();
    private float limit = Float.MAX_VALUE;
    /** Group pull factor set by {@link #fix} (0 = free mode: each quad pulled on its own). */
    private float fixed;
    private boolean drew;
    /** The quad being written: x, y, z, r, g, b, a, u, v per corner. */
    private final float[] quad = new float[36];
    private int corner;

    /** Starts a frame. {@code far}: the projection's far plane (see {@link #farPlane}). */
    public void begin(MultiBufferSource.BufferSource buffers, Matrix4f pose, Camera camera, float far) {
        this.buffers = buffers;
        this.pose = pose;
        this.cam = camera.getPosition();
        this.left.set(camera.getLeftVector());
        this.up.set(camera.getUpVector());
        this.limit = far > 1.0f ? far * 0.9f : Float.MAX_VALUE;
        this.drew = false;
        this.corner = 0;
        this.fixed = 0.0f;
    }

    /** Flushes the last batch (call once at the end of the frame). */
    public void end() {
        if (drew) buffers.endLastBatch();
        drew = false;
    }

    public Vec3 camera() {
        return cam;
    }

    public Vector3f left() {
        return left;
    }

    public Vector3f up() {
        return up;
    }

    /**
     * Far-plane pull for a whole model around {@code center} reaching {@code extent} blocks from it (multiply its
     * camera-relative position and its size by it): 1 when it all fits before the limit.
     */
    public float focus(Vec3 center, float extent) {
        double d = center.distanceTo(cam) + Math.max(0.0f, extent);
        return d > limit ? (float) (limit / d) : 1.0f;
    }

    /** Far-plane pull for a group whose farthest point is {@code farthest} blocks from the eye: 1 when it fits. */
    public float pull(double farthest) {
        return farthest > limit ? (float) (limit / farthest) : 1.0f;
    }

    /** Group mode: every following quad is pulled by {@code scale} (the factor its model is drawn with), see the class doc. */
    public void fix(float scale) {
        this.fixed = scale > 0.0f ? Math.min(1.0f, scale) : 0.0f;
    }

    /** Back to the free mode (each quad pulled on its own). */
    public void unfix() {
        this.fixed = 0.0f;
    }

    /**
     * Far plane of this frame's projection, read from the matrix (a mod may change it), else vanilla's
     * {@code getDepthFar()} (copied from bombs.client.BombVisuals).
     */
    public static float farPlane(Matrix4f projection) {
        float r = -projection.m23();
        if (r > 0.5f) {
            float a = projection.m22() / r;
            float b = projection.m32() + a * projection.m33();
            float denom = a + 1.0f;
            float far = Math.abs(denom) > 1.0e-9f ? b / denom : Float.NaN;
            if (far > 16.0f && far < 1.0e7f) return far;
        }
        return Minecraft.getInstance().gameRenderer.getDepthFar();
    }

    // ---- low level -------------------------------------------------------------------------------

    private VertexConsumer buffer(RenderType type) {
        drew = true;
        return buffers.getBuffer(type);
    }

    /** One corner, camera-relative; every 4th corner emits the quad (pulled in when it reaches past the limit). */
    private void put(VertexConsumer vc, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        int o = corner * 9;
        quad[o] = x;
        quad[o + 1] = y;
        quad[o + 2] = z;
        quad[o + 3] = Mth.clamp(r, 0.0f, 1.0f);
        quad[o + 4] = Mth.clamp(g, 0.0f, 1.0f);
        quad[o + 5] = Mth.clamp(b, 0.0f, 1.0f);
        quad[o + 6] = Mth.clamp(a, 0.0f, 1.0f);
        quad[o + 7] = u;
        quad[o + 8] = v;
        if (++corner < 4) return;
        corner = 0;
        float max2 = 0.0f, min2 = Float.MAX_VALUE;
        for (int k = 0; k < 4; k++) {
            int i = k * 9;
            float l2 = quad[i] * quad[i] + quad[i + 1] * quad[i + 1] + quad[i + 2] * quad[i + 2];
            max2 = Math.max(max2, l2);
            min2 = Math.min(min2, l2);
        }
        float base = fixed > 0.0f ? fixed : 1.0f; // group factor (or none)
        float scale = base;
        boolean perCorner = false;
        if (limit != Float.MAX_VALUE && max2 * base * base > limit * limit) {
            // still past the limit (free mode, or a quad bigger than its group's extent): pulled on its own
            scale = limit / Mth.sqrt(max2);
            perCorner = Mth.sqrt(min2) * scale < MIN_PULLED_DISTANCE;
        }
        for (int k = 0; k < 4; k++) {
            int i = k * 9;
            float s = scale;
            if (perCorner) {
                float l2 = quad[i] * quad[i] + quad[i + 1] * quad[i + 1] + quad[i + 2] * quad[i + 2];
                s = l2 * base * base > limit * limit ? limit / Mth.sqrt(l2) : base;
            }
            vc.vertex(pose, quad[i] * s, quad[i + 1] * s, quad[i + 2] * s).color(quad[i + 3], quad[i + 4], quad[i + 5], quad[i + 6])
                    .uv(quad[i + 7], quad[i + 8]).endVertex();
        }
    }

    private static boolean invisible(float a) {
        return !(a > 0.004f);
    }

    // ---- shapes ----------------------------------------------------------------------------------

    /** Camera-facing square of half-size {@code size}, turned by {@code rot} radians in the view plane. */
    public void sprite(RenderType type, Vec3 p, float size, float rot, float r, float g, float b, float a) {
        if (invisible(a) || size <= 0.0f) return;
        float px = (float) (p.x - cam.x), py = (float) (p.y - cam.y), pz = (float) (p.z - cam.z);
        float c = Mth.cos(rot) * size, s = Mth.sin(rot) * size;
        float lx = left.x * c + up.x * s, ly = left.y * c + up.y * s, lz = left.z * c + up.z * s;
        float ux = up.x * c - left.x * s, uy = up.y * c - left.y * s, uz = up.z * c - left.z * s;
        VertexConsumer vc = buffer(type);
        put(vc, px + lx - ux, py + ly - uy, pz + lz - uz, r, g, b, a, 0.0f, 1.0f);
        put(vc, px - lx - ux, py - ly - uy, pz - lz - uz, r, g, b, a, 1.0f, 1.0f);
        put(vc, px - lx + ux, py - ly + uy, pz - lz + uz, r, g, b, a, 1.0f, 0.0f);
        put(vc, px + lx + ux, py + ly + uy, pz + lz + uz, r, g, b, a, 0.0f, 0.0f);
    }

    /**
     * Rectangle in the plane of unit axes {@code ax}, {@code ay}, half-sizes {@code sx}, {@code sy}; the whole texture
     * mapped on it, its UV turned by {@code uvRot} radians around the centre (a spinning disc texture in a fixed quad).
     */
    public void plane(RenderType type, Vec3 p, Vector3f ax, Vector3f ay, float sx, float sy, float uvRot,
                      float r, float g, float b, float a) {
        if (invisible(a) || sx <= 0.0f || sy <= 0.0f) return;
        float px = (float) (p.x - cam.x), py = (float) (p.y - cam.y), pz = (float) (p.z - cam.z);
        VertexConsumer vc = buffer(type);
        float c = Mth.cos(uvRot) * 0.5f, s = Mth.sin(uvRot) * 0.5f;
        for (int k = 0; k < 4; k++) {
            float i = (k == 1 || k == 2) ? 1.0f : -1.0f, j = (k >= 2) ? 1.0f : -1.0f;
            float x = px + ax.x * sx * i + ay.x * sy * j, y = py + ax.y * sx * i + ay.y * sy * j, z = pz + ax.z * sx * i + ay.z * sy * j;
            put(vc, x, y, z, r, g, b, a, 0.5f + c * i - s * j, 0.5f + s * i + c * j);
        }
    }

    /**
     * Annulus from {@code inner} to {@code outer} in the plane of unit axes {@code ax}, {@code ay}, from angle
     * {@code a0} to {@code a1} (radians); band texture: U across the band (0 inner, 1 outer), V around
     * ({@code vRepeat} repeats over a full turn, scrolled by {@code vScroll}).
     */
    public void annulus(RenderType type, Vec3 p, Vector3f ax, Vector3f ay, float inner, float outer, int segments,
                        float a0, float a1, float vRepeat, float vScroll, float r, float g, float b, float a) {
        if (invisible(a) || outer <= 0.0f || segments <= 0) return;
        float px = (float) (p.x - cam.x), py = (float) (p.y - cam.y), pz = (float) (p.z - cam.z);
        inner = Math.max(0.0f, inner);
        VertexConsumer vc = buffer(type);
        float span = a1 - a0;
        for (int i = 0; i < segments; i++) {
            float t0 = a0 + span * i / segments, t1 = a0 + span * (i + 1) / segments;
            float c0 = Mth.cos(t0), s0 = Mth.sin(t0), c1 = Mth.cos(t1), s1 = Mth.sin(t1);
            float d0x = ax.x * c0 + ay.x * s0, d0y = ax.y * c0 + ay.y * s0, d0z = ax.z * c0 + ay.z * s0;
            float d1x = ax.x * c1 + ay.x * s1, d1y = ax.y * c1 + ay.y * s1, d1z = ax.z * c1 + ay.z * s1;
            float v0 = vScroll + (t0 / Mth.TWO_PI) * vRepeat, v1 = vScroll + (t1 / Mth.TWO_PI) * vRepeat;
            put(vc, px + d0x * inner, py + d0y * inner, pz + d0z * inner, r, g, b, a, 0.0f, v0);
            put(vc, px + d0x * outer, py + d0y * outer, pz + d0z * outer, r, g, b, a, 1.0f, v0);
            put(vc, px + d1x * outer, py + d1y * outer, pz + d1z * outer, r, g, b, a, 1.0f, v1);
            put(vc, px + d1x * inner, py + d1y * inner, pz + d1z * inner, r, g, b, a, 0.0f, v1);
        }
    }

    /** Any quad: corners in order with their UVs. */
    public void quad(RenderType type, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float u0, float v0, float u1, float v1,
                     float u2, float v2, float u3, float v3, float r, float g, float b, float a) {
        if (invisible(a)) return;
        VertexConsumer vc = buffer(type);
        put(vc, (float) (p0.x - cam.x), (float) (p0.y - cam.y), (float) (p0.z - cam.z), r, g, b, a, u0, v0);
        put(vc, (float) (p1.x - cam.x), (float) (p1.y - cam.y), (float) (p1.z - cam.z), r, g, b, a, u1, v1);
        put(vc, (float) (p2.x - cam.x), (float) (p2.y - cam.y), (float) (p2.z - cam.z), r, g, b, a, u2, v2);
        put(vc, (float) (p3.x - cam.x), (float) (p3.y - cam.y), (float) (p3.z - cam.z), r, g, b, a, u3, v3);
    }

    /** {@link #annulus} facing the camera (angle 0 = screen left, PI/2 = screen up). */
    public void facingAnnulus(RenderType type, Vec3 p, float inner, float outer, int segments, float a0, float a1,
                              float vRepeat, float vScroll, float r, float g, float b, float a) {
        annulus(type, p, left, up, inner, outer, segments, a0, a1, vRepeat, vScroll, r, g, b, a);
    }

    private static final Vector3f X = new Vector3f(1.0f, 0.0f, 0.0f), Z = new Vector3f(0.0f, 0.0f, 1.0f);

    /** Horizontal {@link #annulus} (full turn). */
    public void flatRing(RenderType type, Vec3 p, float inner, float outer, int segments, float vRepeat, float vScroll,
                         float r, float g, float b, float a) {
        annulus(type, p, X, Z, inner, outer, segments, 0.0f, Mth.TWO_PI, vRepeat, vScroll, r, g, b, a);
    }

    /** Horizontal {@link #plane} (square). */
    public void flat(RenderType type, Vec3 p, float size, float uvRot, float r, float g, float b, float a) {
        plane(type, p, X, Z, size, size, uvRot, r, g, b, a);
    }

    /**
     * Camera-facing ribbon from {@code from} to {@code to}, {@code width} wide (half each side): U across, V along
     * ({@code vRepeat} over the length, scrolled by {@code vScroll}). Beams, streaks, arcs.
     */
    public void ribbon(RenderType type, Vec3 from, Vec3 to, float width, float vRepeat, float vScroll,
                       float r, float g, float b, float a) {
        ribbon(type, from, to, width, width, vRepeat, vScroll, r, g, b, a, a);
    }

    /** Same with a width and an alpha at each end. */
    public void ribbon(RenderType type, Vec3 from, Vec3 to, float w0, float w1, float vRepeat, float vScroll,
                       float r, float g, float b, float a0, float a1) {
        if (invisible(Math.max(a0, a1))) return;
        float ax = (float) (from.x - cam.x), ay = (float) (from.y - cam.y), az = (float) (from.z - cam.z);
        float bx = (float) (to.x - cam.x), by = (float) (to.y - cam.y), bz = (float) (to.z - cam.z);
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f, mz = (az + bz) * 0.5f;
        float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        float len = Mth.sqrt(sx * sx + sy * sy + sz * sz);
        if (len < 1.0e-5f) return;
        sx /= len;
        sy /= len;
        sz /= len;
        VertexConsumer vc = buffer(type);
        put(vc, ax - sx * w0, ay - sy * w0, az - sz * w0, r, g, b, a0, 0.0f, vScroll);
        put(vc, ax + sx * w0, ay + sy * w0, az + sz * w0, r, g, b, a0, 1.0f, vScroll);
        put(vc, bx + sx * w1, by + sy * w1, bz + sz * w1, r, g, b, a1, 1.0f, vScroll + vRepeat);
        put(vc, bx - sx * w1, by - sy * w1, bz - sz * w1, r, g, b, a1, 0.0f, vScroll + vRepeat);
    }
}
