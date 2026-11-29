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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Tripod walker: the {@code skyforce:alien_tripod} bbmodel (feet on the ground, fitted to 14 blocks tall), else a boxy
 * fallback. The feet are planted on real blocks by the entity ({@link AlienTripodEntity#foot}); each leg is bent with a
 * 2-bone IK (hip, knee) to reach its foot, and the body dips a little while a leg is lifted.
 * <p>Bone contract for the model (all optional): {@code leg0..leg2} or {@code leg0_upper..} (hip pivot), {@code shin0..shin2}
 * or {@code leg0_lower..} (knee pivot, child of the hip bone), {@code head} (turned toward the heat-ray aim, the hood
 * lifts and tilts up while charging), {@code head_glow} / {@code heat_ray_glow} (swell while charging).
 */
public class AlienTripodRenderer extends EntityRenderer<AlienTripodEntity> {
    private static final ResourceLocation MODEL = AlienDraw.id("alien_tripod");
    static final float HEIGHT = 14.0f;
    private static final float HIP_Y = (float) AlienTripodEntity.HIP[0].y, BOB = 0.3f, MAX_DROP = 3.0f;

    public AlienTripodRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 3.0f;
    }

    /** Solved leg in the body frame: rotation at the hip, rotation at the knee (in the hip frame), and the joints. */
    static final class Leg {
        final Quaternionf hip = new Quaternionf(), knee = new Quaternionf();
        final Vector3f h = new Vector3f(), k = new Vector3f(), f = new Vector3f();
    }

    /** 2-bone IK for leg {@code i} toward {@code target}: rest pose from the entity, knee bent toward its rest side. */
    static void solve(int i, Vector3f target, Leg leg) {
        Vector3f h = vec(AlienTripodEntity.HIP[i]), k0 = vec(AlienTripodEntity.KNEE[i]), f0 = vec(AlienTripodEntity.FOOT[i]);
        float l1 = k0.distance(h), l2 = f0.distance(k0);
        Vector3f u = target.sub(h, new Vector3f());
        float d = u.length();
        if (d < 1.0e-4f) u.set(0, -1, 0);
        else u.div(d);
        d = Mth.clamp(d, Math.abs(l1 - l2) + 1.0e-3f, l1 + l2 - 1.0e-3f);
        float a = (l1 * l1 - l2 * l2 + d * d) / (2f * d), hh = (float) Math.sqrt(Math.max(0f, l1 * l1 - a * a));
        Vector3f pole = k0.sub(h, new Vector3f());
        pole.fma(-pole.dot(u), u);
        if (pole.lengthSquared() < 1.0e-6f) pole.set(h.x, 0, h.z);
        pole.normalize();
        leg.h.set(h);
        leg.f.set(h).fma(d, u);
        leg.k.set(h).fma(a, u).fma(hh, pole);
        leg.hip.rotationTo(k0.sub(h, new Vector3f()), leg.k.sub(h, new Vector3f()));
        Vector3f shin = new Quaternionf(leg.hip).conjugate().transform(leg.f.sub(leg.k, new Vector3f()));
        leg.knee.rotationTo(f0.sub(k0, new Vector3f()), shin);
    }

    private static Vector3f vec(Vec3 v) {
        return new Vector3f((float) v.x, (float) v.y, (float) v.z);
    }

    @Override
    public void render(AlienTripodEntity e, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float yaw = Mth.rotLerp(partialTick, e.yRotO, e.getYRot());
        Vec3 pos = e.getPosition(partialTick);
        float ray = e.rayPhase(partialTick);
        float headYaw = 0f;
        if (ray > 0f) {
            float want = AlienEntity.yawTo(pos, e.aim());
            headYaw = Mth.clamp(Mth.wrapDegrees(want - yaw), -60f, 60f) * Mth.DEG_TO_RAD;
        }
        // feet in the yaw frame (world to local = rotate by +yaw); the dying walker keeps its rest stance
        Quaternionf toLocal = new Quaternionf().rotationY(yaw * Mth.DEG_TO_RAD);
        Vector3f[] feet = new Vector3f[3];
        float drop = 0f;
        for (int i = 0; i < 3; i++) {
            Vec3 w = e.foot[i], wo = e.footO[i];
            if (w == null || wo == null || e.deathTime > 0) feet[i] = vec(AlienTripodEntity.FOOT[i]);
            else feet[i] = toLocal.transform(vec(wo.lerp(w, partialTick).subtract(pos)));
            Vector3f h = vec(AlienTripodEntity.HIP[i]), k = vec(AlienTripodEntity.KNEE[i]);
            float reach = k.distance(h) + vec(AlienTripodEntity.FOOT[i]).distance(k);
            drop = Math.max(drop, feet[i].distance(h) - reach * 0.99f); // a foot on lower ground: crouch to reach it
        }
        float bob = BOB * Mth.lerp(partialTick, e.liftO, e.lift) + Mth.clamp(drop, 0f, MAX_DROP);
        Leg[] legs = new Leg[3];
        for (int i = 0; i < 3; i++) {
            legs[i] = new Leg();
            solve(i, feet[i].add(0, bob, 0), legs[i]); // the body frame is lowered by bob
        }

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        if (e.deathTime > 0) { // topples over
            float d = Math.min(1f, (e.deathTime + partialTick) / 20f);
            pose.mulPose(Axis.ZP.rotationDegrees(d * 35f));
        }
        pose.translate(0, -bob, 0);
        float charge = ray >= 1f ? 1f : ease(ray);
        BBModel model = AlienDraw.model(MODEL);
        if (model != null) {
            float[] b = AlienDraw.bounds(model);
            float unit = (b[4] - b[1]) / 194f; // model units per bbmodel file unit
            float hy = headYaw, pulse = 1f + charge * (0.35f + 0.15f * Mth.sin((e.tickCount + partialTick) * 1.3f));
            AlienDraw.model(model, pose, buffers, light, AlienDraw.near(entityRenderDispatcher.distanceToSqr(e)), HEIGHT, true, (name, p) -> {
                int i = bone(name, false);
                if (i >= 0) p.mulPose(legs[i].hip);
                i = bone(name, true);
                if (i >= 0) p.mulPose(legs[i].knee);
                if ("head".equals(name)) {
                    p.translate(0, charge * 6f * unit, 0); // the hood rises off the cowl...
                    p.mulPose(Axis.YP.rotation(hy));
                    p.mulPose(Axis.XP.rotationDegrees(-12f * charge)); // ...and tilts up, baring the emitter
                }
                if ("head_glow".equals(name) || "heat_ray_glow".equals(name)) p.scale(pulse, pulse, pulse);
            });
        } else {
            fallback(pose, buffers.getBuffer(AlienDraw.SOLID), light, legs, headYaw, charge);
        }
        pose.popPose();

        if (ray > 0f) drawRay(e, partialTick, ray, pose, buffers);
        super.render(e, entityYaw, partialTick, pose, buffers, light);
    }

    private static float ease(float t) {
        return t * t * (3f - 2f * t);
    }

    /** Leg index for "leg2" / "leg2_upper" (hip) or "shin2" / "leg2_lower" (knee); -1 otherwise. */
    static int bone(String name, boolean lower) {
        if (name == null) return -1;
        String n = null;
        if (lower) {
            if (name.startsWith("shin")) n = name.substring(4);
            else if (name.startsWith("leg") && name.endsWith("_lower")) n = name.substring(3, name.length() - 6);
        } else if (name.startsWith("leg")) {
            n = name.endsWith("_upper") ? name.substring(3, name.length() - 6) : name.substring(3);
        }
        return n != null && n.length() == 1 && n.charAt(0) >= '0' && n.charAt(0) <= '2' ? n.charAt(0) - '0' : -1;
    }

    /** Boxy walker: hood (lifts while charging), cowl, heat-ray emitter, three IK legs ending in pads on the ground. */
    private static void fallback(PoseStack pose, VertexConsumer vc, int light, Leg[] legs, float headYaw, float charge) {
        float hr = 0.42f, hg = 0.40f, hb = 0.37f;
        AlienDraw.column(vc, pose, 1.0f, HIP_Y - 0.7f, HIP_Y, 0.28f, 0.27f, 0.25f, light);
        AlienDraw.column(vc, pose, 2.6f, HIP_Y, HIP_Y + 1.2f, hr, hg, hb, light);
        pose.pushPose();
        pose.translate(0, HIP_Y + 1.2f + charge * 0.5f, 0);
        pose.mulPose(Axis.YP.rotation(headYaw));
        pose.mulPose(Axis.XP.rotationDegrees(-12f * charge));
        AlienDraw.column(vc, pose, 2.4f, 0f, 0.6f, hr * 1.05f, hg * 1.05f, hb * 1.05f, light); // hood
        AlienDraw.column(vc, pose, 1.8f, 0.6f, 1.3f, hr * 1.1f, hg * 1.1f, hb * 1.1f, light);
        AlienDraw.box(vc, pose, -0.7f, -0.4f, 1.2f, 0.7f, 0.6f, 3.0f, 0.30f, 0.29f, 0.27f, light); // emitter housing
        float g = 0.35f + 0.25f * charge;
        AlienDraw.box(vc, pose, -g, 0.1f - g, 3.0f, g, 0.1f + g, 3.3f, 1.0f, 0.55f + 0.3f * charge, 0.2f + 0.4f * charge, LightTexture.FULL_BRIGHT);
        pose.popPose();
        for (Leg leg : legs) {
            segment(vc, pose, leg.h, leg.k, 0.32f, 0.33f, 0.32f, 0.30f, light);
            segment(vc, pose, leg.k, leg.f, 0.26f, 0.36f, 0.35f, 0.32f, light);
            pose.pushPose();
            pose.translate(leg.k.x, leg.k.y, leg.k.z);
            AlienDraw.column(vc, pose, 0.45f, -0.45f, 0.45f, 0.25f, 0.24f, 0.22f, light); // knee
            pose.popPose();
            AlienDraw.box(vc, pose, leg.f.x - 0.6f, leg.f.y, leg.f.z - 0.6f, leg.f.x + 0.6f, leg.f.y + 0.4f, leg.f.z + 0.6f,
                    0.22f, 0.21f, 0.2f, light); // foot pad on the ground
        }
    }

    /** A square rod from {@code a} to {@code b}. */
    private static void segment(VertexConsumer vc, PoseStack pose, Vector3f a, Vector3f b, float half, float r, float g, float bl, int light) {
        Vector3f d = b.sub(a, new Vector3f());
        pose.pushPose();
        pose.translate(a.x, a.y, a.z);
        pose.mulPose(new Quaternionf().rotationTo(0f, -1f, 0f, d.x, d.y, d.z));
        AlienDraw.column(vc, pose, half, -d.length(), 0f, r, g, bl, light);
        pose.popPose();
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
            float c = ease(ray), s = 0.4f + c * 1.6f, time = e.tickCount + partialTick;
            GuidedDraw.billboard(vc, m, (float) head.x, (float) head.y, (float) head.z, s * 1.8f, axes, 1f, 0.45f, 0.1f, 0.5f * c);
            GuidedDraw.billboard(vc, m, (float) head.x, (float) head.y, (float) head.z, s, axes, 1f, 0.9f, 0.7f, c * flicker);
            for (int i = 0; i < 6; i++) { // embers spiralling into the emitter
                float a = time * 0.35f + i * (Mth.TWO_PI / 6f), r = 0.6f + 2.6f * Mth.frac(-time * 0.06f + i / 6f);
                GuidedDraw.billboard(vc, m, (float) head.x + Mth.cos(a) * r, (float) head.y + Mth.sin(a * 1.3f) * r * 0.4f,
                        (float) head.z + Mth.sin(a) * r, 0.25f, axes, 1f, 0.7f, 0.3f, c * (1f - r / 3.2f));
            }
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
