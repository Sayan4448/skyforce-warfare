package com.craftostudio.skyforce.weapon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiFunction;

/** Renders a projectile with an IA bbmodel (nose = +Z), pointed along its flight direction. */
public class BBProjectileRenderer<T extends Entity> extends EntityRenderer<T> {
    private final ResourceLocation modelId;
    private final BiFunction<T, Float, Vec3> direction;
    private final float spinPerTick;

    public BBProjectileRenderer(EntityRendererProvider.Context ctx, ResourceLocation modelId, BiFunction<T, Float, Vec3> direction, float spinPerTick) {
        super(ctx);
        this.modelId = modelId;
        this.direction = direction;
        this.spinPerTick = spinPerTick;
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BBModel model = BBModelLoader.MODELS.get(modelId);
        Vec3 d = direction.apply(entity, partialTick);
        if (model != null && d != null) {
            pose.pushPose();
            pose.translate(0.0, entity.getBbHeight() * 0.5, 0.0);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.asin(Math.max(-1.0, Math.min(1.0, d.y)))));
            if (spinPerTick != 0.0f) pose.mulPose(Axis.ZP.rotationDegrees((entity.tickCount + partialTick) * spinPerTick));
            // shortcut: entity = null, so the model must not use lod0/lod1 groups (IA reads them from a VehicleEntity).
            BBModelRenderer.<VehicleEntity>renderModel(model, pose, buffers, light, 0.0f, null, null, 1.0f, 1.0f, 1.0f, 1.0f);
            pose.popPose();
        }
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return modelId; // unused: the bbmodel carries its own textures
    }
}
