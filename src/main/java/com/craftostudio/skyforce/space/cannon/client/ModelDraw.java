package com.craftostudio.skyforce.space.cannon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import immersive_aircraft.util.Utils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws the giant V5 bbmodels (skyforce:meteor_rock, skyforce:jupiter_station) both in the world and in the space
 * scenes, with the same transform chain as IA's BBModelRenderer (lod0 near / lod1 far groups too) but flat CPU shading
 * per face ({@link Shade}): a meteor can glow red-hot on its leading faces and the station can be lit by the scene's sun,
 * with no entity and no lightmap. Opaque, depth-written (cinema cutout render type, nearest filter: crisp pixel art).
 * <p>The model size is measured once ({@link #bounds}) so a model of any size is scaled to the wanted size; a missing
 * model returns null from {@link #model} and callers draw {@link #box} cubes instead.
 */
public final class ModelDraw {
    /** RGBA of one face from its normal (in the pose's frame, i.e. after the camera rotation for world drawing). */
    @FunctionalInterface
    public interface Shade {
        void apply(float nx, float ny, float nz, float[] rgba);
    }

    /** Axis-aligned extents of a model in model units (cube rotations ignored: an estimate for sizing). */
    public static final class Bounds {
        public final float minX, minY, minZ, maxX, maxY, maxZ;

        Bounds(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        /** Largest side (at least 1/16). */
        public float size() {
            return Math.max(1.0f / 16.0f, Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)));
        }

        public float centerX() {
            return (minX + maxX) * 0.5f;
        }

        public float centerY() {
            return (minY + maxY) * 0.5f;
        }

        public float centerZ() {
            return (minZ + maxZ) * 0.5f;
        }
    }

    private static final Map<BBModel, Bounds> BOUNDS = new WeakHashMap<>();
    private static final Vector3f TMP = new Vector3f();
    private static final float[] RGBA = new float[4];

    public static ResourceLocation id(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, name);
    }

    /** The loaded model, or null when it is missing (callers then draw a fallback). */
    @Nullable
    public static BBModel model(String name) {
        return BBModelLoader.MODELS.get(id(name));
    }

    public static Bounds bounds(BBModel model) {
        return BOUNDS.computeIfAbsent(model, m -> {
            float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (BBObject o : m.root) measure(o, b);
            if (b[0] > b[3]) return new Bounds(-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f);
            return new Bounds(b[0], b[1], b[2], b[3], b[4], b[5]);
        });
    }

    private static void measure(BBObject object, float[] b) {
        if (object instanceof BBFaceContainer container) {
            float ox = object instanceof BBBone ? 0.0f : object.origin.x(), oy = object instanceof BBBone ? 0.0f : object.origin.y(),
                    oz = object instanceof BBBone ? 0.0f : object.origin.z();
            for (BBFace face : container.getFaces()) {
                for (BBFace.BBVertex v : face.vertices) {
                    b[0] = Math.min(b[0], ox + v.x);
                    b[1] = Math.min(b[1], oy + v.y);
                    b[2] = Math.min(b[2], oz + v.z);
                    b[3] = Math.max(b[3], ox + v.x);
                    b[4] = Math.max(b[4], oy + v.y);
                    b[5] = Math.max(b[5], oz + v.z);
                }
            }
        } else if (object instanceof BBBone bone && !"lod1".equals(bone.name)) {
            for (BBObject child : bone.children) measure(child, b);
        }
    }

    /** Draws the whole model at the pose origin (scale and centre it first); {@code near}: lod0, else lod1. */
    public static void render(BBModel model, PoseStack pose, MultiBufferSource buffers, boolean near, Shade shade) {
        for (BBObject object : model.root) renderObject(object, pose, buffers, near, shade);
    }

    private static void renderObject(BBObject object, PoseStack pose, MultiBufferSource buffers, boolean near, Shade shade) {
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        pose.mulPose(Utils.fromXYZ(object.rotation));
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        if (object instanceof BBFaceContainer container) {
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            for (BBFace face : container.getFaces()) {
                if (face.texture == null) continue;
                VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.cutout(face.texture.location));
                BBFace.BBVertex first = face.vertices[0];
                TMP.set(first.nx, first.ny, first.nz);
                n.transform(TMP);
                shade.apply(TMP.x, TMP.y, TMP.z, RGBA);
                for (BBFace.BBVertex v : face.vertices) {
                    vc.vertex(m, v.x, v.y, v.z).color(c(RGBA[0]), c(RGBA[1]), c(RGBA[2]), c(RGBA[3])).uv(v.u, v.v).endVertex();
                }
            }
        } else if (object instanceof BBBone bone) {
            boolean show = "lod0".equals(bone.name) ? near : "lod1".equals(bone.name) ? !near : bone.visibility;
            if (show) for (BBObject child : bone.children) renderObject(child, pose, buffers, near, shade);
        }
        pose.popPose();
    }

    /**
     * An axis-aligned cube from (x0, y0, z0) to (x1, y1, z1) in the pose's frame, each face shaded by its normal; the
     * texture is mapped once per face ({@code uvScale} repeats). Fallback geometry for missing models, scene rocks.
     */
    public static void box(VertexConsumer vc, PoseStack.Pose p, float x0, float y0, float z0, float x1, float y1, float z1,
                           float uvScale, Shade shade) {
        Matrix4f m = p.pose();
        Matrix3f n = p.normal();
        float u = uvScale;
        face(vc, m, n, shade, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, u);
        face(vc, m, n, shade, 0, 0, 1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, u);
        face(vc, m, n, shade, -1, 0, 0, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, u);
        face(vc, m, n, shade, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, u);
        face(vc, m, n, shade, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u);
        face(vc, m, n, shade, 0, -1, 0, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u);
    }

    private static void face(VertexConsumer vc, Matrix4f m, Matrix3f n, Shade shade, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float uv) {
        TMP.set(nx, ny, nz);
        n.transform(TMP);
        shade.apply(TMP.x, TMP.y, TMP.z, RGBA);
        float r = c(RGBA[0]), g = c(RGBA[1]), b = c(RGBA[2]), a = c(RGBA[3]);
        vc.vertex(m, ax, ay, az).color(r, g, b, a).uv(0.0f, uv).endVertex();
        vc.vertex(m, bx, by, bz).color(r, g, b, a).uv(0.0f, 0.0f).endVertex();
        vc.vertex(m, cx, cy, cz).color(r, g, b, a).uv(uv, 0.0f).endVertex();
        vc.vertex(m, dx, dy, dz).color(r, g, b, a).uv(uv, uv).endVertex();
    }

    private static float c(float v) {
        return Mth.clamp(v, 0.0f, 1.0f);
    }

    private ModelDraw() {}
}
