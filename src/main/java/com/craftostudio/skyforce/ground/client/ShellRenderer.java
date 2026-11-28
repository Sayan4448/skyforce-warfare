package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.ShellEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.entity.VehicleEntity;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

/** skyforce:shell_projectile model (nose +Z) pointed along the flight direction. */
public class ShellRenderer extends EntityRenderer<ShellEntity> {
    private static final ResourceLocation MODEL = new ResourceLocation(SkyForce.MOD_ID, "shell_projectile");

    public ShellRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(@NotNull ShellEntity entity, float yaw, float tickDelta, @NotNull PoseStack pose, @NotNull MultiBufferSource buffers, int light) {
        BBModel model = BBModelLoader.MODELS.get(MODEL);
        if (model != null) {
            Vec3 v = entity.getDeltaMovement();
            pose.pushPose();
            pose.translate(0.0f, entity.getBbHeight() * 0.5f, 0.0f);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(v.x, v.z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.atan2(v.y, v.horizontalDistance())));
            // shortcut: renderModel wants a vehicle; null is safe while the model has no lod0/lod1 group
            BBModelRenderer.<VehicleEntity>renderModel(model, pose, buffers, light, 0.0f, null, null, 1.0f, 1.0f, 1.0f, 1.0f);
            pose.popPose();
        }
        super.render(entity, yaw, tickDelta, pose, buffers, light);
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull ShellEntity entity) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
