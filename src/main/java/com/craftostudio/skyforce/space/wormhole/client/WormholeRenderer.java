package com.craftostudio.skyforce.space.wormhole.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.fx.client.LensFx;
import com.craftostudio.skyforce.registry.SkyEntities;
import com.craftostudio.skyforce.space.WormholeEntity;
import com.craftostudio.skyforce.space.blackhole.client.FxTextures;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * The wormhole, drawn as physics shows one: a sphere-like throat always facing the viewer (a dark core with the far
 * side's light swirling in it), a bright lensing rim and an outer glow, spinning. Original look, mod textures only.
 * Registered at normal priority ({@link Setup}): it replaces the architect's no-op placeholder.
 */
public class WormholeRenderer extends EntityRenderer<WormholeEntity> {
    public WormholeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(WormholeEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float t = e.animAge(partialTick);
        float open = WormholeEntity.openness(t);
        if (open > 0.01f) {
            float r = e.radius() * open;
            // V9: real bending of the scene behind the throat (no-op when unavailable)
            LensFx.add(e.getPosition(partialTick).add(0.0, e.getBbHeight() * 0.5, 0.0), r, 0.4f * open);
            pose.pushPose();
            pose.translate(0.0, e.getBbHeight() * 0.5, 0.0);
            pose.mulPose(entityRenderDispatcher.cameraOrientation());
            Matrix4f m = pose.last().pose();
            ResourceLocation swirl = FxTextures.has(FxTextures.PORTAL_VORTEX) ? FxTextures.PORTAL_VORTEX : FxTextures.BOMB_SWIRL;
            RenderType glow = BombRenderTypes.glow(swirl);
            quad(buffers.getBuffer(BombRenderTypes.glow(FxTextures.BOMB_GLOW)), m, r * 2.4f, 0.0f, 0.45f, 0.25f, 0.9f, 0.45f * open);
            quad(buffers.getBuffer(BombRenderTypes.smoke(FxTextures.BOMB_DISC)), m, r, 0.0f, 0.0f, 0.0f, 0.0f, 0.95f);
            quad(buffers.getBuffer(glow), m, r * 0.95f, t * 0.06f, 0.55f, 0.35f, 1.0f, 0.8f * open);
            quad(buffers.getBuffer(glow), m, r * 0.7f, -t * 0.11f, 0.3f, 0.9f, 0.6f, 0.6f * open);
            quad(buffers.getBuffer(BombRenderTypes.glow(FxTextures.LENSING_RING)), m, r * 1.15f, t * 0.02f, 0.85f, 0.7f, 1.0f, 0.9f * open);
            pose.popPose();
        }
        super.render(e, yaw, partialTick, pose, buffers, light);
    }

    /** Square of half-size {@code size} in the view plane, turned by {@code rot}; POSITION_COLOR_TEX. */
    private static void quad(VertexConsumer vc, Matrix4f m, float size, float rot, float r, float g, float b, float a) {
        float c = Mth.cos(rot) * size, s = Mth.sin(rot) * size;
        vc.vertex(m, -c + s, -s - c, 0.0f).color(r, g, b, a).uv(0.0f, 1.0f).endVertex();
        vc.vertex(m, c + s, s - c, 0.0f).color(r, g, b, a).uv(1.0f, 1.0f).endVertex();
        vc.vertex(m, c - s, s + c, 0.0f).color(r, g, b, a).uv(1.0f, 0.0f).endVertex();
        vc.vertex(m, -c - s, -s + c, 0.0f).color(r, g, b, a).uv(0.0f, 0.0f).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(WormholeEntity e) {
        return FxTextures.BOMB_SWIRL;
    }

    /** Normal priority: runs after the placeholder registered at HIGHEST and replaces it. */
    @Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(SkyEntities.WORMHOLE.get(), WormholeRenderer::new);
        }

        private Setup() {}
    }
}
