package com.craftostudio.skyforce.aliens.client;

import com.craftostudio.skyforce.aliens.AlienEntity;
import com.craftostudio.skyforce.aliens.AlienTripodEntity;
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
 * Tripod walker: the {@code skyforce:alien_tripod} bbmodel (feet on the ground, fitted to 14 blocks tall), else a boxy
 * fallback. Gait is procedural from the distance walked: each leg steps a third of a cycle after the previous one.
 * <p>Bone contract for the model (all optional): {@code leg0..leg2} (hip pivot, swung fore/aft), {@code shin0..shin2}
 * (knee pivot, bent while the foot is lifted), {@code head} (neck pivot, turned toward the heat-ray aim).
 */
public class AlienTripodRenderer extends EntityRenderer<AlienTripodEntity> {
    private static final ResourceLocation MODEL = AlienDraw.id("alien_tripod");
    static final float HEIGHT = 14.0f;
    private static final float STRIDE = 7.0f, SWING = 22.0f * Mth.DEG_TO_RAD, KNEE = 35.0f * Mth.DEG_TO_RAD;
    private static final float HIP_Y = 11.0f, THIGH = 6.0f, SHIN = 6.5f, SPLAY = 40.0f, KNEE_REST = 45.0f;

    public AlienTripodRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 3.0f;
    }

    /** Leg {@code i}: [swing (rad), lift 0-1]. */
    static float[] gait(AlienTripodEntity e, float partialTick, int i) {
        float stride = Mth.lerp(partialTick, e.strideO, e.stride);
        float amp = Mth.clamp(Mth.lerp(partialTick, e.speedO, e.speed) / 0.12f, 0f, 1f);
        float f = Mth.frac(stride / STRIDE + i / 3.0f);
        float swing, lift;
        if (f < 2f / 3f) {
            swing = Mth.lerp(f * 1.5f, SWING, -SWING);
            lift = 0f;
        } else {
            float s = (f - 2f / 3f) * 3f;
            swing = Mth.lerp(s, -SWING, SWING);
            lift = Mth.sin(s * Mth.PI);
        }
        return new float[]{swing * amp, lift * amp};
    }

    @Override
    public void render(AlienTripodEntity e, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float yaw = Mth.rotLerp(partialTick, e.yRotO, e.getYRot());
        float stride = Mth.lerp(partialTick, e.strideO, e.stride);
        float amp = Mth.clamp(Mth.lerp(partialTick, e.speedO, e.speed) / 0.12f, 0f, 1f);
        float bob = 0.35f * amp * Math.abs(Mth.sin(stride / STRIDE * 3.0f * Mth.PI));
        float ray = e.rayPhase(partialTick);
        float headYaw = 0f;
        if (ray > 0f) {
            float want = AlienEntity.yawTo(e.getPosition(partialTick), e.aim());
            headYaw = Mth.clamp(Mth.wrapDegrees(want - yaw), -60f, 60f) * Mth.DEG_TO_RAD;
        }
        float[][] legs = {gait(e, partialTick, 0), gait(e, partialTick, 1), gait(e, partialTick, 2)};

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        if (e.deathTime > 0) { // topples over
            float d = Math.min(1f, (e.deathTime + partialTick) / 20f);
            pose.mulPose(Axis.ZP.rotationDegrees(d * 35f));
        }
        pose.translate(0, -bob, 0);
        BBModel model = AlienDraw.model(MODEL);
        if (model != null) {
            float hy = headYaw;
            AlienDraw.model(model, pose, buffers, light, AlienDraw.near(entityRenderDispatcher.distanceToSqr(e)), HEIGHT, true, (name, p) -> {
                int i = index(name, "leg");
                if (i >= 0) p.mulPose(Axis.XP.rotation(legs[i][0]));
                i = index(name, "shin");
                if (i >= 0) p.mulPose(Axis.XP.rotation(legs[i][1] * KNEE));
                if ("head".equals(name)) p.mulPose(Axis.YP.rotation(hy));
            });
        } else {
            fallback(pose, buffers.getBuffer(AlienDraw.SOLID), light, legs, headYaw);
        }
        pose.popPose();

        if (ray > 0f) drawRay(e, partialTick, ray, pose, buffers);
        super.render(e, entityYaw, partialTick, pose, buffers, light);
    }

    /** "leg2" -> 2 for prefix "leg"; -1 when the name is not prefix + 0..2. */
    private static int index(String name, String prefix) {
        if (name == null || name.length() != prefix.length() + 1 || !name.startsWith(prefix)) return -1;
        int i = name.charAt(prefix.length()) - '0';
        return i >= 0 && i <= 2 ? i : -1;
    }

    /** Boxy walker: hood, cowl, heat-ray emitter, three jointed legs. */
    private static void fallback(PoseStack pose, VertexConsumer vc, int light, float[][] legs, float headYaw) {
        float hr = 0.42f, hg = 0.40f, hb = 0.37f;
        AlienDraw.column(vc, pose, 2.6f, HIP_Y, HIP_Y + 1.6f, hr, hg, hb, light);
        AlienDraw.column(vc, pose, 1.9f, HIP_Y + 1.6f, HIP_Y + 2.5f, hr * 1.1f, hg * 1.1f, hb * 1.1f, light);
        AlienDraw.column(vc, pose, 1.0f, HIP_Y - 0.7f, HIP_Y, 0.28f, 0.27f, 0.25f, light);
        pose.pushPose();
        pose.translate(0, HIP_Y + 1.0f, 0);
        pose.mulPose(Axis.YP.rotation(headYaw));
        AlienDraw.box(vc, pose, -0.7f, -0.6f, 1.2f, 0.7f, 0.6f, 3.0f, 0.30f, 0.29f, 0.27f, light); // emitter housing
        AlienDraw.box(vc, pose, -0.35f, -0.35f, 3.0f, 0.35f, 0.35f, 3.3f, 1.0f, 0.55f, 0.2f, LightTexture.FULL_BRIGHT);
        pose.popPose();
        for (int i = 0; i < 3; i++) {
            float angle = 60f + i * 120f; // one leg behind, two in front
            pose.pushPose();
            pose.translate(Mth.sin(angle * Mth.DEG_TO_RAD) * 1.6f, HIP_Y, Mth.cos(angle * Mth.DEG_TO_RAD) * 1.6f);
            pose.mulPose(Axis.XP.rotation(legs[i][0]));
            pose.mulPose(Axis.YP.rotationDegrees(angle));
            pose.mulPose(Axis.XP.rotationDegrees(-SPLAY));
            AlienDraw.column(vc, pose, 0.32f, -THIGH, 0.3f, 0.33f, 0.32f, 0.30f, light);
            pose.translate(0, -THIGH, 0);
            AlienDraw.column(vc, pose, 0.45f, -0.45f, 0.45f, 0.25f, 0.24f, 0.22f, light); // knee
            pose.mulPose(Axis.XP.rotationDegrees(KNEE_REST + legs[i][1] * KNEE * Mth.RAD_TO_DEG));
            AlienDraw.column(vc, pose, 0.26f, -SHIN, 0f, 0.36f, 0.35f, 0.32f, light);
            AlienDraw.box(vc, pose, -0.6f, -SHIN - 0.3f, -0.6f, 0.6f, -SHIN + 0.1f, 0.6f, 0.22f, 0.21f, 0.2f, light); // foot pad
            pose.popPose();
        }
    }

    /** Charging: a growing hot glow at the emitter; firing: a white-hot core in an orange sheath to the aim point. */
    private void drawRay(AlienTripodEntity e, float partialTick, float ray, PoseStack pose, MultiBufferSource buffers) {
        Vec3 origin = e.getPosition(partialTick);
        Vec3 head = e.head(partialTick).subtract(origin);
        Camera camera = entityRenderDispatcher.camera;
        Vec3 cam = camera.getPosition().subtract(origin);
        Vector3f[] axes = GuidedDraw.axes(camera);
        VertexConsumer vc = buffers.getBuffer(AlienDraw.glow());
        Matrix4f m = pose.last().pose();
        float flicker = 0.85f + 0.15f * Mth.sin((e.tickCount + partialTick) * 2.7f);
        if (ray < 1f) {
            float s = 0.4f + ray * 1.6f;
            GuidedDraw.billboard(vc, m, (float) head.x, (float) head.y, (float) head.z, s * 1.8f, axes, 1f, 0.45f, 0.1f, 0.5f * ray);
            GuidedDraw.billboard(vc, m, (float) head.x, (float) head.y, (float) head.z, s, axes, 1f, 0.9f, 0.7f, ray * flicker);
            return;
        }
        Vec3 aim = e.aim().subtract(origin);
        AlienDraw.beam(vc, m, head, aim, cam, 1.2f * flicker, 1f, 0.4f, 0.08f, 0.55f);
        AlienDraw.beam(vc, m, head, aim, cam, 0.35f, 1f, 0.95f, 0.8f, 0.95f);
        GuidedDraw.billboard(vc, m, (float) head.x, (float) head.y, (float) head.z, 2.2f, axes, 1f, 0.8f, 0.5f, 0.9f);
        GuidedDraw.billboard(vc, m, (float) aim.x, (float) aim.y, (float) aim.z, 3.0f * flicker, axes, 1f, 0.55f, 0.15f, 0.8f);
    }

    @Override
    public ResourceLocation getTextureLocation(AlienTripodEntity entity) {
        return new ResourceLocation("minecraft", "textures/block/white_concrete.png");
    }
}
