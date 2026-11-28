package com.craftostudio.skyforce.heli.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.heli.FrelonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.AircraftEntityRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Frelon renderer, model {@code skyforce:frelon} (assets/skyforce/objects/frelon.bbmodel). Hooks (V3-CONTRACT §7):
 * {@code rotor} spins about Y at its pivot, {@code tail_rotor} spins about X at its pivot (both from the rotor speed
 * every client derives the same way), and every element or group whose name starts with {@code glass} is drawn
 * translucent with no culling (the canopy is seen from inside too). The glass is held back during the model pass and
 * drawn last, after the slot weapons, without writing depth ({@link GlassRenderType}): the cockpit, the weapons and
 * the crew stay visible through it whatever the outliner order and whenever the riders are rendered.
 * {@code body}, {@code cockpit}, {@code skids} and {@code chin_gun} render as modelled (the chin gun fires along the
 * nose, so it is not animated). A missing group is never hooked; a missing model draws nothing.
 */
public class FrelonRenderer extends AircraftEntityRenderer<FrelonEntity> {
    private static final ResourceLocation MODEL_ID = new ResourceLocation(SkyForce.MOD_ID, "frelon");
    private static final String GLASS_PREFIX = "glass";

    private float tickDelta;    // AnimationConsumers get seconds, not the partial tick
    private int glassDepth;     // > 0 while a glass group's children render (render thread only)
    private BBModel hookedModel; // model instance whose glass groups are hooked (a resource reload makes a new one)
    private final GlassRecorder glass = new GlassRecorder();

    private final ModelPartRenderHandler<FrelonEntity> model = new ModelPartRenderHandler<FrelonEntity>()
            .add("rotor", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.YP.rotationDegrees(-Mth.lerp(tickDelta, e.prevRotorAngle, e.rotorAngle))))
            .add("tail_rotor", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevTailRotorAngle, e.tailRotorAngle))))
            .vertexConsumerProvider(this::buffer);

    public FrelonRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2.0f;
    }

    private static boolean isGlass(String name) {
        return name != null && name.startsWith(GLASS_PREFIX);
    }

    /** Glass is recorded for the late translucent pass; everything else uses IA's default (cutout). */
    private VertexConsumer buffer(MultiBufferSource source, BBFaceContainer container, BBFace face) {
        if (glassDepth > 0 || isGlass(container.getName())) {
            return glass.begin(face.texture.location);
        }
        return BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER.getBuffer(source, container, face);
    }

    /**
     * Glass groups can sit at any depth, and IA only indexes top-level groups by name: walk the tree once per model
     * instance and give each glass group a render consumer that draws its children through the translucent buffer.
     */
    private void hookGlassGroups(BBModel bbModel) {
        hookedModel = bbModel;
        for (BBObject object : bbModel.root) {
            hookGlassGroups(object);
        }
    }

    private void hookGlassGroups(BBObject object) {
        if (!(object instanceof BBBone bone)) {
            return;
        }
        if (isGlass(bone.name) && !model.getObjects().containsKey(bone.name)) {
            model.add(bone.name, (bbModel, obj, buffers, e, pose, light, time, handler) -> {
                // Same health tint as IA's default pass (render consumers are not given it).
                float health = e.getHealth();
                float r = health * 0.6f + 0.4f;
                float gb = health * 0.4f + 0.6f;
                glassDepth++;
                try {
                    BBModelRenderer.renderObjectInner(bbModel, obj, pose, buffers, light, time, e, handler, r, gb, gb, 1.0f);
                } finally {
                    glassDepth--;
                }
            });
        }
        for (BBObject child : bone.children) {
            hookGlassGroups(child);
        }
    }

    @Override
    public void renderLocal(FrelonEntity entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek,
                            MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        BBModel bbModel = BBModelLoader.MODELS.get(MODEL_ID);
        if (bbModel != null && bbModel != hookedModel) {
            hookGlassGroups(bbModel);
        }
        glass.clear();
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);  // model + weapons
        glass.replay(vertexConsumerProvider);  // translucent last
    }

    @Override
    protected ModelPartRenderHandler<FrelonEntity> getModel(AircraftEntity entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return MODEL_ID;
    }

    @Override
    protected double getCullingBoundingBoxInflation() {
        return 5.0;  // the rotor disc (~10 blocks across) reaches past the hit boxes
    }
}
