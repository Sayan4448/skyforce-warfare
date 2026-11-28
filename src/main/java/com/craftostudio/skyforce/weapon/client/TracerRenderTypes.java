package com.craftostudio.skyforce.weapon.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;

/**
 * Untextured, unlit (full bright), double-sided, no depth write render types for gun tracers (vertex format: position,
 * colour). Depth tested, so terrain and hulls still hide them. Item-entity target: composited like translucent entities
 * with Fabulous graphics, plain main target otherwise.
 */
public final class TracerRenderTypes extends RenderType {
    /** Additive (src * alpha + dst): the glow around the round. */
    public static final RenderType GLOW = create("skyforce_tracer_glow", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 4096, false, false, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(ITEM_ENTITY_TARGET)
                    .createCompositeState(false));

    /** Alpha blended: the streak and the hot core, which keep their colour against a bright sky. */
    public static final RenderType CORE = create("skyforce_tracer_core", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 4096, false, false, CompositeState.builder()
                    .setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(ITEM_ENTITY_TARGET)
                    .createCompositeState(false));

    private TracerRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                              boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
