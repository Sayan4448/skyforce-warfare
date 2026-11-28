package com.craftostudio.skyforce.weapon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBAnimation;
import immersive_aircraft.resources.bbmodel.BBAnimator;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import immersive_aircraft.util.Utils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Renders a projectile with an IA bbmodel (nose = +Z), pointed along its flight direction. The model may depend on
 * the entity (with a fallback model); a missing model renders nothing. IA's BBModelRenderer needs a VehicleEntity
 * (it reads lod0/lod1 groups from it), so this class walks the model itself with the same transforms and picks the
 * lod group from the camera distance.
 */
public class BBProjectileRenderer<T extends Entity> extends EntityRenderer<T> {
    private static final double LOD_DISTANCE_SQR = 32.0 * 32.0; // same as VehicleEntity.isWithinParticleRange

    /** Light to render with, from the packed world light (e.g. full bright for a blinking lamp). */
    @FunctionalInterface
    public interface LightFunction<T> {
        int apply(T entity, float partialTick, int packedLight);
    }

    private final Function<T, ResourceLocation> modelFor;
    private final ResourceLocation fallback;
    private final BiFunction<T, Float, Vec3> direction;
    private final float spinPerTick;
    private LightFunction<T> lightFor = (entity, partialTick, light) -> light;

    public BBProjectileRenderer(EntityRendererProvider.Context ctx, ResourceLocation modelId, BiFunction<T, Float, Vec3> direction, float spinPerTick) {
        this(ctx, entity -> modelId, modelId, direction, spinPerTick);
    }

    /** {@code modelFor} picks the model per entity; {@code fallback} is used when that model is not loaded. */
    public BBProjectileRenderer(EntityRendererProvider.Context ctx, Function<T, ResourceLocation> modelFor, ResourceLocation fallback,
                                BiFunction<T, Float, Vec3> direction, float spinPerTick) {
        super(ctx);
        this.modelFor = modelFor;
        this.fallback = fallback;
        this.direction = direction;
        this.spinPerTick = spinPerTick;
        this.shadowRadius = 0.0f;
    }

    public BBProjectileRenderer<T> withLight(LightFunction<T> lightFor) {
        this.lightFor = lightFor;
        return this;
    }

    @Override
    public void render(T entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        BBModel model = BBModelLoader.MODELS.get(modelFor.apply(entity));
        if (model == null) model = BBModelLoader.MODELS.get(fallback);
        Vec3 d = direction.apply(entity, partialTick);
        if (model != null && d != null) {
            int modelLight = lightFor.apply(entity, partialTick, light);
            pose.pushPose();
            pose.translate(0.0, entity.getBbHeight() * 0.5, 0.0);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.asin(Math.max(-1.0, Math.min(1.0, d.y)))));
            if (spinPerTick != 0.0f) pose.mulPose(Axis.ZP.rotationDegrees((entity.tickCount + partialTick) * spinPerTick));
            boolean near = entityRenderDispatcher.distanceToSqr(entity) < LOD_DISTANCE_SQR;
            for (BBObject object : model.root) renderObject(model, object, pose, buffers, modelLight, near);
            pose.popPose();
        }
        super.render(entity, yaw, partialTick, pose, buffers, light);
    }

    /**
     * V5 (space weapons): draws a whole bbmodel at the pose origin without an entity (scale the pose first for giant
     * models; {@code near} picks the lod0 group, else lod1). Look the model up with {@code BBModelLoader.MODELS.get(id)}
     * and skip or fall back when it is null.
     */
    public static void renderModel(BBModel model, PoseStack pose, MultiBufferSource buffers, int light, boolean near) {
        for (BBObject object : model.root) renderObject(model, object, pose, buffers, light, near);
    }

    /** Mirrors BBModelRenderer.renderObject / renderObjectInner (time 0, no part handler) without an entity. */
    private static void renderObject(BBModel model, BBObject object, PoseStack pose, MultiBufferSource buffers, int light, boolean near) {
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

        pose.mulPose(Utils.fromXYZ(object.rotation));
        if (object instanceof BBBone) {
            pose.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        }

        if (object instanceof BBFaceContainer cube) {
            BBModelRenderer.renderFaces(cube, pose, buffers, light, 1.0f, 1.0f, 1.0f, 1.0f, BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER);
        } else if (object instanceof BBBone bone) {
            boolean show = "lod0".equals(bone.name) ? near : "lod1".equals(bone.name) ? !near : bone.visibility;
            if (show) {
                for (BBObject child : bone.children) renderObject(model, child, pose, buffers, light, near);
            }
        }
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(T entity) {
        return fallback; // unused: the bbmodel carries its own textures
    }
}
