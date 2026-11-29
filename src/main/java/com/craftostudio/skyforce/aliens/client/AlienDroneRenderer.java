package com.craftostudio.skyforce.aliens.client;

import com.craftostudio.skyforce.aliens.AlienDroneEntity;
import com.craftostudio.skyforce.guided.client.GuidedDraw;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Drone saucer: the {@code skyforce:alien_drone} bbmodel (fitted to 2.4 blocks wide), else a boxy saucer; it spins,
 * tilts into its turn, glows green underneath, and draws its plasma bolt for a few ticks after each shot.
 */
public class AlienDroneRenderer extends EntityRenderer<AlienDroneEntity> {
    private static final ResourceLocation MODEL = AlienDraw.id("alien_drone");
    private static final float WIDTH = 2.4f;

    public AlienDroneRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0.6f;
    }

    @Override
    public void render(AlienDroneEntity e, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float time = e.tickCount + partialTick;
        pose.pushPose();
        float seed = e.getId() * 1.7f;
        pose.translate(0, 0.1f + Mth.sin(time * 0.15f + seed) * 0.08f + Mth.sin(time * 0.41f + seed) * 0.03f, 0);
        pose.mulPose(Axis.XP.rotationDegrees(Mth.sin(time * 0.11f + seed) * 4f)); // lazy hover wobble
        pose.mulPose(Axis.ZP.rotationDegrees(Mth.cos(time * 0.13f + seed) * 4f));
        if (e.deathTime > 0) pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, (e.deathTime + partialTick) / 20f) * 70f));
        pose.mulPose(Axis.YP.rotationDegrees(time * 9f));
        BBModel model = AlienDraw.model(MODEL);
        if (model != null) {
            AlienDraw.model(model, pose, buffers, light, AlienDraw.near(entityRenderDispatcher.distanceToSqr(e)), WIDTH, false, null);
        } else {
            VertexConsumer vc = buffers.getBuffer(AlienDraw.SOLID);
            AlienDraw.column(vc, pose, 1.2f, 0.1f, 0.35f, 0.55f, 0.58f, 0.62f, light); // rim disc
            AlienDraw.column(vc, pose, 0.8f, 0.35f, 0.6f, 0.62f, 0.65f, 0.7f, light);
            AlienDraw.column(vc, pose, 0.4f, 0.6f, 0.95f, 0.45f, 1.0f, 0.55f, LightTexture.FULL_BRIGHT); // canopy
            AlienDraw.column(vc, pose, 0.5f, -0.05f, 0.1f, 0.3f, 0.9f, 0.4f, LightTexture.FULL_BRIGHT); // drive
            for (int i = 0; i < 4; i++) { // rim lights
                pose.pushPose();
                pose.mulPose(Axis.YP.rotationDegrees(i * 90f));
                AlienDraw.box(vc, pose, -0.12f, 0.15f, 1.15f, 0.12f, 0.3f, 1.3f, 0.5f, 1.0f, 0.6f, LightTexture.FULL_BRIGHT);
                pose.popPose();
            }
        }
        pose.popPose();

        Camera camera = entityRenderDispatcher.camera;
        Vector3f[] axes = GuidedDraw.axes(camera);
        VertexConsumer glow = buffers.getBuffer(AlienDraw.glow());
        Matrix4f m = pose.last().pose();
        GuidedDraw.billboard(glow, m, 0f, 0f, 0f, 0.9f, axes, 0.35f, 1f, 0.45f, 0.45f);
        float shot = e.shotAge(partialTick);
        if (shot >= 0f && shot < AlienDroneEntity.BOLT_TICKS) {
            Vec3 origin = e.getPosition(partialTick);
            Vec3 aim = e.aim().subtract(origin);
            float a = 1f - shot / AlienDroneEntity.BOLT_TICKS;
            Vec3 cam = camera.getPosition().subtract(origin);
            AlienDraw.beam(glow, m, new Vec3(0, -0.2, 0), aim, cam, 0.35f, 0.35f, 1f, 0.45f, a * 0.7f);
            AlienDraw.beam(glow, m, new Vec3(0, -0.2, 0), aim, cam, 0.1f, 0.85f, 1f, 0.85f, a);
            GuidedDraw.billboard(glow, m, (float) aim.x, (float) aim.y, (float) aim.z, 1.2f * a, axes, 0.4f, 1f, 0.5f, a);
        }
        super.render(e, entityYaw, partialTick, pose, buffers, light);
    }

    @Override
    public boolean shouldRender(AlienDroneEntity e, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return super.shouldRender(e, frustum, x, y, z) || (e.shotAge(0f) >= 0f && e.shotAge(0f) < AlienDroneEntity.BOLT_TICKS);
    }

    @Override
    public ResourceLocation getTextureLocation(AlienDroneEntity entity) {
        return new ResourceLocation("minecraft", "textures/block/white_concrete.png");
    }
}
