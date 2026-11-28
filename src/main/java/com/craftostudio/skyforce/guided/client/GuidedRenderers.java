package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.guided.MirvMissileEntity;
import com.craftostudio.skyforce.guided.WarheadEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Renderers of the cruise missile, the MIRV (ICBM, then its bus) and the warheads: the modeler's bbmodels
 * (skyforce:cruise_missile, mirv_missile, mirv_warhead, nose = +Z) fitted to a fixed size in blocks, falling back to
 * skyforce:missile_projectile (then nothing) when a model is missing; plus their flames, re-entry glows and trails.
 * The static {@code draw*} methods are shared with the far visuals ({@link GuidedVisuals}), which call them with a pose
 * at the object (camera-relative) when the entity itself is not tracked.
 */
public final class GuidedRenderers {
    public static final ResourceLocation CRUISE = GuidedDraw.id("cruise_missile"), MIRV = GuidedDraw.id("mirv_missile"),
            WARHEAD = GuidedDraw.id("mirv_warhead");
    /** Sizes in blocks (length along the nose). */
    public static final float CRUISE_LENGTH = 3.6f, MIRV_LENGTH = 10.0f, BUS_LENGTH = 4.0f, WARHEAD_LENGTH = 1.7f;
    private static final double LOD_DISTANCE_SQR = 32.0 * 32.0;
    private static final float[] FIRE_HEAD = {1.0f, 0.92f, 0.65f}, FIRE_TAIL = {1.0f, 0.35f, 0.08f};
    private static final float[] PLASMA_HEAD = {1.0f, 0.95f, 0.85f}, PLASMA_TAIL = {1.0f, 0.45f, 0.15f};

    // ---- shared drawing (pose at the object centre / base) ----------------------------------------------

    /** Cruise missile at the pose origin (its centre): model along {@code dir}, tail flame (bigger while boosting). */
    public static void drawCruise(PoseStack pose, MultiBufferSource buffers, int light, boolean near, Camera camera, Vec3 dir,
                                  boolean booster, boolean boosting, float time) {
        BBModel model = GuidedDraw.model(CRUISE, GuidedDraw.FALLBACK_MODEL);
        if (model != null) {
            pose.pushPose();
            GuidedDraw.face(pose, dir);
            GuidedDraw.model(model, pose, buffers, light, near, CRUISE_LENGTH);
            pose.popPose();
        }
        Vec3 d = dir.lengthSqr() < 1.0e-6 ? new Vec3(0.0, 0.0, 1.0) : dir.normalize();
        Vector3f[] axes = GuidedDraw.axes(camera);
        Matrix4f m = pose.last().pose();
        float flicker = 0.85f + 0.15f * Mth.sin(time * 2.7f);
        float size = (booster ? 1.5f : boosting ? 1.2f : 0.7f) * flicker;
        VertexConsumer vc = buffers.getBuffer(GuidedDraw.flame());
        for (int i = 0; i < 3; i++) {
            Vec3 p = d.scale(-(CRUISE_LENGTH * 0.5 + 0.2 + i * size * 0.7));
            float s = size * (1.0f - i * 0.22f);
            GuidedDraw.billboard(vc, m, (float) p.x, (float) p.y, (float) p.z, s, axes, 1.0f, 0.6f - i * 0.12f, 0.2f, 0.9f - i * 0.25f);
        }
        vc = buffers.getBuffer(GuidedDraw.glow());
        Vec3 t = d.scale(-(CRUISE_LENGTH * 0.5 + 0.1));
        GuidedDraw.billboard(vc, m, (float) t.x, (float) t.y, (float) t.z, size * 0.6f, axes, 1.0f, 0.95f, 0.8f, 1.0f);
    }

    /**
     * MIRV at the pose origin (its base on the pad / its position): nose up with the exhaust plume during ignition and
     * ascent; nothing in space; the bus nose down with its re-entry glow afterwards.
     */
    public static void drawMirv(PoseStack pose, MultiBufferSource buffers, int light, boolean near, Camera camera,
                                Vec3 cameraLocal, int phase, double speed, float time) {
        if (phase == MirvMissileEntity.SPACE) return;
        boolean bus = phase >= MirvMissileEntity.REENTRY;
        BBModel model = GuidedDraw.model(MIRV, GuidedDraw.FALLBACK_MODEL);
        float length = bus ? BUS_LENGTH : MIRV_LENGTH;
        Vector3f[] axes = GuidedDraw.axes(camera);
        if (model != null) {
            pose.pushPose();
            pose.translate(0.0, length * 0.5, 0.0); // the entity position is the base (ICBM) or the nose (bus)
            GuidedDraw.face(pose, bus ? new Vec3(0.0, -1.0, 0.0) : new Vec3(0.0, 1.0, 0.0));
            GuidedDraw.model(model, pose, buffers, bus ? LightTexture.FULL_BRIGHT : light, near, length);
            pose.popPose();
        }
        Matrix4f m = pose.last().pose();
        float flicker = 0.85f + 0.15f * Mth.sin(time * 3.1f);
        if (phase == MirvMissileEntity.IGNITION || phase == MirvMissileEntity.ASCENT) {
            float plume = phase == MirvMissileEntity.IGNITION ? 1.2f : 2.0f + (float) Math.min(4.5, speed) * 0.6f;
            VertexConsumer vc = buffers.getBuffer(GuidedDraw.flame());
            int n = phase == MirvMissileEntity.IGNITION ? 2 : 6;
            for (int i = 0; i < n; i++) {
                float y = -0.4f - i * plume * 0.55f;
                float s = plume * (1.0f - i * 0.12f) * flicker;
                GuidedDraw.billboard(vc, m, 0.0f, y, 0.0f, s, axes, 1.0f, 0.62f - i * 0.06f, 0.22f, 0.95f - i * 0.12f);
            }
            vc = buffers.getBuffer(GuidedDraw.glow());
            GuidedDraw.billboard(vc, m, 0.0f, -0.2f, 0.0f, plume * 1.6f * flicker, axes, 1.0f, 0.9f, 0.7f, 0.9f);
        } else {
            boolean reentry = phase == MirvMissileEntity.REENTRY;
            float s = (reentry ? 3.2f : 1.6f) * flicker;
            VertexConsumer vc = buffers.getBuffer(GuidedDraw.glow());
            GuidedDraw.billboard(vc, m, 0.0f, 0.0f, 0.0f, s, axes, 1.0f, 0.75f, 0.45f, reentry ? 1.0f : 0.6f);
            if (reentry) {
                // comet tail of the re-entry, straight up behind the falling bus
                List<Vec3> tail = new ArrayList<>();
                for (int i = 0; i < 12; i++) tail.add(new Vec3(0.0, i * 2.4, 0.0));
                GuidedDraw.ribbon(buffers.getBuffer(GuidedDraw.trail()), m, tail, cameraLocal, 2.4f, 0.6f, PLASMA_HEAD, PLASMA_TAIL, 0.9f);
            }
        }
    }

    /** Warhead at the pose origin: model along {@code dir}, entry glow, trail ribbon through {@code trail} (pose-local). */
    public static void drawWarhead(PoseStack pose, MultiBufferSource buffers, int light, boolean near, Camera camera, Vec3 dir,
                                   List<Vec3> trail, Vec3 cameraLocal, float time) {
        BBModel model = GuidedDraw.model(WARHEAD, GuidedDraw.FALLBACK_MODEL);
        if (model != null) {
            pose.pushPose();
            GuidedDraw.face(pose, dir);
            GuidedDraw.model(model, pose, buffers, LightTexture.FULL_BRIGHT, near, WARHEAD_LENGTH);
            pose.popPose();
        }
        Matrix4f m = pose.last().pose();
        Vector3f[] axes = GuidedDraw.axes(camera);
        float flicker = 0.85f + 0.15f * Mth.sin(time * 3.7f);
        VertexConsumer vc = buffers.getBuffer(GuidedDraw.glow());
        GuidedDraw.billboard(vc, m, 0.0f, 0.0f, 0.0f, 1.4f * flicker, axes, 1.0f, 0.7f, 0.35f, 0.95f);
        GuidedDraw.billboard(vc, m, 0.0f, 0.0f, 0.0f, 0.6f, axes, 1.0f, 0.97f, 0.9f, 1.0f);
        if (trail.size() >= 2) {
            GuidedDraw.ribbon(buffers.getBuffer(GuidedDraw.trail()), m, trail, cameraLocal, 0.9f, 2.2f, FIRE_HEAD, FIRE_TAIL, 0.95f);
        }
    }

    private static boolean near(Entity e, EntityRenderDispatcher d) {
        return d.distanceToSqr(e) < LOD_DISTANCE_SQR;
    }

    // ---- entity renderers ---------------------------------------------------------------------------

    public static final class Cruise extends EntityRenderer<CruiseMissileEntity> {
        public Cruise(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0.0f;
        }

        @Override
        public void render(CruiseMissileEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.translate(0.0, e.getBbHeight() * 0.5, 0.0);
            CruiseMissileEntity.Steer s = e.syncedSteer();
            boolean boosting = e.clientPiloted ? CruiseMissileControl.boosting() : e.syncedBoosting();
            drawCruise(pose, buffers, light, near(e, entityRenderDispatcher), entityRenderDispatcher.camera,
                    e.renderDirection(partialTick), s.booster(), boosting, e.tickCount + partialTick);
            pose.popPose();
            super.render(e, yaw, partialTick, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(CruiseMissileEntity e) {
            return GuidedDraw.FALLBACK_MODEL; // unused: the bbmodel carries its own textures
        }
    }

    public static final class Mirv extends EntityRenderer<MirvMissileEntity> {
        public Mirv(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0.0f;
        }

        @Override
        public void render(MirvMissileEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
            Vec3 camLocal = entityRenderDispatcher.camera.getPosition().subtract(e.getPosition(partialTick));
            drawMirv(pose, buffers, light, near(e, entityRenderDispatcher), entityRenderDispatcher.camera, camLocal, e.phase(),
                    e.getDeltaMovement().length(), e.tickCount + partialTick);
            super.render(e, yaw, partialTick, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(MirvMissileEntity e) {
            return GuidedDraw.FALLBACK_MODEL;
        }
    }

    public static final class Warhead extends EntityRenderer<WarheadEntity> {
        public Warhead(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 0.0f;
        }

        @Override
        public void render(WarheadEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
            Vec3 at = e.getPosition(partialTick);
            List<Vec3> trail = new ArrayList<>(WarheadEntity.TRAIL_POINTS + 1);
            trail.add(Vec3.ZERO);
            for (var it = e.trailPoints(); it.hasNext(); ) {
                Vec3 p = it.next().subtract(at);
                if (p.lengthSqr() > 1.0e-4 || trail.size() > 1) trail.add(p);
            }
            Vec3 dir = trail.size() >= 2 ? trail.get(0).subtract(trail.get(1)) : e.getDeltaMovement();
            if (dir.lengthSqr() < 1.0e-6) dir = new Vec3(0.0, -1.0, 0.0);
            Vec3 camLocal = entityRenderDispatcher.camera.getPosition().subtract(at);
            drawWarhead(pose, buffers, light, near(e, entityRenderDispatcher), entityRenderDispatcher.camera, dir, trail,
                    camLocal, e.tickCount + partialTick);
            super.render(e, yaw, partialTick, pose, buffers, light);
        }

        @Override
        public ResourceLocation getTextureLocation(WarheadEntity e) {
            return GuidedDraw.FALLBACK_MODEL;
        }
    }

    private GuidedRenderers() {}
}
