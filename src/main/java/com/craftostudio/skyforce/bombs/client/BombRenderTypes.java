package com.craftostudio.skyforce.bombs.client;

import com.craftostudio.skyforce.SkyForce;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Function;

/**
 * Render types of the bomb effects. Both are double-sided, depth-tested against the world but never write depth, use
 * the textures' alpha with linear filtering, and have no fog (the clouds of a far bomb stay visible).
 * <ul>
 * <li>{@link #glow}: additive (src·alpha + dst): fire, flashes, energy;</li>
 * <li>{@link #smoke}: alpha blended: smoke, dust, steam, the black hole.</li>
 * </ul>
 * Vertex format: position, colour, uv.
 */
public final class BombRenderTypes extends RenderType {
    public static final ResourceLocation PUFF = tex("puff"), GLOW = tex("glow"), FLAME = tex("flame"), RING = tex("ring"),
            SWIRL = tex("swirl"), DISC = tex("disc"), SPARK = tex("spark"), SHELL = tex("shell");

    private static final Function<ResourceLocation, RenderType> GLOW_TYPE = Util.memoize(texture -> create(
            "skyforce_bomb_glow", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 16384, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(LIGHTNING_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    private static final Function<ResourceLocation, RenderType> SMOKE_TYPE = Util.memoize(texture -> create(
            "skyforce_bomb_smoke", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 16384, false, false,
            CompositeState.builder()
                    .setShaderState(POSITION_COLOR_TEX_SHADER)
                    .setTextureState(new TextureStateShard(texture, true, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setWriteMaskState(COLOR_WRITE)
                    .createCompositeState(false)));

    private static ResourceLocation tex(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, "textures/effect/bombs/" + name + ".png");
    }

    public static RenderType glow(ResourceLocation texture) {
        return GLOW_TYPE.apply(texture);
    }

    public static RenderType smoke(ResourceLocation texture) {
        return SMOKE_TYPE.apply(texture);
    }

    private BombRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                            boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }
}
