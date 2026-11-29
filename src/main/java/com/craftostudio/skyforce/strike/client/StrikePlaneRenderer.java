package com.craftostudio.skyforce.strike.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.strike.StrikePlaneEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import immersive_aircraft.util.Utils;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import java.util.Set;

/**
 * Draws the airstrike heavy bomber with its Blockbench model ({@code skyforce:heavy_bomber}, the Corbeau until that one
 * is loaded) scaled up {@link #SCALE} times, the way IA draws its planes (yaw, pitch, roll about the model origin),
 * without needing an IA vehicle: landing gear hidden, canopy glass translucent, afterburner flame and nozzle glow full
 * bright. Bones named {@code bay_door*} swing open about their own origin (Z axis) with the synced bomb bay state:
 * "left" in the name turns one way, any other the other way.
 */
public class StrikePlaneRenderer extends EntityRenderer<StrikePlaneEntity> {
    private static final ResourceLocation BOMBER = new ResourceLocation(SkyForce.MOD_ID, "heavy_bomber");
    private static final ResourceLocation FALLBACK = new ResourceLocation(SkyForce.MOD_ID, "corbeau");
    public static final float SCALE = 3.0f;
    private static final float BAY_ANGLE = 80f;
    private static final Set<String> HIDDEN = Set.of("gear", "gear_front", "gear_left", "gear_right");
    private static final Set<String> GLOWING = Set.of("afterburner", "nozzle_glow");
    private static final float GLASS_ALPHA = 0.45f;

    public StrikePlaneRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0f;
    }

    @Override
    public boolean shouldRender(StrikePlaneEntity entity, Frustum frustum, double x, double y, double z) {
        if (!entity.shouldRender(x, y, z)) return false;
        AABB box = entity.getBoundingBoxForCulling().inflate(12.0 * SCALE); // wings and tail reach past the small box
        return frustum.isVisible(box);
    }

    @Override
    public void render(StrikePlaneEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BBModel model = BBModelLoader.MODELS.get(BOMBER);
        if (model == null) model = BBModelLoader.MODELS.get(FALLBACK);
        if (model != null) {
            float bay = entity.getBay(partialTick) * BAY_ANGLE;
            pose.pushPose();
            // rotLerp: no full turn when the heading crosses +-180 between two ticks
            pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
            pose.mulPose(Axis.XP.rotationDegrees(entity.getViewXRot(partialTick)));
            pose.mulPose(Axis.ZP.rotationDegrees(entity.getRoll(partialTick)));
            pose.scale(SCALE, SCALE, SCALE);
            for (BBObject object : model.root) renderObject(object, pose, buffers, light, false, false, bay);
            pose.popPose();
        }
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    /** IA's BBModelRenderer.renderObject transform chain, without its vehicle-only hooks. */
    private static void renderObject(BBObject object, PoseStack pose, MultiBufferSource buffers, int light, boolean glass, boolean glow,
                                     float bay) {
        if (object.name != null && HIDDEN.contains(object.name)) return;
        boolean isGlass = glass || (object.name != null && object.name.startsWith("glass"));
        boolean isGlow = glow || (object.name != null && GLOWING.contains(object.name));
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        pose.mulPose(Utils.fromXYZ(object.rotation));
        if (bay > 0f && object instanceof BBBone && object.name != null && object.name.startsWith("bay_door")) {
            pose.mulPose(Axis.ZP.rotationDegrees(object.name.contains("left") ? bay : -bay));
        }
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        if (object instanceof BBFaceContainer container) {
            int l = isGlow ? LightTexture.FULL_BRIGHT : light;
            if (isGlass) {
                BBModelRenderer.renderFaces(container, pose, buffers, l, 1f, 1f, 1f, GLASS_ALPHA, StrikePlaneRenderer::glassBuffer);
            } else {
                BBModelRenderer.renderFaces(container, pose, buffers, l, 1f, 1f, 1f, 1f, BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER);
            }
        } else if (object instanceof BBBone bone && bone.visibility) {
            for (BBObject child : bone.children) renderObject(child, pose, buffers, light, isGlass, isGlow, bay);
        }
        pose.popPose();
    }

    private static VertexConsumer glassBuffer(MultiBufferSource source, BBFaceContainer container, BBFace face) {
        return source.getBuffer(RenderType.entityTranslucent(face.texture.location));
    }

    @Override
    public ResourceLocation getTextureLocation(StrikePlaneEntity entity) {
        return new ResourceLocation("invalid");
    }
}
