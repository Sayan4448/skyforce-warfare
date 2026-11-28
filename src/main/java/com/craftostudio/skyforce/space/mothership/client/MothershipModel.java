package com.craftostudio.skyforce.space.mothership.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFace;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import immersive_aircraft.util.Utils;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws the mothership bbmodel ({@code skyforce:mothership}, modeler-3d role, nose = +Z) HUGE: its real extent is
 * measured once from the cubes, then it is centred and scaled to the wanted width (68-100 blocks), whatever size it was
 * built at. Same transform chain as IA's {@code BBModelRenderer.renderObject} (faces through
 * {@link BBModelRenderer#renderFaces}), plus a few name conventions (case-insensitive):
 * <ul>
 * <li>parts whose name contains {@code glow, light, lamp, emissive, core, engine, window} are full bright;</li>
 * <li>bones whose name starts with {@code ring, spin, rotor} turn about their own vertical axis (alternate directions);</li>
 * <li>bones {@code lod0} / {@code lod1}: near / far detail, like IA.</li>
 * </ul>
 * {@link #model()} is null when the model is missing: callers draw a fallback (no crash).
 */
public final class MothershipModel {
    public static final ResourceLocation ID = new ResourceLocation(SkyForce.MOD_ID, "mothership");
    private static final String[] GLOWING = {"glow", "light", "lamp", "emissive", "core", "engine", "window"};
    private static final String[] SPINNING = {"ring", "spin", "rotor"};

    /** minX, minY, minZ, maxX, maxY, maxZ of the model at rest (model units = blocks before scaling). */
    private static final Map<BBModel, float[]> BOUNDS = new WeakHashMap<>();

    @Nullable
    public static BBModel model() {
        return BBModelLoader.MODELS.get(ID);
    }

    private static float[] bounds(BBModel model) {
        return BOUNDS.computeIfAbsent(model, MothershipModel::measure);
    }

    private static float[] measure(BBModel model) {
        float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        PoseStack pose = new PoseStack();
        for (BBObject object : model.root) measure(object, pose, b, true);
        if (b[0] > b[3]) return new float[]{-0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f}; // empty model
        return b;
    }

    private static void measure(BBObject object, PoseStack pose, float[] b, boolean near) {
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        pose.mulPose(Utils.fromXYZ(object.rotation));
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        if (object instanceof BBFaceContainer container) {
            Matrix4f m = pose.last().pose();
            Vector4f v = new Vector4f();
            for (BBFace face : container.getFaces()) {
                for (BBFace.BBVertex vertex : face.vertices) {
                    v.set(vertex.x, vertex.y, vertex.z, 1.0f);
                    m.transform(v);
                    b[0] = Math.min(b[0], v.x);
                    b[1] = Math.min(b[1], v.y);
                    b[2] = Math.min(b[2], v.z);
                    b[3] = Math.max(b[3], v.x);
                    b[4] = Math.max(b[4], v.y);
                    b[5] = Math.max(b[5], v.z);
                }
            }
        } else if (object instanceof BBBone bone && show(bone, near)) {
            for (BBObject child : bone.children) measure(child, pose, b, near);
        }
        pose.popPose();
    }

    /** Scale that makes this model {@code width} blocks wide (largest of its X and Z extents). */
    public static float scaleFor(BBModel model, float width) {
        float[] b = bounds(model);
        return width / Math.max(0.01f, Math.max(b[3] - b[0], b[5] - b[2]));
    }

    /** Distance from the ship's centre down to its hull bottom, for a ship of this width (fallback: 12 % of it). */
    public static float bottom(float width) {
        BBModel model = model();
        if (model == null) return width * 0.12f;
        float[] b = bounds(model);
        return ((b[1] + b[4]) * 0.5f - b[1]) * scaleFor(model, width);
    }

    /** Applies the centring and scaling: the model's box centre lands on the pose origin. */
    private static void place(BBModel model, PoseStack pose, float width) {
        float[] b = bounds(model);
        float s = scaleFor(model, width);
        pose.scale(s, s, s);
        pose.translate(-(b[0] + b[3]) * 0.5f, -(b[1] + b[4]) * 0.5f, -(b[2] + b[5]) * 0.5f);
    }

    // ---- world (entity render types, lightmap) -----------------------------------------------------

    /** Draws the model at the pose origin, {@code width} blocks wide, nose +Z. {@code time}: ticks, for spinning parts. */
    public static void renderWorld(BBModel model, PoseStack pose, MultiBufferSource buffers, int light, float width, float time, boolean near) {
        pose.pushPose();
        place(model, pose, width);
        for (BBObject object : model.root) renderWorld(object, pose, buffers, light, time, near, false);
        pose.popPose();
    }

    private static void renderWorld(BBObject object, PoseStack pose, MultiBufferSource buffers, int light, float time,
                                    boolean near, boolean glow) {
        boolean lit = glow || matches(object.name, GLOWING);
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        pose.mulPose(Utils.fromXYZ(object.rotation));
        spin(object, pose, time);
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        if (object instanceof BBFaceContainer container) {
            BBModelRenderer.renderFaces(container, pose, buffers, lit ? LightTexture.FULL_BRIGHT : light, 1.0f, 1.0f, 1.0f, 1.0f,
                    BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER);
        } else if (object instanceof BBBone bone && show(bone, near)) {
            for (BBObject child : bone.children) renderWorld(child, pose, buffers, light, time, near, lit);
        }
        pose.popPose();
    }

    // ---- cinematic space scene (flat CPU lighting, no lightmap) ---------------------------------------

    /** Same in a full-screen scene: cutout scene type, faces shaded by the sun direction (view space), glow parts unshaded. */
    public static void renderScene(BBModel model, PoseStack pose, MultiBufferSource buffers, float width, float time, Vector3f sunView) {
        pose.pushPose();
        place(model, pose, width);
        Vector3f n = new Vector3f();
        for (BBObject object : model.root) renderScene(object, pose, buffers, time, sunView, n, false);
        pose.popPose();
    }

    private static void renderScene(BBObject object, PoseStack pose, MultiBufferSource buffers, float time, Vector3f sunView,
                                    Vector3f n, boolean glow) {
        boolean lit = glow || matches(object.name, GLOWING);
        pose.pushPose();
        pose.translate(object.origin.x(), object.origin.y(), object.origin.z());
        pose.mulPose(Utils.fromXYZ(object.rotation));
        spin(object, pose, time);
        if (object instanceof BBBone) pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        if (object instanceof BBFaceContainer container) {
            Matrix4f m = pose.last().pose();
            Matrix3f normal = pose.last().normal();
            for (BBFace face : container.getFaces()) {
                VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.cutout(face.texture.location));
                BBFace.BBVertex first = face.vertices[0];
                n.set(first.nx, first.ny, first.nz);
                normal.transform(n);
                if (n.lengthSquared() > 1.0e-6f) n.normalize();
                float s = lit ? 1.0f : 0.22f + 0.78f * Math.max(0.0f, n.dot(sunView));
                for (BBFace.BBVertex v : face.vertices) {
                    vc.vertex(m, v.x, v.y, v.z).color(s, s, Math.min(1.0f, s * 1.04f), 1.0f).uv(v.u, v.v).endVertex();
                }
            }
        } else if (object instanceof BBBone bone && show(bone, true)) {
            for (BBObject child : bone.children) renderScene(child, pose, buffers, time, sunView, n, lit);
        }
        pose.popPose();
    }

    // ---- conventions ---------------------------------------------------------------------------

    private static void spin(BBObject object, PoseStack pose, float time) {
        if (!(object instanceof BBBone) || !matchesStart(object.name, SPINNING)) return;
        float dir = (object.name.hashCode() & 1) == 0 ? 1.0f : -1.0f;
        pose.mulPose(Axis.YP.rotationDegrees(dir * time * 1.5f));
    }

    private static boolean show(BBBone bone, boolean near) {
        return "lod0".equals(bone.name) ? near : "lod1".equals(bone.name) ? !near : bone.visibility;
    }

    private static boolean matches(@Nullable String name, String[] keys) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        for (String k : keys) {
            if (n.contains(k)) return true;
        }
        return false;
    }

    private static boolean matchesStart(@Nullable String name, String[] keys) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        for (String k : keys) {
            if (n.startsWith(k)) return true;
        }
        return false;
    }

    private MothershipModel() {}
}
