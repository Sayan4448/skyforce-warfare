package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.weapon.client.BBProjectileRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Drawing helpers of the guided weapons: bbmodels fitted to a length in blocks (whatever unit size the model was built
 * at; a missing model falls back, then draws nothing), additive glow billboards and camera-facing trail ribbons.
 * Glows use the bombs' additive render type (no depth write, no fog).
 */
public final class GuidedDraw {
    public static final ResourceLocation FALLBACK_MODEL = id("missile_projectile");
    private static final ResourceLocation TRAIL_TEXTURE = new ResourceLocation(SkyForce.MOD_ID, "textures/effect/space/warhead_trail.png");
    private static final Map<BBModel, float[]> BOUNDS = new WeakHashMap<>();
    @Nullable private static Boolean trailTexture;

    public static ResourceLocation id(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, name);
    }

    /** The model, else the fallback, else null (nothing to draw). */
    @Nullable
    public static BBModel model(ResourceLocation id, ResourceLocation fallback) {
        BBModel m = BBModelLoader.MODELS.get(id);
        return m != null ? m : BBModelLoader.MODELS.get(fallback);
    }

    /** min x, y, z then max x, y, z of every face of the model (bone rotations ignored), cached per model instance. */
    private static float[] bounds(BBModel model) {
        return BOUNDS.computeIfAbsent(model, m -> {
            float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (BBObject o : m.objects.values()) {
                if (!(o instanceof BBFaceContainer c)) continue;
                for (BBFace f : c.getFaces()) {
                    for (BBFace.BBVertex v : f.vertices) {
                        float x = o.origin.x() + v.x, y = o.origin.y() + v.y, z = o.origin.z() + v.z;
                        b[0] = Math.min(b[0], x);
                        b[1] = Math.min(b[1], y);
                        b[2] = Math.min(b[2], z);
                        b[3] = Math.max(b[3], x);
                        b[4] = Math.max(b[4], y);
                        b[5] = Math.max(b[5], z);
                    }
                }
            }
            if (b[0] > b[3]) return new float[]{-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f};
            return b;
        });
    }

    /**
     * Draws the model centred on the pose origin, nose (+Z) as it is, scaled so its length along Z is {@code length}
     * blocks. {@code near} picks the lod0 group (else lod1).
     */
    public static void model(BBModel model, PoseStack pose, MultiBufferSource buffers, int light, boolean near, float length) {
        float[] b = bounds(model);
        float modelLength = Math.max(0.05f, b[5] - b[2]);
        float k = length / modelLength;
        pose.pushPose();
        pose.scale(k, k, k);
        pose.translate(-(b[0] + b[3]) * 0.5f, -(b[1] + b[4]) * 0.5f, -(b[2] + b[5]) * 0.5f);
        BBProjectileRenderer.renderModel(model, pose, buffers, light, near);
        pose.popPose();
    }

    /** Turns the pose so +Z points along {@code dir} (same convention as BBProjectileRenderer). */
    public static void face(PoseStack pose, Vec3 dir) {
        double len = dir.length();
        if (len < 1.0e-6) return;
        Vec3 d = dir.scale(1.0 / len);
        pose.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
        pose.mulPose(Axis.XP.rotation((float) -Math.asin(Mth.clamp(d.y, -1.0, 1.0))));
    }

    // ---- glows ---------------------------------------------------------------------------------

    public static RenderType glow() {
        return BombRenderTypes.glow(BombRenderTypes.GLOW);
    }

    public static RenderType flame() {
        return BombRenderTypes.glow(BombRenderTypes.FLAME);
    }

    /** Ribbon type: the textures module's warhead_trail when the pack has it, else the soft glow. */
    public static RenderType trail() {
        return BombRenderTypes.glow(trailTexture() ? TRAIL_TEXTURE : BombRenderTypes.GLOW);
    }

    private static boolean trailTexture() {
        if (trailTexture == null) {
            trailTexture = Minecraft.getInstance().getResourceManager().getResource(TRAIL_TEXTURE).isPresent();
        }
        return trailTexture;
    }

    /** Camera left and up vectors (world space) for billboards. */
    public static Vector3f[] axes(Camera camera) {
        return new Vector3f[]{new Vector3f(camera.getLeftVector()), new Vector3f(camera.getUpVector())};
    }

    /** A camera-facing quad of half-size {@code size} centred on (x, y, z) of the pose. */
    public static void billboard(VertexConsumer vc, Matrix4f pose, float x, float y, float z, float size, Vector3f[] axes,
                                 float r, float g, float b, float a) {
        Vector3f left = axes[0], up = axes[1];
        float lx = left.x * size, ly = left.y * size, lz = left.z * size;
        float ux = up.x * size, uy = up.y * size, uz = up.z * size;
        vertex(vc, pose, x + lx + ux, y + ly + uy, z + lz + uz, r, g, b, a, 0.0f, 0.0f);
        vertex(vc, pose, x + lx - ux, y + ly - uy, z + lz - uz, r, g, b, a, 0.0f, 1.0f);
        vertex(vc, pose, x - lx - ux, y - ly - uy, z - lz - uz, r, g, b, a, 1.0f, 1.0f);
        vertex(vc, pose, x - lx + ux, y - ly + uy, z - lz + uz, r, g, b, a, 1.0f, 0.0f);
    }

    /**
     * A camera-facing ribbon through {@code points} (pose-local, head first), {@code camera} = the camera in the same
     * frame. Width and colour go from head to tail; alpha fades to 0 at the tail.
     */
    public static void ribbon(VertexConsumer vc, Matrix4f pose, List<Vec3> points, Vec3 camera, float headWidth, float tailWidth,
                              float[] headColour, float[] tailColour, float alpha) {
        int n = points.size();
        if (n < 2) return;
        boolean textured = trailTexture();
        float[] sx = new float[n], sy = new float[n], sz = new float[n];
        for (int i = 0; i < n; i++) {
            Vec3 p = points.get(i);
            Vec3 tangent = points.get(Math.min(n - 1, i + 1)).subtract(points.get(Math.max(0, i - 1)));
            Vec3 side = tangent.cross(p.subtract(camera));
            double len = side.length();
            float k = i / (float) (n - 1);
            float w = Mth.lerp(k, headWidth, tailWidth);
            if (len < 1.0e-6) side = Vec3.ZERO;
            else side = side.scale(w / len);
            sx[i] = (float) side.x;
            sy[i] = (float) side.y;
            sz[i] = (float) side.z;
        }
        for (int i = 0; i < n - 1; i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            float ka = i / (float) (n - 1), kb = (i + 1) / (float) (n - 1);
            float ua = textured ? ka : 0.5f, ub = textured ? kb : 0.5f;
            float[] ca = mix(headColour, tailColour, ka), cb = mix(headColour, tailColour, kb);
            float aa = alpha * (1.0f - ka) * (1.0f - ka), ab = alpha * (1.0f - kb) * (1.0f - kb);
            vertex(vc, pose, (float) a.x + sx[i], (float) a.y + sy[i], (float) a.z + sz[i], ca[0], ca[1], ca[2], aa, ua, 0.0f);
            vertex(vc, pose, (float) a.x - sx[i], (float) a.y - sy[i], (float) a.z - sz[i], ca[0], ca[1], ca[2], aa, ua, 1.0f);
            vertex(vc, pose, (float) b.x - sx[i + 1], (float) b.y - sy[i + 1], (float) b.z - sz[i + 1], cb[0], cb[1], cb[2], ab, ub, 1.0f);
            vertex(vc, pose, (float) b.x + sx[i + 1], (float) b.y + sy[i + 1], (float) b.z + sz[i + 1], cb[0], cb[1], cb[2], ab, ub, 0.0f);
        }
    }

    private static float[] mix(float[] a, float[] b, float k) {
        return new float[]{Mth.lerp(k, a[0], b[0]), Mth.lerp(k, a[1], b[1]), Mth.lerp(k, a[2], b[2])};
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, float x, float y, float z, float r, float g, float b, float a,
                               float u, float v) {
        vc.vertex(pose, x, y, z).color(r, g, b, Mth.clamp(a, 0.0f, 1.0f)).uv(u, v).endVertex();
    }

    private GuidedDraw() {}
}
