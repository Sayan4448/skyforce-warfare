package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.jet.JetEntity;
import com.craftostudio.skyforce.jet.JetType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.client.render.entity.renderer.AircraftEntityRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.BBModelRenderer;
import immersive_aircraft.client.render.entity.renderer.utils.ModelPartRenderHandler;
import immersive_aircraft.entity.AircraftEntity;
import immersive_aircraft.resources.BBModelLoader;
import immersive_aircraft.resources.bbmodel.BBBone;
import immersive_aircraft.resources.bbmodel.BBFaceContainer;
import immersive_aircraft.resources.bbmodel.BBModel;
import immersive_aircraft.resources.bbmodel.BBObject;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * One renderer for every skyforce jet: model {@code skyforce:<type id>} (assets/skyforce/objects/&lt;id&gt;.bbmodel).
 * Part names follow V1-CONTRACT §4 / V2-CONTRACT §4 / V3-CONTRACT §1: body, cockpit (interior, drawn like the body),
 * canopy, glass_* (canopy glass, drawn translucent), gear_front/left/right, elevator_left/right, rudder or
 * rudder_left/rudder_right for twin fins (optional, each pivoted on its own hinge), afterburner (optional, root group),
 * nozzle_glow (root group). A group missing from a model is simply never hooked; a missing model draws nothing.
 * Every value read here is computed on each client by JetEntity, so all players see the same animation.
 * V3: lengths are at model scale {@link JetType#SCALE}.
 */
public class JetRenderer extends AircraftEntityRenderer<JetEntity> {
    private static final float GEAR_TUCK = (float) (0.2 * JetType.SCALE);  // blocks the retracted gear moves up
    private static final float CANOPY_OPEN_DEG = 40.0f;
    /** Opacity multiplier of the glass_* faces (times the texture's own alpha): tinted, see-through from both sides. */
    private static final float GLASS_ALPHA = 0.45f;

    // Afterburner cone. The flame mesh runs JetType.flameModelLength from the group pivot (the nozzle) to the tip;
    // it is scaled around that pivot, so it shortens toward the nozzle.
    private static final float FLAME_MIN_LENGTH = (float) (1.1 * JetType.SCALE);   // at the weakest afterburner (engine at 50 %)
    private static final float FLAME_MAX_LENGTH = (float) (1.45 * JetType.SCALE);  // at full thrust; the flicker adds or takes up to 9 %
    private static final float FLAME_MIN_WIDTH = 0.9f;    // times the model's diameter
    private static final float FLAME_MAX_WIDTH = 1.1f;

    private final ResourceLocation modelId;
    private float tickDelta;  // AnimationConsumers get seconds, not the partial tick

    // Faces of the glass_* elements and of everything inside a glass_* group, for the loaded model instance
    private BBModel glassModel;
    private Set<BBFaceContainer> glassParts = Collections.emptySet();
    /** One wrapper reused for every glass face: IA asks for a buffer per face and fills it at once, on the render thread. */
    private final AlphaVertexConsumer glassConsumer = new AlphaVertexConsumer(GLASS_ALPHA);

    private final ModelPartRenderHandler<JetEntity> model = new ModelPartRenderHandler<JetEntity>()
            // Gear folds 90° about X when up: nose leg backward, main legs forward.
            .add("gear_front", (e, yaw, time, pose) -> retract(e, pose, 1.0f))
            .add("gear_left", (e, yaw, time, pose) -> retract(e, pose, -1.0f))
            .add("gear_right", (e, yaw, time, pose) -> retract(e, pose, -1.0f))
            .add("elevator_left", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevElevatorLeft, e.elevatorLeft))))
            .add("elevator_right", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(tickDelta, e.prevElevatorRight, e.elevatorRight))))
            // Single fin: "rudder". Twin fins (Gerfaut, Marteau): "rudder_left" / "rudder_right", each pivoted on its own
            // fin hinge. IA rotates each group about its own pivot, so one centreline group holding both rudders would
            // swing them in an arc around x = 0 instead of hinging them on their fins.
            .add("rudder", (e, yaw, time, pose) -> rudder(e, pose))
            .add("rudder_left", (e, yaw, time, pose) -> rudder(e, pose))
            .add("rudder_right", (e, yaw, time, pose) -> rudder(e, pose))
            // Hinge at the rear of the canopy: a negative X rotation lifts the front.
            .add("canopy", (e, yaw, time, pose) ->
                    pose.mulPose(Axis.XP.rotationDegrees(-CANOPY_OPEN_DEG * Mth.lerp(tickDelta, e.prevCanopy, e.canopy))))
            // V9 propellers (Albatros): spin about the shaft with IA's engine rotation.
            .add("prop_1", (e, yaw, time, pose) -> prop(e, pose, 1.0f))
            .add("prop_2", (e, yaw, time, pose) -> prop(e, pose, 1.0f))
            .add("prop_3", (e, yaw, time, pose) -> prop(e, pose, -1.0f))
            .add("prop_4", (e, yaw, time, pose) -> prop(e, pose, -1.0f))
            // Flame: longer and wider with thrust, flickering around its pivot, drawn full bright, only while the
            // afterburner burns. Several flames in one group (twin engines): no X scaling, it would pull them toward the pivot.
            .add("afterburner", (e, yaw, time, pose) -> {
                        float thrust = flameThrust(e);
                        float flicker = flicker(e, time);
                        float width = Mth.lerp(thrust, FLAME_MIN_WIDTH, FLAME_MAX_WIDTH) * (1.0f + 0.5f * (flicker - 1.0f));
                        JetType t = e.getJetType();
                        pose.scale(t.multiFlame ? 1.0f : width, width, flameLength(thrust) * flicker / t.flameModelLength);
                    },
                    (bbModel, object, buffers, e, pose, light, time, handler) -> {
                        if (e.isAfterburnerActive()) {
                            BBModelRenderer.renderObjectInner(bbModel, object, pose, buffers, LightTexture.FULL_BRIGHT, time, e, null, 1.0f, 1.0f, 1.0f, 1.0f);
                        }
                    })
            // Nozzle glow brightens with engine power.
            .add("nozzle_glow", (bbModel, object, buffers, e, pose, light, time, handler) -> {
                float power = e.getEnginePower();
                if (power > 0.05f) {
                    float b = 0.55f + 0.45f * power;
                    BBModelRenderer.renderObjectInner(bbModel, object, pose, buffers, LightTexture.FULL_BRIGHT, time, e, null, b, b, b, 1.0f);
                }
            })
            // Canopy glass translucent (no culling: seen from the cockpit too), everything else as IA draws it.
            .vertexConsumerProvider((source, container, face) -> isGlass(container)
                    ? glassConsumer.wrap(source.getBuffer(RenderType.entityTranslucent(face.texture.location)))
                    : BBModelRenderer.DEFAULT_VERTEX_CONSUMER_PROVIDER.getBuffer(source, container, face));

    public JetRenderer(EntityRendererProvider.Context context, JetType type) {
        super(context);
        this.modelId = new ResourceLocation(SkyForce.MOD_ID, type.id);
        shadowRadius = type.shadowRadius;
    }

    /** 0 at the weakest afterburner (engine at 50 %), 1 at full power. Afterburner thrust grows with power². */
    static float flameThrust(JetEntity e) {
        float power = e.getEnginePower();
        return Mth.clamp((power * power - 0.25f) / 0.75f, 0.0f, 1.0f);
    }

    /** Cone length in blocks, before the flicker. */
    static float flameLength(float thrust) {
        return Mth.lerp(thrust, FLAME_MIN_LENGTH, FLAME_MAX_LENGTH);
    }

    /**
     * 1 ± 9 %: three incommensurate sines (3.7, 6.5 and 10.7 Hz), so the cone pulses by a few % per frame at 60 fps
     * instead of jumping. Phase-shifted per jet. {@code time} is in seconds and wraps every 1200 s; the arguments stay
     * far below the range where Mth.sin's table index overflows.
     */
    private static float flicker(JetEntity e, float time) {
        float t = time + (e.getId() & 63) * 0.71f;
        return 1.0f + 0.045f * Mth.sin(t * 23.0f) + 0.03f * Mth.sin(t * 41.0f + 1.3f) + 0.015f * Mth.sin(t * 67.0f + 2.1f);
    }

    private void rudder(JetEntity e, PoseStack pose) {
        pose.mulPose(Axis.YP.rotationDegrees(Mth.lerp(tickDelta, e.prevRudder, e.rudder)));
    }

    private void prop(JetEntity e, PoseStack pose, float direction) {
        pose.mulPose(Axis.ZP.rotationDegrees(direction * e.engineRotation.getSmooth(tickDelta) * 100.0f));
    }

    private void retract(JetEntity e, PoseStack pose, float direction) {
        float up = 1.0f - Mth.lerp(tickDelta, e.prevGear, e.gear);
        pose.translate(0.0f, GEAR_TUCK * up, 0.0f);
        pose.mulPose(Axis.XP.rotationDegrees(90.0f * direction * up));
    }

    private boolean isGlass(BBFaceContainer container) {
        String name = container.getName();
        return (name != null && name.startsWith("glass")) || glassParts.contains(container);
    }

    /** Collects the elements under glass_* groups once per loaded model (a resource reload builds new instances). */
    private void indexGlass() {
        BBModel bbModel = BBModelLoader.MODELS.get(modelId);
        if (bbModel == glassModel) {
            return;
        }
        glassModel = bbModel;
        Set<BBFaceContainer> parts = Collections.newSetFromMap(new IdentityHashMap<>());
        if (bbModel != null) {
            for (BBObject object : bbModel.root) {
                collectGlass(object, false, parts);
            }
        }
        glassParts = parts;
    }

    private static void collectGlass(BBObject object, boolean inGlass, Set<BBFaceContainer> parts) {
        boolean glass = inGlass || (object.name != null && object.name.startsWith("glass"));
        if (object instanceof BBFaceContainer container && glass) {
            parts.add(container);
        } else if (object instanceof BBBone bone) {
            for (BBObject child : bone.children) {
                collectGlass(child, glass, parts);
            }
        }
    }

    @Override
    public void renderLocal(JetEntity entity, float yaw, float tickDelta, PoseStack matrixStack, PoseStack.Pose peek, MultiBufferSource vertexConsumerProvider, int light) {
        this.tickDelta = tickDelta;
        indexGlass();
        super.renderLocal(entity, yaw, tickDelta, matrixStack, peek, vertexConsumerProvider, light);
    }

    @Override
    protected ModelPartRenderHandler<JetEntity> getModel(AircraftEntity entity) {
        return model;
    }

    @Override
    protected ResourceLocation getModelId() {
        return modelId;
    }

    @Override
    protected double getCullingBoundingBoxInflation() {
        return 4.0 * JetType.SCALE;  // wingtip trails and the flame extend past the bounding boxes
    }

    /**
     * Passes every vertex through, with its alpha scaled: glass drawn with the shared opaque-painted texture.
     * Mutable delegate: {@link #wrap} points it at the buffer just fetched for the next face.
     */
    private static final class AlphaVertexConsumer implements VertexConsumer {
        private VertexConsumer delegate;
        private final float alpha;

        AlphaVertexConsumer(float alpha) {
            this.alpha = alpha;
        }

        AlphaVertexConsumer wrap(VertexConsumer target) {
            this.delegate = target;
            return this;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            delegate.color(r, g, b, Math.round(a * alpha));
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            delegate.defaultColor(r, g, b, Math.round(a * alpha));
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }
}
