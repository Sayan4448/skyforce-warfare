package com.craftostudio.skyforce.space.cannon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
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
 * One frame of world-space effect quads for the plasma ball and the meteor (same recipe as the V4 bomb visuals, whose
 * drawer is package-private): quads are collected per render type, camera-relative, then flushed type by type, alpha
 * blended types sorted back to front. Quads past 90 % of the projection's far plane are scaled toward the camera, which
 * keeps them on the same pixels (only the depth moves): a meteor 500 blocks up is still drawn at a short render distance.
 * <p>Use it at {@code RenderLevelStageEvent.Stage.AFTER_PARTICLES} with the event pose (it holds the camera rotation).
 */
public final class FxDraw {
    /** x, y, z, r, g, b, a, u, v per vertex, 4 vertices per quad. */
    private static final int STRIDE = 9 * 4;
    /** Corners pulled in to the far limit must stay at least this far from the camera, or the quad is not scaled whole. */
    private static final float MIN_PULLED_DISTANCE = 16.0f;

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
    private Vec3 cam = Vec3.ZERO;
    private final Vector3f left = new Vector3f(), up = new Vector3f();
    private float[] target;
    private int targetBase, vertex;
    /** Daylight on alpha-blended smoke (night = darker); additive glow keeps its own light. */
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

    /** Draws everything collected this frame, then forgets it. {@code far}: far plane of the projection. */
    public void flush(MultiBufferSource.BufferSource buffers, Matrix4f pose, float far) {
        float limit = far > 1.0f ? far * 0.9f : Float.MAX_VALUE;
        float limit2 = limit == Float.MAX_VALUE ? Float.MAX_VALUE : limit * limit;
        List<RenderType> order = new ArrayList<>();
        for (Map.Entry<RenderType, QuadList> e : lists.entrySet()) if (e.getValue().sorted && e.getValue().quads > 0) order.add(e.getKey());
        for (Map.Entry<RenderType, QuadList> e : lists.entrySet()) if (!e.getValue().sorted && e.getValue().quads > 0) order.add(e.getKey());
        for (RenderType type : order) {
            QuadList list = lists.get(type);
            VertexConsumer vc = buffers.getBuffer(type);
            Integer[] idx = new Integer[list.quads];
            for (int i = 0; i < idx.length; i++) idx[i] = i;
            float k = 1.0f;
            if (list.sorted) {
                float[] depth = list.depth;
                Arrays.sort(idx, (a, b) -> Float.compare(depth[b], depth[a]));
                k = shade;
            }
            float[] d = list.data;
            for (int q : idx) {
                int base = q * STRIDE;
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

    /**
     * Far plane of this frame's projection, read from the matrix (a mod may change it), else vanilla's
     * {@code getDepthFar()} (same derivation as the V4 bomb visuals).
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

    private void startQuad(RenderType type, boolean sorted, float depth) {
        QuadList list = lists.computeIfAbsent(type, t -> new QuadList(sorted));
        list.ensure();
        list.depth[list.quads] = depth;
        target = list.data;
        targetBase = list.quads * STRIDE;
        list.quads++;
        vertex = 0;
    }

    private void put(float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        int o = targetBase + vertex * 9;
        float[] d = target;
        d[o] = x;
        d[o + 1] = y;
        d[o + 2] = z;
        d[o + 3] = Mth.clamp(r, 0.0f, 1.0f);
        d[o + 4] = Mth.clamp(g, 0.0f, 1.0f);
        d[o + 5] = Mth.clamp(b, 0.0f, 1.0f);
        d[o + 6] = Mth.clamp(a, 0.0f, 1.0f);
        d[o + 7] = u;
        d[o + 8] = v;
        vertex++;
    }

    private static boolean invisible(float a) {
        return !(a > 0.004f);
    }

    // ---- shapes ----------------------------------------------------------------------------------

    /** Camera-facing square of half-size {@code size} at a world point, rotated by {@code rot} radians in the view plane. */
    public void sprite(RenderType type, boolean sorted, Vec3 p, float size, float rot, float r, float g, float b, float a) {
        if (invisible(a) || size <= 0.0f) return;
        float px = (float) (p.x - cam.x), py = (float) (p.y - cam.y), pz = (float) (p.z - cam.z);
        float c = Mth.cos(rot) * size, s = Mth.sin(rot) * size;
        float lx = left.x() * c + up.x() * s, ly = left.y() * c + up.y() * s, lz = left.z() * c + up.z() * s;
        float ux = up.x() * c - left.x() * s, uy = up.y() * c - left.y() * s, uz = up.z() * c - left.z() * s;
        startQuad(type, sorted, px * px + py * py + pz * pz);
        put(px + lx - ux, py + ly - uy, pz + lz - uz, r, g, b, a, 0.0f, 1.0f);
        put(px - lx - ux, py - ly - uy, pz - lz - uz, r, g, b, a, 1.0f, 1.0f);
        put(px - lx + ux, py - ly + uy, pz - lz + uz, r, g, b, a, 1.0f, 0.0f);
        put(px + lx + ux, py + ly + uy, pz + lz + uz, r, g, b, a, 0.0f, 0.0f);
    }

    /**
     * Camera-facing ribbon from {@code from} (V = v0) to {@code to} (V = v1), U across, half-widths {@code w0} / {@code w1}
     * and alphas {@code a0} / {@code a1} at each end: trails and shock fronts.
     */
    public void streak(RenderType type, boolean sorted, Vec3 from, Vec3 to, float w0, float w1, float v0, float v1,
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
        startQuad(type, sorted, mx * mx + my * my + mz * mz);
        put(ax - sx * w0, ay - sy * w0, az - sz * w0, r, g, b, a0, 0.0f, v0);
        put(ax + sx * w0, ay + sy * w0, az + sz * w0, r, g, b, a0, 1.0f, v0);
        put(bx + sx * w1, by + sy * w1, bz + sz * w1, r, g, b, a1, 1.0f, v1);
        put(bx - sx * w1, by - sy * w1, bz - sz * w1, r, g, b, a1, 0.0f, v1);
    }

    /** Horizontal annulus from {@code inner} to {@code outer} (ring texture: U across the band, V around). */
    public void ring(RenderType type, Vec3 c, float inner, float outer, int segments, float vRepeat, float vScroll,
                     float r, float g, float b, float a) {
        if (invisible(a) || outer <= 0.0f) return;
        float px = (float) (c.x - cam.x), py = (float) (c.y - cam.y), pz = (float) (c.z - cam.z);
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

    /** Horizontal square of half-size {@code size} (ground glow, scorch). */
    public void flat(RenderType type, boolean sorted, Vec3 c, float size, float rot, float r, float g, float b, float a) {
        if (invisible(a) || size <= 0.0f) return;
        float px = (float) (c.x - cam.x), py = (float) (c.y - cam.y), pz = (float) (c.z - cam.z);
        float co = Mth.cos(rot) * size, si = Mth.sin(rot) * size;
        startQuad(type, sorted, px * px + py * py + pz * pz);
        put(px - co + si, py, pz - si - co, r, g, b, a, 0.0f, 0.0f);
        put(px + co + si, py, pz + si - co, r, g, b, a, 1.0f, 0.0f);
        put(px + co - si, py, pz + si + co, r, g, b, a, 1.0f, 1.0f);
        put(px - co - si, py, pz - si + co, r, g, b, a, 0.0f, 1.0f);
    }

    /**
     * Sphere of latitude / longitude quads; the alpha fades where the surface faces the camera ({@code rim} 0 = flat,
     * 1 = only the silhouette glows): plasma shock shells.
     */
    public void sphere(RenderType type, Vec3 c, float radius, int stacks, int slices, float uvScroll, float rim,
                       float r, float g, float b, float a) {
        if (invisible(a) || radius <= 0.0f) return;
        float px = (float) (c.x - cam.x), py = (float) (c.y - cam.y), pz = (float) (c.z - cam.z);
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
