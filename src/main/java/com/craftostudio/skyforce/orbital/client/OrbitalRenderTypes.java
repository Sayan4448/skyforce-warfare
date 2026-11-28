package com.craftostudio.skyforce.orbital.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/** Additive, full-bright, double-sided, no depth write: glowing energy that never hides what is behind it. */
public final class OrbitalRenderTypes extends RenderType {
    private static final Function<ResourceLocation, RenderType> GLOW = Util.memoize(texture -> create(
            "skyforce_orbital_glow", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 8192, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false)) // nearest filter: crisp pixel art
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)                 // src * alpha + dst
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    /** Vertex format: position, colour, uv. */
    public static RenderType glow(ResourceLocation texture) {
        return GLOW.apply(texture);
    }

    private OrbitalRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                               boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
