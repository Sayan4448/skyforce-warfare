package com.craftostudio.skyforce.weapon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/**
 * Untextured, unlit (full bright), double-sided, no depth write render type for gun tracers (vertex format: position,
 * colour). Depth tested, so terrain and hulls still hide them. Item-entity target: composited like translucent entities
 * with Fabulous graphics, plain main target otherwise.
 * <p>
 * One type for the whole tracer, so consecutive rounds share one batch: MultiBufferSource.BufferSource flushes the
 * previous non-fixed type every time another one is asked for, and two types per round meant two draw calls per round.
 * Premultiplied alpha blending (src + dst * (1 - src alpha)) does both looks in one pass: colour premultiplied with alpha
 * 1/255 is additive (the glow), colour premultiplied with its alpha is ordinary alpha blending (streak and core).
 */
public final class TracerRenderTypes extends RenderType {
    private static final TransparencyStateShard PREMULTIPLIED_TRANSPARENCY = new TransparencyStateShard(
            "skyforce_premultiplied_transparency", () -> {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }, () -> {
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    });

    /** Glow, streak and hot core; vertex colours premultiplied (see {@link TracerRenderer}). */
    public static final RenderType TRACER = create("skyforce_tracer", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 8192, false, false, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(PREMULTIPLIED_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(ITEM_ENTITY_TARGET)
                    .createCompositeState(false));

    private TracerRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                              boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
