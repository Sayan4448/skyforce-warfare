package com.craftostudio.skyforce.heli.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

import java.util.Arrays;
import java.util.Objects;

/**
 * Holds back the canopy glass of one Frelon during its model pass. The model writes its glass faces here (vertices
 * already transformed by the pose, so nothing else needs storing); {@link #replay} then draws them after the rest of
 * the helicopter, slot weapons included, through {@link GlassRenderType}. Translucent faces drawn in outliner order
 * would otherwise hide every part listed after them. Render thread only; one recorder per renderer, emptied per entity.
 */
final class GlassRecorder implements VertexConsumer {
    private static final int FLOATS = 8;  // x y z u v nx ny nz
    private static final int INTS = 3;    // ARGB, overlay, light

    private float[] floats = new float[FLOATS * 64];
    private int[] ints = new int[INTS * 64];
    private ResourceLocation[] textures = new ResourceLocation[64];
    private int count;

    // Vertex being written
    private ResourceLocation texture;
    private float x, y, z, u, v, nx, ny, nz;
    private int color = -1, overlay, light;
    private boolean colorSet;
    private boolean hasDefaultColor;
    private int defaultColor;

    /** Next faces use this texture. */
    GlassRecorder begin(ResourceLocation texture) {
        this.texture = texture;
        return this;
    }

    void clear() {
        count = 0;
        Arrays.fill(textures, null);
    }

    /** Draws the recorded glass and empties the recorder. */
    void replay(MultiBufferSource source) {
        ResourceLocation bound = null;
        VertexConsumer out = null;
        for (int i = 0; i < count; i++) {
            if (out == null || !Objects.equals(textures[i], bound)) {
                bound = textures[i];
                out = source.getBuffer(GlassRenderType.glass(bound));
            }
            int f = i * FLOATS;
            int n = i * INTS;
            int argb = ints[n];
            out.vertex(floats[f], floats[f + 1], floats[f + 2])
                    .color(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, argb >>> 24)
                    .uv(floats[f + 3], floats[f + 4])
                    .overlayCoords(ints[n + 1])
                    .uv2(ints[n + 2])
                    .normal(floats[f + 5], floats[f + 6], floats[f + 7]);
            out.endVertex();
        }
        clear();
    }

    @Override
    public VertexConsumer vertex(double x, double y, double z) {
        this.x = (float) x;
        this.y = (float) y;
        this.z = (float) z;
        return this;
    }

    @Override
    public VertexConsumer color(int r, int g, int b, int a) {
        color = (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
        colorSet = true;
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        this.u = u;
        this.v = v;
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        overlay = u & 0xFFFF | v << 16;
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        light = u & 0xFFFF | v << 16;
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        nx = x;
        ny = y;
        nz = z;
        return this;
    }

    @Override
    public void endVertex() {
        if (count == textures.length) {
            int size = count * 2;
            floats = Arrays.copyOf(floats, size * FLOATS);
            ints = Arrays.copyOf(ints, size * INTS);
            textures = Arrays.copyOf(textures, size);
        }
        int f = count * FLOATS;
        floats[f] = x;
        floats[f + 1] = y;
        floats[f + 2] = z;
        floats[f + 3] = u;
        floats[f + 4] = v;
        floats[f + 5] = nx;
        floats[f + 6] = ny;
        floats[f + 7] = nz;
        int n = count * INTS;
        ints[n] = hasDefaultColor && !colorSet ? defaultColor : color;
        ints[n + 1] = overlay;
        ints[n + 2] = light;
        textures[count] = texture;
        count++;
        colorSet = false;
    }

    @Override
    public void defaultColor(int r, int g, int b, int a) {
        defaultColor = (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | b & 0xFF;
        hasDefaultColor = true;
    }

    @Override
    public void unsetDefaultColor() {
        hasDefaultColor = false;
    }
}
