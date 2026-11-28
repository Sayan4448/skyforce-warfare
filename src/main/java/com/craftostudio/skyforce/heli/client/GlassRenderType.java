package com.craftostudio.skyforce.heli.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/**
 * Canopy glass: vanilla entity_translucent (same shader, blending, no culling, lightmap, overlay) but colour writes only.
 * entity_translucent writes depth, so anything drawn after the glass and behind it (crew rendered later, a remote pilot
 * who arrives or relogs) would fail the depth test and vanish through the canopy. The glass still depth-tests against
 * what is already drawn, and its quads are sorted back to front on upload. Only a subclass can reach the protected
 * render-state shards; this class is never instantiated.
 */
final class GlassRenderType extends RenderType {
    private static final Function<ResourceLocation, RenderType> GLASS = Util.memoize(texture -> create(
            "skyforce_frelon_glass", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 256, true, true,
            CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new TextureStateShard(texture, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setLightmapState(LIGHTMAP)
                    .setOverlayState(OVERLAY)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(true)));

    static RenderType glass(ResourceLocation texture) {
        return GLASS.apply(texture);
    }

    private GlassRenderType(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize,
                            boolean affectsCrumbling, boolean sortOnUpload, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setup, clear);
    }
}
