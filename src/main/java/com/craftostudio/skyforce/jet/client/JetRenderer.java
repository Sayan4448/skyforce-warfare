package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.jet.JetEntity;
import com.craftostudio.skyforce.jet.JetType;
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
 * One renderer for every skyforce jet: model {@code skyforce:<type id>} (assets/skyforce/objects/&lt;id&gt;.bbmodel).
 * Part names follow V1-CONTRACT §4 / V2-CONTRACT §4: body, canopy, gear_front/left/right, elevator_left/right,
 * rudder or rudder_left/rudder_right for twin fins (optional, each pivoted on its own hinge), afterburner (optional,
 * root group), nozzle_glow (root group). A group missing from a model is simply
 * never hooked; a missing model draws nothing. Every value read here is computed on each client by JetEntity,
 * so all players see the same animation.
 */
public class JetRenderer extends AircraftEntityRenderer<JetEntity> {
    private static final float GEAR_TUCK = 0.2f;        // blocks the retracted gear moves up into the fuselage
    private static final float CANOPY_OPEN_DEG = 40.0f;

    // Afterburner cone. The Faucon's "flame" mesh runs 26.6 px from the group pivot (the nozzle) to the tip, 6.8 px
    // across (JetType.flameModelLength); it is scaled around that pivot, so it shortens toward the nozzle.
    private static final float FLAME_MIN_LENGTH = 1.1f;   // blocks at the weakest afterburner (engine at 50 %)
    private static final float FLAME_MAX_LENGTH = 1.45f;  // blocks at full thrust; the flicker adds or takes up to 9 %
    private static final float FLAME_MIN_WIDTH = 0.9f;    // times the model's diameter
    private static final float FLAME_MAX_WIDTH = 1.1f;

    private final ResourceLocation modelId;
    private float tickDelta;  // AnimationConsumers get seconds, not the partial tick

    private final ModelPartRenderHandler<JetEntity> model = new ModelPartRenderHandler<JetEntity>()
            // Gear folds 90° about X when up: nose leg backward, main legs forward.
            .add("gear_front", (e, yaw, time, pose) -> retract(e, pose, 1.0f))
            .add("gear_left", (e, yaw, time, pose) -> retract(e, pose, -1.0f))
            .add("gear_right", (e, yaw, time, pose) -> retract(e, pose, -1.0f))
            .add("elevator_left", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevElevatorLeft, e.elevatorLeft))))
            .add("elevator_right", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevElevatorRight, e.elevatorRight))))
            // Single fin: "rudder". Twin fins (Gerfaut, Marteau): "rudder_left" / "rudder_right", each pivoted on its own
            // fin hinge. IA rotates each group about its own pivot, so one centreline group holding both rudders would
            // swing them in an arc around x = 0 instead of hinging them on their fins.
            .add("rudder", (e, yaw, time, pose) -> rudder(e, pose))
            .add("rudder_left", (e, yaw, time, pose) -> rudder(e, pose))
            .add("rudder_right", (e, yaw, time, pose) -> rudder(e, pose))
            // Hinge at the rear of the canopy: a negative X rotation lifts the front.
            .add("canopy", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(-CANOPY_OPEN_DEG * Mth.lerp(tickDelta, e.prevCanopy, e.canopy))))
            // Flame: 1.0-1.6 blocks, longer and wider with thrust, flickering around its pivot, drawn full bright,
            // only while the afterburner burns. Several flames in one group (twin engines): no X scaling, it would
            // pull them toward the pivot.
            .add("afterburner", (e, yaw, time, pose) -> {
                        float thrust = flameThrust(e);
                        float flicker = flicker(e, time);
                        float width = Mth.lerp(thrust, FLAME_MIN_WIDTH, FLAME_MAX_WIDTH) * (1.0f + 0.5f * (flicker - 1.0f));
                        JetType t = e.getJetType();
                        pose.scale(t.multiFlame ? 1.0f : width, width, flameLength(thrust) * flicker / t.flameModelLength);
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

    public JetRenderer(EntityRendererProvider.Context context, JetType type) {
        super(context);
        this.modelId = new ResourceLocation(SkyForce.MOD_ID, type.id);
        shadowRadius = type.shadowRadius;
    }

    /** 0 at the weakest afterburner (engine at 50 %), 1 at full power. Afterburner thrust grows with power². */
    static float flameThrust(JetEntity e) {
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
    private static float flicker(JetEntity e, float time) {
        float t = time + (e.getId() & 63) * 0.71f;
        return 1.0f + 0.045f * Mth.sin(t * 23.0f) + 0.03f * Mth.sin(t * 41.0f + 1.3f) + 0.015f * Mth.sin(t * 67.0f + 2.1f);
    }

    private void rudder(JetEntity e, PoseStack pose) {
        pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(tickDelta, e.prevRudder, e.rudder)));
    }

    private void retract(JetEntity e, PoseStack pose, float direction) {
        float up = 1.0f - Mth.lerp(tickDelta, e.prevGear, e.gear);
        pose.translate(0.0f, GEAR_TUCK * up, 0.0f);
        pose.mulPose(Axis.XP.rotationDegrees(90.0f * direction * up));
    }

    @Override
    public void renderLocal(JetEntity entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);
    }

    @Override
    protected ModelPartRenderHandler<JetEntity> getModel(AircraftEntity entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return modelId;
    }

    @Override
    protected double getCullingBoundingBoxInflation() {
        return 4.0;  // wingtip trails and the flame extend past the bounding boxes
    }
}
