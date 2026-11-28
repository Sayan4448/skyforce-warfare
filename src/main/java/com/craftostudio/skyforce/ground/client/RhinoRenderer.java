package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.InventoryVehicleRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** skyforce:rhino model: turret / barrel / mg hooks, recoil, and one of track_0..3 shown by distance driven. */
public class RhinoRenderer extends InventoryVehicleRenderer<RhinoEntity> {
    private static final ResourceLocation ID = new ResourceLocation(SkyForce.MOD_ID, "rhino");
    private static final double TRACK_STEP = 0.25; // blocks driven per track frame
    private static final float RECOIL = 0.4f;      // barrel travel in blocks

    private float tickDelta; // AnimationConsumers get seconds, not the partial tick
    private final ModelPartRenderHandler<RhinoEntity> model = new ModelPartRenderHandler<RhinoEntity>()
            .add("turret", (e, yaw, time, pose) -> pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(tickDelta, e.prevTurretYaw, e.turretYaw))))
            .add("barrel", (e, yaw, time, pose) -> {
                pose.mulPose(Axis.XP.rotationDegrees(-elevation(e)));
                pose.translate(0.0f, 0.0f, -RECOIL * Mth.lerp(tickDelta, e.prevRecoil, e.recoil));
            })
            .add("mg", (e, yaw, time, pose) -> pose.mulPose(Axis.XP.rotationDegrees(-elevation(e))));

    public RhinoRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 2.0f;
        for (int i = 0; i < 4; i++) {
            int frame = i;
            model.add("track_" + i, (m, object, source, e, pose, light, time, handler) -> {
                if (trackFrame(e) == frame) {
                    float h = e.getHealth(); // same damage tint as the rest of the model
                    BBModelRenderer.renderObjectInner(m, object, pose, source, light, time, e, handler,
                            h * 0.6f + 0.4f, h * 0.4f + 0.6f, h * 0.4f + 0.6f, 1.0f);
                }
            });
        }
    }

    private float elevation(RhinoEntity e) {
        return Mth.lerp(tickDelta, e.prevElevation, e.elevation);
    }

    private int trackFrame(RhinoEntity e) {
        return Math.floorMod((int) Math.floor(Mth.lerp(tickDelta, e.prevTravelled, e.travelled) / TRACK_STEP), 4);
    }

    @Override
    public void renderLocal(RhinoEntity entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);
    }

    @Override
    protected ModelPartRenderHandler<RhinoEntity> getModel(RhinoEntity entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return ID;
    }

    @Override
    protected double getCullingBoundingBoxInflation() {
        return 3.0; // the barrel sticks out of the hit boxes
    }
}
