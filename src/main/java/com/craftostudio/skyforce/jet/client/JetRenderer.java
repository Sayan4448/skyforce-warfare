package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.jet.FauconEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.AircraftEntityRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler;
import immersive_aircraft.entity.AircraftEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Renders skyforce:faucon (assets/skyforce/objects/faucon.bbmodel). Part names follow V1-CONTRACT §4.
 * Every value read here is computed on each client by FauconEntity, so all players see the same animation.
 */
public class JetRenderer extends AircraftEntityRenderer<FauconEntity> {
    private static final ResourceLocation ID = new ResourceLocation(SkyForce.MOD_ID, "faucon");
    private static final float GEAR_TUCK = 0.2f;        // blocks the retracted gear moves up into the fuselage
    private static final float CANOPY_OPEN_DEG = 40.0f;

    private float tickDelta;  // AnimationConsumers get seconds, not the partial tick

    private final ModelPartRenderHandler<FauconEntity> model = new ModelPartRenderHandler<FauconEntity>()
            // Gear folds 90° about X when up: nose leg backward, main legs forward.
            .add("gear_front", (e, yaw, time, pose) -> retract(e, pose, 1.0f))
            .add("gear_left", (e, yaw, time, pose) -> retract(e, pose, -1.0f))
            .add("gear_right", (e, yaw, time, pose) -> retract(e, pose, -1.0f))
            .add("elevator_left", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevElevatorLeft, e.elevatorLeft))))
            .add("elevator_right", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevElevatorRight, e.elevatorRight))))
            .add("rudder", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(tickDelta, e.prevRudder, e.rudder))))
            // Hinge at the rear of the canopy: a negative X rotation lifts the front.
            .add("canopy", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(-CANOPY_OPEN_DEG * Mth.lerp(tickDelta, e.prevCanopy, e.canopy))))
            // Flame: flickers in length around its pivot, drawn full bright, only while the afterburner burns.
            .add("afterburner", (e, yaw, time, pose) -> {
                        float flicker = 0.9f + 0.12f * Mth.sin(time * 90.0f) + 0.06f * Mth.sin(time * 37.0f);
                        pose.scale(0.95f + 0.05f * flicker, 0.95f + 0.05f * flicker, flicker);
                    },
                    (bbModel, object, buffers, e, pose, light, time, handler) -> {
                        if (e.isAfterburnerActive()) {
                            BBModelRenderer.renderObjectInner(bbModel, object, pose, buffers, LightTexture.FULL_BRIGHT, time, e, null, 1.0f, 1.0f, 1.0f, 1.0f);
                        }
                    })
            // Nozzle glow brightens with engine power.
            .add("nozzle_glow", (bbModel, object, buffers, e, pose, light, time, handler) -> {
                float power = e.getEnginePower();
                if (power > 0.05f) {
                    float b = 0.55f + 0.45f * power;
                    BBModelRenderer.renderObjectInner(bbModel, object, pose, buffers, LightTexture.FULL_BRIGHT, time, e, null, b, b, b, 1.0f);
                }
            });

    public JetRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2.0f;
    }

    private void retract(FauconEntity e, PoseStack pose, float direction) {
        float up = 1.0f - Mth.lerp(tickDelta, e.prevGear, e.gear);
        pose.translate(0.0f, GEAR_TUCK * up, 0.0f);
        pose.mulPose(Axis.XP.rotationDegrees(90.0f * direction * up));
    }

    @Override
    public void renderLocal(FauconEntity entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);
    }

    @Override
    protected ModelPartRenderHandler<FauconEntity> getModel(AircraftEntity entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return ID;
    }

    @Override
    protected double getCullingBoundingBoxInflation() {
        return 4.0;  // wingtip trails and the flame extend past the bounding boxes
    }
}
