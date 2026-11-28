package com.craftostudio.skyforce.cinema.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/**
 * Render types of the full-screen cinematic scenes (vertex format position, colour, uv; no lighting, no fog: colours are
 * shaded on the CPU). Drawn on the main target after the level, with the scene's own projection.
 */
public final class CinemaRenderTypes extends RenderType {
    /** Opaque, depth tested and written, smooth (linear) texture: planets. */
    private static final Function<ResourceLocation, RenderType> SOLID = Util.memoize(texture -> create(
            "skyforce_scene_solid", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 65536, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .createCompositeState(false)));

    /** Same with a crisp (nearest) texture and transparent pixels cut out: pixel-art models (the satellite). */
    private static final Function<ResourceLocation, RenderType> CUTOUT = Util.memoize(texture -> create(
            "skyforce_scene_cutout", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 8192, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_DEPTH_WRITE)
                    .createCompositeState(false)));

    /** Opaque, no depth at all: the star backdrop drawn first, covering the whole screen. */
    private static final Function<ResourceLocation, RenderType> BACKDROP = Util.memoize(texture -> create(
            "skyforce_scene_backdrop", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 16384, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(NO_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(NO_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    /** Additive glow, depth tested, never written: energy, atmospheres, beams. */
    private static final Function<ResourceLocation, RenderType> GLOW = Util.memoize(texture -> create(
            "skyforce_scene_glow", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 16384, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    public static RenderType solid(ResourceLocation texture) {
        return SOLID.apply(texture);
    }

    public static RenderType cutout(ResourceLocation texture) {
        return CUTOUT.apply(texture);
    }

    public static RenderType backdrop(ResourceLocation texture) {
        return BACKDROP.apply(texture);
    }

    public static RenderType glow(ResourceLocation texture) {
        return GLOW.apply(texture);
    }

    private CinemaRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                              boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
