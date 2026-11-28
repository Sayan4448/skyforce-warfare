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

    // Afterburner cone. The "flame" mesh runs 26.6 px from the group pivot (the nozzle) to the tip, 6.8 px across;
    // it is scaled around that pivot, so it shortens toward the nozzle.
    private static final float FLAME_MODEL_LENGTH = 26.6f / 16.0f;  // blocks at scale 1
    private static final float FLAME_MIN_LENGTH = 1.1f;   // blocks at the weakest afterburner (engine at 50 %)
    private static final float FLAME_MAX_LENGTH = 1.45f;  // blocks at full thrust; the flicker adds or takes up to 9 %
    private static final float FLAME_MIN_WIDTH = 0.9f;    // times the model's diameter
    private static final float FLAME_MAX_WIDTH = 1.1f;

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
            // Flame: 1.0-1.6 blocks, longer and wider with thrust, flickering around its pivot, drawn full bright,
            // only while the afterburner burns.
            .add("afterburner", (e, yaw, time, pose) -> {
                        float thrust = flameThrust(e);
                        float flicker = flicker(e, time);
                        float width = Mth.lerp(thrust, FLAME_MIN_WIDTH, FLAME_MAX_WIDTH) * (1.0f + 0.5f * (flicker - 1.0f));
                        pose.scale(width, width, flameLength(thrust) * flicker / FLAME_MODEL_LENGTH);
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

    /** 0 at the weakest afterburner (engine at 50 %), 1 at full power. Afterburner thrust grows with power². */
    static float flameThrust(FauconEntity e) {
        float power = e.getEnginePower();
        return Mth.clamp((power * power - 0.25f) / 0.75f, 0.0f, 1.0f);
    }

    /** Cone length in blocks, before the flicker. */
    static float flameLength(float thrust) {
        return Mth.lerp(thrust, FLAME_MIN_LENGTH, FLAME_MAX_LENGTH);
    }

    /**
     * 1 ± 9 %: three incommensurate sines (3.7, 6.5 and 10.7 Hz), so the cone pulses by a few % per frame at 60 fps
     * instead of jumping. Phase-shifted per jet. {@code time} is in seconds and wraps every 1200 s; the arguments stay
     * far below the range where Mth.sin's table index overflows.
     */
    private static float flicker(FauconEntity e, float time) {
        float t = time + (e.getId() & 63) * 0.71f;
        return 1.0f + 0.045f * Mth.sin(t * 23.0f) + 0.03f * Mth.sin(t * 41.0f + 1.3f) + 0.015f * Mth.sin(t * 67.0f + 2.1f);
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
