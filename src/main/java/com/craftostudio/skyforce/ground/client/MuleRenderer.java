package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.GroundScale;
import com.craftostudio.skyforce.ground.MuleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.InventoryVehicleRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** skyforce:mule model: front wheels steer (steer_fl / steer_fr), every wheel_* spins with the distance driven. */
public class MuleRenderer extends InventoryVehicleRenderer<MuleEntity> {
    private static final ResourceLocation ID = new ResourceLocation(SkyForce.MOD_ID, "mule");
    private static final float MAX_STEER = 30.0f;    // degrees
    private static final double WHEEL_RADIUS = GroundScale.JEEP * 0.4; // blocks (V1 0.4, x S)

    private float tickDelta; // AnimationConsumers get seconds, not the partial tick

    private final ModelPartRenderer.AnimationConsumer<MuleEntity> steer = (e, yaw, time, pose) ->
            pose.mulPose(Axis.YP.rotationDegrees(MAX_STEER * Mth.lerp(tickDelta, e.prevSteerVisual, e.steerVisual)));
    private final ModelPartRenderer.AnimationConsumer<MuleEntity> spin = (e, yaw, time, pose) ->
            pose.mulPose(Axis.XP.rotation((float) ((Mth.lerp(tickDelta, e.prevTravelled, e.travelled) / WHEEL_RADIUS) % (Math.PI * 2.0))));

    private final ModelPartRenderHandler<MuleEntity> model = new ModelPartRenderHandler<MuleEntity>()
            .add("steer_fl", steer)
            .add("steer_fr", steer)
            .add("wheel_fl", spin)
            .add("wheel_fr", spin)
            .add("wheel_rl", spin)
            .add("wheel_rr", spin);

    public MuleRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = GroundScale.JEEP * 1.4f;
    }

    @Override
    public void renderLocal(MuleEntity entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);
    }

    @Override
    protected ModelPartRenderHandler<MuleEntity> getModel(MuleEntity entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return ID;
    }
}
