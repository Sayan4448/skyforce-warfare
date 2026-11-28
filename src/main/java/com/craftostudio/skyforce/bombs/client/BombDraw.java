package com.craftostudio.skyforce.bombs.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One frame of bomb geometry. Quads are collected per render type (camera-relative), then flushed type by type: alpha
 * blended types sorted back to front, additive ones as they come. All shapes are made of textured quads:
 * billboards, upright billboards, flat quads, annuli, streaks and spheres.
 */
public final class BombDraw {
    /** x, y, z, r, g, b, a, u, v per vertex, 4 vertices per quad. */
    private static final int STRIDE = 9 * 4;

    private static final class QuadList {
        final boolean sorted;
        float[] data = new float[STRIDE * 64];
        float[] depth = new float[64];
        int quads;

        QuadList(boolean sorted) {
            this.sorted = sorted;
        }

        void ensure() {
            if (quads < depth.length) return;
            data = Arrays.copyOf(data, data.length * 2);
            depth = Arrays.copyOf(depth, depth.length * 2);
        }
    }

    private final Map<RenderType, QuadList> lists = new LinkedHashMap<>();
    /** Alpha-blended types drawn after everything else (the black hole hides the glow behind it). */
    private final java.util.Set<RenderType> late = new java.util.HashSet<>();
    private Vec3 cam = Vec3.ZERO;
    private final Vector3f left = new Vector3f(), up = new Vector3f();
    private int vertex;
    /** Daylight on alpha-blended smoke (0.2 at night .. 1 at noon); additive glow keeps its own light. */
    private float shade = 1.0f;

    public void begin(Camera camera, float shade) {
        cam = camera.getPosition();
        left.set(camera.getLeftVector());
        up.set(camera.getUpVector());
        this.shade = Mth.clamp(shade, 0.15f, 1.0f);
        for (QuadList list : lists.values()) list.quads = 0;
    }

    public Vec3 camera() {
        return cam;
    }

    /** Draws this type after the others (still sorted back to front). */
    public void markLate(RenderType type) {
        late.add(type);
    }

    /** Corners pulled in to the far limit must stay at least this far from the camera, or the quad is not scaled whole. */
    private static final float MIN_PULLED_DISTANCE = 16.0f;

    /**
     * Draws everything collected this frame, then forgets it.
     * <p>
     * {@code far} is the far plane of the projection (vanilla: 4 × the render distance in blocks, so 512 blocks at
     * 8 chunks), nearer than a nuke is seen from. Quads reaching past 90 % of it are scaled toward the camera: a
     * scaling centred on the eye keeps every vertex on its screen pixel, so the shape, size and texture on screen are
     * unchanged, only the depth moves. They stay past all terrain (drawn out to 1 render distance), so occlusion holds.
     * A whole quad is scaled (keeps the texture's perspective); a huge one that would come too close only has its far
     * corners pulled in.
     */
    public void flush(MultiBufferSource.BufferSource buffers, Matrix4f pose, float far) {
        float limit = far > 1.0f ? far * 0.9f : Float.MAX_VALUE;
        float limit2 = limit == Float.MAX_VALUE ? Float.MAX_VALUE : limit * limit;
        List<RenderType> smokeFirst = new ArrayList<>();
        for (Map.Entry<RenderType, QuadList> e : lists.entrySet()) {
            if (e.getValue().sorted && e.getValue().quads > 0 && !late.contains(e.getKey())) smokeFirst.add(e.getKey());
        }
        for (Map.Entry<RenderType, QuadList> e : lists.entrySet()) {
            if (!e.getValue().sorted && e.getValue().quads > 0 && !late.contains(e.getKey())) smokeFirst.add(e.getKey());
        }
        for (Map.Entry<RenderType, QuadList> e : lists.entrySet()) {
            if (e.getValue().quads > 0 && late.contains(e.getKey())) smokeFirst.add(e.getKey());
        }
        for (RenderType type : smokeFirst) {
            QuadList list = lists.get(type);
            VertexConsumer vc = buffers.getBuffer(type);
            Integer[] order = new Integer[list.quads];
            for (int i = 0; i < order.length; i++) order[i] = i;
            float k = 1.0f;
            if (list.sorted) {
                float[] depth = list.depth;
                Arrays.sort(order, (a, b) -> Float.compare(depth[b], depth[a]));
                k = shade;
            }
            float[] d = list.data;
            for (int q : order) {
                int base = q * STRIDE;
                // far plane: one scale for the whole quad when it reaches past the limit
                float max2 = 0.0f, min2 = Float.MAX_VALUE;
                for (int v = 0; v < 4; v++) {
                    int o = base + v * 9;
                    float l2 = d[o] * d[o] + d[o + 1] * d[o + 1] + d[o + 2] * d[o + 2];
                    max2 = Math.max(max2, l2);
                    min2 = Math.min(min2, l2);
                }
                float scale = 1.0f;
                boolean perCorner = false;
                if (max2 > limit2) {
                    scale = limit / Mth.sqrt(max2);
                    perCorner = Mth.sqrt(min2) * scale < MIN_PULLED_DISTANCE;
                }
                for (int v = 0; v < 4; v++) {
                    int o = base + v * 9;
                    float s = scale;
                    if (perCorner) {
                        float l2 = d[o] * d[o] + d[o + 1] * d[o + 1] + d[o + 2] * d[o + 2];
                        s = l2 > limit2 ? limit / Mth.sqrt(l2) : 1.0f;
                    }
                    vc.vertex(pose, d[o] * s, d[o + 1] * s, d[o + 2] * s).color(d[o + 3] * k, d[o + 4] * k, d[o + 5] * k, d[o + 6])
                            .uv(d[o + 7], d[o + 8]).endVertex();
                }
            }
            buffers.endBatch(type);
            list.quads = 0;
        }
    }

    // ---- low level -------------------------------------------------------------------------------

    private QuadList list(RenderType type, boolean sorted) {
        return lists.computeIfAbsent(type, t -> new QuadList(sorted));
    }

    private float[] target;
    private int targetBase;

    private void startQuad(RenderType type, boolean sorted, float depth) {
        QuadList list = list(type, sorted);
        list.ensure();
        list.depth[list.quads] = depth;
        target = list.data;
        targetBase = list.quads * STRIDE;
        list.quads++;
        vertex = 0;
    }

    /** One vertex, world position relative to the camera. */
    private void put(float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        int o = targetBase + vertex * 9;
        float[] d = target;
        d[o] = x;
        d[o + 1] = y;
        d[o + 2] = z;
        d[o + 3] = r;
        d[o + 4] = g;
        d[o + 5] = b;
        d[o + 6] = a;
        d[o + 7] = u;
        d[o + 8] = v;
        vertex++;
    }

    private static boolean invisible(float a) {
        return !(a > 0.004f);
    }

    // ---- shapes ----------------------------------------------------------------------------------

    /** Camera-facing square of half-size {@code size}, rotated by {@code rot} radians in the view plane. */
    public void sprite(RenderType type, boolean sorted, double x, double y, double z, float size, float rot,
                float r, float g, float b, float a) {
        if (invisible(a) || size <= 0.0f) return;
        float px = (float) (x - cam.x), py = (float) (y - cam.y), pz = (float) (z - cam.z);
        float c = Mth.cos(rot) * size, s = Mth.sin(rot) * size;
        // rotated axes: L = left*c + up*s, U = up*c - left*s
        float lx = left.x() * c + up.x() * s, ly = left.y() * c + up.y() * s, lz = left.z() * c + up.z() * s;
        float ux = up.x() * c - left.x() * s, uy = up.y() * c - left.y() * s, uz = up.z() * c - left.z() * s;
        startQuad(type, sorted, px * px + py * py + pz * pz);
        put(px + lx - ux, py + ly - uy, pz + lz - uz, r, g, b, a, 0.0f, 1.0f);
        put(px - lx - ux, py - ly - uy, pz - lz - uz, r, g, b, a, 1.0f, 1.0f);
        put(px - lx + ux, py - ly + uy, pz - lz + uz, r, g, b, a, 1.0f, 0.0f);
        put(px + lx + ux, py + ly + uy, pz + lz + uz, r, g, b, a, 0.0f, 0.0f);
    }

    /** Billboard turning around the vertical only (flames): base at (x, y, z), {@code height} tall. */
    public void upright(RenderType type, boolean sorted, double x, double y, double z, float halfWidth, float height,
                 float r, float g, float b, float a) {
        if (invisible(a) || height <= 0.0f) return;
        float px = (float) (x - cam.x), py = (float) (y - cam.y), pz = (float) (z - cam.z);
        float hx = -pz, hz = px; // horizontal, perpendicular to the view direction
        float len = Mth.sqrt(hx * hx + hz * hz);
        if (len < 1.0e-4f) {
            hx = 1.0f;
            hz = 0.0f;
            len = 1.0f;
        }
        hx = hx / len * halfWidth;
        hz = hz / len * halfWidth;
        startQuad(type, sorted, px * px + py * py + pz * pz);
        put(px - hx, py, pz - hz, r, g, b, a, 0.0f, 1.0f);
        put(px + hx, py, pz + hz, r, g, b, a, 1.0f, 1.0f);
        put(px + hx, py + height, pz + hz, r, g, b, a, 1.0f, 0.0f);
        put(px - hx, py + height, pz - hz, r, g, b, a, 0.0f, 0.0f);
    }

    /** Square in the plane spanned by unit axes {@code ax}, {@code ay}, half-size {@code size}, rotated in that plane. */
    public void plane(RenderType type, boolean sorted, double x, double y, double z, Vector3f ax, Vector3f ay, float size, float rot,
               float r, float g, float b, float a) {
        if (invisible(a) || size <= 0.0f) return;
        float px = (float) (x - cam.x), py = (float) (y - cam.y), pz = (float) (z - cam.z);
        float c = Mth.cos(rot) * size, s = Mth.sin(rot) * size;
        float ux = ax.x() * c + ay.x() * s, uy = ax.y() * c + ay.y() * s, uz = ax.z() * c + ay.z() * s;
        float vx = ay.x() * c - ax.x() * s, vy = ay.y() * c - ax.y() * s, vz = ay.z() * c - ax.z() * s;
        startQuad(type, sorted, px * px + py * py + pz * pz);
        put(px - ux - vx, py - uy - vy, pz - uz - vz, r, g, b, a, 0.0f, 0.0f);
        put(px + ux - vx, py + uy - vy, pz + uz - vz, r, g, b, a, 1.0f, 0.0f);
        put(px + ux + vx, py + uy + vy, pz + uz + vz, r, g, b, a, 1.0f, 1.0f);
        put(px - ux + vx, py - uy + vy, pz - uz + vz, r, g, b, a, 0.0f, 1.0f);
    }

    private static final Vector3f X = new Vector3f(1.0f, 0.0f, 0.0f), Z = new Vector3f(0.0f, 0.0f, 1.0f);

    /** Horizontal square (ground glow, scorch). */
    public void flat(RenderType type, boolean sorted, double x, double y, double z, float size, float rot, float r, float g, float b, float a) {
        plane(type, sorted, x, y, z, X, Z, size, rot, r, g, b, a);
    }

    /**
     * Horizontal annulus from {@code inner} to {@code outer} (ring texture: U across the band, V around), with
     * {@code segments} quads; {@code vRepeat} texture repeats around.
     */
    public void ring(RenderType type, double x, double y, double z, float inner, float outer, int segments, float vRepeat, float vScroll,
              float r, float g, float b, float a) {
        if (invisible(a) || outer <= 0.0f) return;
        float px = (float) (x - cam.x), py = (float) (y - cam.y), pz = (float) (z - cam.z);
        inner = Math.max(0.0f, inner);
        for (int i = 0; i < segments; i++) {
            float a0 = i * Mth.TWO_PI / segments, a1 = (i + 1) * Mth.TWO_PI / segments;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float v0 = vScroll + i * vRepeat / segments, v1 = vScroll + (i + 1) * vRepeat / segments;
            startQuad(type, false, 0.0f);
            put(px + c0 * inner, py, pz + s0 * inner, r, g, b, a, 0.0f, v0);
            put(px + c0 * outer, py, pz + s0 * outer, r, g, b, a, 1.0f, v0);
            put(px + c1 * outer, py, pz + s1 * outer, r, g, b, a, 1.0f, v1);
            put(px + c1 * inner, py, pz + s1 * inner, r, g, b, a, 0.0f, v1);
        }
    }

    /** Annulus facing the camera (gravitational lens around the black hole). */
    public void ringFacing(RenderType type, double x, double y, double z, float inner, float outer, int segments, float spin,
                    float r, float g, float b, float a) {
        if (invisible(a) || outer <= 0.0f) return;
        float px = (float) (x - cam.x), py = (float) (y - cam.y), pz = (float) (z - cam.z);
        for (int i = 0; i < segments; i++) {
            float a0 = spin + i * Mth.TWO_PI / segments, a1 = spin + (i + 1) * Mth.TWO_PI / segments;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float d0x = left.x() * c0 + up.x() * s0, d0y = left.y() * c0 + up.y() * s0, d0z = left.z() * c0 + up.z() * s0;
            float d1x = left.x() * c1 + up.x() * s1, d1y = left.y() * c1 + up.y() * s1, d1z = left.z() * c1 + up.z() * s1;
            float v0 = i / (float) segments * 4.0f, v1 = (i + 1) / (float) segments * 4.0f;
            startQuad(type, false, 0.0f);
            put(px + d0x * inner, py + d0y * inner, pz + d0z * inner, r, g, b, a, 0.0f, v0);
            put(px + d0x * outer, py + d0y * outer, pz + d0z * outer, r, g, b, a, 1.0f, v0);
            put(px + d1x * outer, py + d1y * outer, pz + d1z * outer, r, g, b, a, 1.0f, v1);
            put(px + d1x * inner, py + d1y * inner, pz + d1z * inner, r, g, b, a, 0.0f, v1);
        }
    }

    /** Camera-facing line quad from {@code a} to {@code b} (spark texture: V along the length, bright at the head b). */
    public void streak(RenderType type, Vec3 from, Vec3 to, float width, float r, float g, float b, float a) {
        if (invisible(a)) return;
        float ax = (float) (from.x - cam.x), ay = (float) (from.y - cam.y), az = (float) (from.z - cam.z);
        float bx = (float) (to.x - cam.x), by = (float) (to.y - cam.y), bz = (float) (to.z - cam.z);
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        // side = dir x (view vector to the segment middle)
        float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f, mz = (az + bz) * 0.5f;
        float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        float len = Mth.sqrt(sx * sx + sy * sy + sz * sz);
        if (len < 1.0e-5f) return;
        sx = sx / len * width;
        sy = sy / len * width;
        sz = sz / len * width;
        startQuad(type, false, 0.0f);
        put(ax - sx, ay - sy, az - sz, r, g, b, a, 0.0f, 0.0f);
        put(ax + sx, ay + sy, az + sz, r, g, b, a, 1.0f, 0.0f);
        put(bx + sx, by + sy, bz + sz, r, g, b, a, 1.0f, 1.0f);
        put(bx - sx, by - sy, bz - sz, r, g, b, a, 0.0f, 1.0f);
    }

    /**
     * Sphere of latitude / longitude quads; the alpha fades where the surface faces the camera ({@code rim} 0 = flat,
     * 1 = only the silhouette glows), like a shock front seen through.
     */
    public void sphere(RenderType type, double x, double y, double z, float radius, int stacks, int slices, float uvScroll, float rim,
                float r, float g, float b, float a) {
        if (invisible(a) || radius <= 0.0f) return;
        float px = (float) (x - cam.x), py = (float) (y - cam.y), pz = (float) (z - cam.z);
        float[] nx = new float[4], ny = new float[4], nz = new float[4], us = new float[4], vs = new float[4];
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                for (int k = 0; k < 4; k++) {
                    int si = i + (k == 2 || k == 3 ? 1 : 0), sj = j + (k == 1 || k == 2 ? 1 : 0);
                    float phi = Mth.PI * si / stacks, theta = Mth.TWO_PI * sj / slices;
                    nx[k] = Mth.sin(phi) * Mth.cos(theta);
                    ny[k] = Mth.cos(phi);
                    nz[k] = Mth.sin(phi) * Mth.sin(theta);
                    us[k] = sj / (float) slices * 3.0f + uvScroll;
                    vs[k] = si / (float) stacks * 1.5f;
                }
                startQuad(type, false, 0.0f);
                for (int k = 0; k < 4; k++) {
                    float vx = px + nx[k] * radius, vy = py + ny[k] * radius, vz = pz + nz[k] * radius;
                    float vl = Mth.sqrt(vx * vx + vy * vy + vz * vz);
                    float facing = vl < 1.0e-4f ? 0.0f : Math.abs((vx * nx[k] + vy * ny[k] + vz * nz[k]) / vl);
                    float alpha = a * Mth.lerp(rim, 1.0f, (1.0f - facing) * (1.0f - facing) * 1.6f + 0.08f);
                    put(vx, vy, vz, r, g, b, Math.min(1.0f, alpha), us[k], vs[k]);
                }
            }
        }
    }
}
