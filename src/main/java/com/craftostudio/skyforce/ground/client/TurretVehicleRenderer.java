package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.GroundScale;
import com.craftostudio.skyforce.ground.TurretVehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.InventoryVehicleRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Shared renderer of the turret vehicles: the {@code turret} group turns, and only one of the root groups
 * {@code track_0..3} is shown, changing with the distance driven. Subclasses hook their guns into {@link #model}.
 */
public abstract class TurretVehicleRenderer<T extends TurretVehicleEntity> extends InventoryVehicleRenderer<T> {
    private static final double TRACK_STEP = GroundScale.TANK * 0.25; // blocks driven per track frame (V2 0.25, x S)

    private final ResourceLocation id;
    private final double cullingInflation;
    protected float tickDelta; // AnimationConsumers get seconds, not the partial tick
    protected final ModelPartRenderHandler<T> model = new ModelPartRenderHandler<>();

    protected TurretVehicleRenderer(EntityRendererProvider.Context context, String modelName, float shadow, double cullingInflation) {
        super(context);
        this.id = new ResourceLocation(SkyForce.MOD_ID, modelName);
        this.cullingInflation = cullingInflation;
        shadowRadius = shadow;
        model.add("turret", (e, yaw, time, pose) -> pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(tickDelta, e.prevTurretYaw, e.turretYaw))));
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

    protected float elevation(T e) {
        return Mth.lerp(tickDelta, e.prevElevation, e.elevation);
    }

    protected float recoil(T e) {
        return Mth.lerp(tickDelta, e.prevRecoil, e.recoil);
    }

    private int trackFrame(T e) {
        return Math.floorMod((int) Math.floor(Mth.lerp(tickDelta, e.prevTravelled, e.travelled) / TRACK_STEP), 4);
    }

    @Override
    public void renderLocal(T entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);
    }

    @Override
    protected ModelPartRenderHandler<T> getModel(T entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return id;
    }

    @Override
    protected double getCullingBoundingBoxInflation() {
        return cullingInflation; // the barrels stick out of the hit boxes
    }
}
