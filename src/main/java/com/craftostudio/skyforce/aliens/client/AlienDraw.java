package com.craftostudio.skyforce.aliens.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.guided.client.GuidedDraw;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBAnimation;
import immersive_aircraft.resources.bbmodel.BBAnimator;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import immersive_aircraft.util.Utils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Drawing helpers of the aliens: bbmodels walked with a per-bone hook (procedural animation of named bones), fitted to a
 * height in blocks; plain shaded boxes for the fallback models (cubic style, vanilla texture tinted); additive beams.
 */
final class AlienDraw {
    /** Bone hook: extra transform at the bone pivot, in the parent frame (before the bone's own rotation). */
    interface BoneHook {
        void apply(String name, PoseStack pose);
    }

    static final RenderType SOLID = RenderType.entitySolid(new ResourceLocation("minecraft", "textures/block/white_concrete.png"));
    private static final Map<BBModel, float[]> BOUNDS = new WeakHashMap<>();
    private static final double LOD_DISTANCE_SQR = 32.0 * 32.0;

    static ResourceLocation id(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, name);
    }

    @Nullable
    static BBModel model(ResourceLocation id) {
        return BBModelLoader.MODELS.get(id);
    }

    static boolean near(double distanceSq) {
        return distanceSq < LOD_DISTANCE_SQR;
    }

    /** min x, y, z, max x, y, z of every face (bone rotations ignored), cached per model instance. */
    static float[] bounds(BBModel model) {
        return BOUNDS.computeIfAbsent(model, m -> {
            float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (BBObject o : m.objects.values()) {
                if (!(o instanceof BBFaceContainer c)) continue;
                for (BBFace f : c.getFaces()) {
                    for (BBFace.BBVertex v : f.vertices) {
                        b[0] = Math.min(b[0], o.origin.x() + v.x);
                        b[1] = Math.min(b[1], o.origin.y() + v.y);
                        b[2] = Math.min(b[2], o.origin.z() + v.z);
                        b[3] = Math.max(b[3], o.origin.x() + v.x);
                        b[4] = Math.max(b[4], o.origin.y() + v.y);
                        b[5] = Math.max(b[5], o.origin.z() + v.z);
                    }
                }
            }
            if (b[0] > b[3]) return new float[]{-0.5f, 0f, -0.5f, 0.5f, 1f, 0.5f};
            return b;
        });
    }

    /** Draws the model with its feet (min y) on the pose origin, centred in x/z, scaled to {@code size} along {@code axisY ? y : x}. */
    static void model(BBModel model, PoseStack pose, MultiBufferSource buffers, int light, boolean near, float size, boolean axisY,
                      @Nullable BoneHook hook) {
        float[] b = bounds(model);
        float extent = Math.max(0.05f, axisY ? b[4] - b[1] : b[3] - b[0]);
        float k = size / extent;
        pose.pushPose();
        pose.scale(k, k, k);
        pose.translate(-(b[0] + b[3]) * 0.5f, -b[1], -(b[2] + b[5]) * 0.5f);
        for (BBObject object : model.root) renderObject(model, object, pose, buffers, light, near, hook);
        pose.popPose();
    }

    /** Mirrors BBModelRenderer.renderObject (time 0, first animation) without an entity, plus the bone hook. */
    private static void renderObject(BBModel model, BBObject object, PoseStack pose, MultiBufferSource buffers, int light,
                                     boolean near, @Nullable BoneHook hook) {
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        if (!model.animations.isEmpty()) {
            BBAnimation animation = model.animations.get(0);
            if (animation.hasAnimator(object.uuid)) {
                Vector3f position = animation.sample(object.uuid, BBAnimator.Channel.POSITION, 0.0f);
                position.mul(1.0f / 16.0f);
                pose.translate(position.x(), position.y(), position.z());
                Vector3f rotation = animation.sample(object.uuid, BBAnimator.Channel.ROTATION, 0.0f);
                rotation.mul(1.0f / 180.0f * (float) Math.PI);
                pose.mulPose(Utils.fromXYZ(rotation));
                Vector3f scale = animation.sample(object.uuid, BBAnimator.Channel.SCALE, 0.0f);
                pose.scale(scale.x(), scale.y(), scale.z());
            }
        }
        if (hook != null && object instanceof BBBone) hook.apply(object.name, pose);
        pose.mulPose(Utils.fromXYZ(object.rotation));
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());

        if (object instanceof BBFaceContainer cube) {
            BBModelRenderer.renderFaces(cube, pose, buffers, light, 1.0f, 1.0f, 1.0f, 1.0f, BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER);
        } else if (object instanceof BBBone bone) {
            boolean show = "lod0".equals(bone.name) ? near : "lod1".equals(bone.name) ? !near : bone.visibility;
            if (show) for (BBObject child : bone.children) renderObject(model, child, pose, buffers, light, near, hook);
        }
        pose.popPose();
    }

    // ---- boxes -----------------------------------------------------------------------------------

    /** A shaded box (entity solid, per-face normals) from (x0, y0, z0) to (x1, y1, z1) of the pose. */
    static void box(VertexConsumer vc, PoseStack pose, float x0, float y0, float z0, float x1, float y1, float z1,
                    float r, float g, float b, int light) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        quad(vc, m, n, light, r, g, b, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(vc, m, n, light, r * 0.5f, g * 0.5f, b * 0.5f, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, m, n, light, r * 0.8f, g * 0.8f, b * 0.8f, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(vc, m, n, light, r * 0.8f, g * 0.8f, b * 0.8f, 0, 0, 1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1);
        quad(vc, m, n, light, r * 0.65f, g * 0.65f, b * 0.65f, -1, 0, 0, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0);
        quad(vc, m, n, light, r * 0.65f, g * 0.65f, b * 0.65f, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    /** Box centred on x/z, from y0 to y1. */
    static void column(VertexConsumer vc, PoseStack pose, float half, float y0, float y1, float r, float g, float b, int light) {
        box(vc, pose, -half, y0, -half, half, y1, half, r, g, b, light);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, int light, float r, float g, float b,
                             float nx, float ny, float nz, float... p) {
        float[][] uv = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (int i = 0; i < 4; i++) {
            vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(r, g, b, 1.0f).uv(uv[i][0], uv[i][1])
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }

    // ---- glows -----------------------------------------------------------------------------------

    static RenderType glow() {
        return GuidedDraw.glow();
    }

    /** Camera-facing additive beam from {@code a} to {@code b} (pose-local), {@code camera} in the same frame. */
    static void beam(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 camera, float width, float r, float g, float bl, float alpha) {
        Vec3 side = b.subtract(a).cross(a.add(b).scale(0.5).subtract(camera));
        double len = side.length();
        if (len < 1.0e-6) return;
        side = side.scale(width / len);
        glowVertex(vc, m, a.add(side), r, g, bl, alpha, 0f, 0f);
        glowVertex(vc, m, a.subtract(side), r, g, bl, alpha, 0f, 1f);
        glowVertex(vc, m, b.subtract(side), r, g, bl, alpha, 1f, 1f);
        glowVertex(vc, m, b.add(side), r, g, bl, alpha, 1f, 0f);
    }

    private static void glowVertex(VertexConsumer vc, Matrix4f m, Vec3 p, float r, float g, float b, float a, float u, float v) {
        // u stays on the texture's middle row: the glow texture is a soft dot, its centre line is the brightest
        vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(r, g, b, Math.max(0f, Math.min(1f, a))).uv(0.5f, v).endVertex();
    }

    private AlienDraw() {}
}
