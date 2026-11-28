package com.craftostudio.skyforce.space.meteor.client;

import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.space.cannon.client.ModelDraw;
import com.craftostudio.skyforce.space.cannon.client.SceneKit;
import com.craftostudio.skyforce.space.cannon.client.SpaceTex;
import com.craftostudio.skyforce.space.meteor.MeteorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

import static com.craftostudio.skyforce.space.cannon.client.SceneKit.smoothstep;

/**
 * The planetary strike's space scene: starfield, the small blue Minecraft planet (blocky continents and oceans, clouds,
 * blue atmosphere) and its blocky grey moon; a fragment of the moon breaks off in a flash and a spray of dust, leaves its
 * orbit, falls toward the planet and enters the atmosphere, glowing, with a fire trail and smoke. Animated from the
 * meteor's age (server ticks), so it stays in step with the real strike.
 * <p>Space frame (units about blocks): the planet at the origin, radius {@link #RP}; the moon {@link #MOON}, radius
 * {@link #RM}; the fragment flies on a straight line from the moon's surface to {@link #ARRIVAL}, just above the
 * planet's surface at {@link #IMPACT}.
 */
final class MeteorScene implements SceneRenderer {
    static final float RP = 1000f, RM = 230f, FRAGMENT_SIZE = 34f;
    /** The space shots end here: the fragment is deep in the air. */
    static final float ENTRY_END = 104f;
    static final Vector3f P = new Vector3f();
    static final Vector3f N_IMPACT = new Vector3f(0.25f, 0.6f, -0.76f).normalize();
    static final Vector3f IMPACT = new Vector3f(N_IMPACT).mul(RP);
    static final Vector3f ARRIVAL = SceneKit.along(IMPACT, N_IMPACT, 25f);
    static final Vector3f TANGENT = new Vector3f(1f, 0f, 0f).sub(new Vector3f(N_IMPACT).mul(N_IMPACT.x)).normalize();
    static final Vector3f MOON = SceneKit.along(IMPACT, N_IMPACT, 1500f).add(new Vector3f(TANGENT).mul(1700f));
    /** Break point on the moon (facing the impact) and the flight direction. */
    static final Vector3f F0 = SceneKit.along(MOON, new Vector3f(ARRIVAL).sub(MOON).normalize(), RM * 0.97f);
    static final Vector3f FD = new Vector3f(ARRIVAL).sub(F0).normalize();
    /** Sideways (perpendicular to the flight and to the planet's normal there) and "up" for the cameras. */
    static final Vector3f SIDE = SceneKit.cross(FD, N_IMPACT).normalize();
    static final Vector3f LIFT = SceneKit.cross(SIDE, FD).normalize();
    static final Vector3f SUN = new Vector3f(-0.5f, 0.55f, -0.65f).normalize();
    private static final float DRIFT = 30f;

    private final MeteorVisuals.Rock rock;
    private final SceneKit kit = new SceneKit();

    MeteorScene(MeteorVisuals.Rock rock) {
        this.rock = rock;
    }

    float time(float partialTick) {
        return rock.renderAge(partialTick);
    }

    /** Fragment position in space at this age. */
    static Vector3f fragmentAt(float age) {
        if (age <= MeteorEntity.PUSH_TICKS) return SceneKit.along(F0, FD, DRIFT * smoothstep(3f, MeteorEntity.PUSH_TICKS, age));
        float u = Mth.clamp((age - MeteorEntity.PUSH_TICKS) / (ENTRY_END - MeteorEntity.PUSH_TICKS), 0f, 1f);
        float d1 = new Vector3f(ARRIVAL).sub(F0).length() - DRIFT;
        float remaining = d1 * (float) Math.pow(8f / d1, Math.pow(u, 1.3));
        return SceneKit.along(F0, FD, DRIFT + d1 - remaining);
    }

    /** 0 in space, 1 deep in the planet's air. */
    static float heatAt(Vector3f p) {
        return smoothstep(RP * 1.09f, RP * 1.015f, p.length());
    }

    @Override
    public void render(PoseStack view, MultiBufferSource.BufferSource buffers, CameraState cam, float partialTick) {
        float t = time(partialTick);
        kit.begin(view, cam, SUN);
        kit.stars(buffers);
        kit.blockyPlanet(buffers, P, RP, 32, 64, 0.08f + t * 0.0002f, SUN, 41, SceneKit.EARTH, true);
        kit.blockyPlanet(buffers, MOON, RM, 16, 32, 0.3f, SUN, 7, SceneKit.MOON, false);
        Vector3f f = fragmentAt(t);
        fragment(buffers, f, t);
        debris(buffers, t);
        kit.clouds(buffers, P, RP * 1.012f, 32, 64, 0.08f + t * 0.0003f, SUN, 41);
        kit.atmosphere(buffers, P, RP * 1.06f, 0.35f, 0.65f, 1f, 1.1f, SUN);
        dust(buffers, f, t);
        glow(buffers, f, t);
    }

    private void fragment(MultiBufferSource buffers, Vector3f f, float t) {
        float h = heatAt(f);
        Vector3f axis = new Vector3f(0.4f, 1f, 0.2f).normalize();
        float spin = t * 1.4f * Mth.DEG_TO_RAD;
        Vector3f fwd = new Vector3f(FD).rotateAxis(spin, axis.x, axis.y, axis.z);
        Vector3f up = new Vector3f(LIFT).rotateAxis(spin, axis.x, axis.y, axis.z);
        Vector3f right = new Vector3f(up).cross(fwd).normalize();
        BBModel model = ModelDraw.model("meteor_rock");
        float[] hot = MeteorVisuals.ramp(h);
        Vector3f sv = kit.sunView;
        // heat on the faces that lead: the flight direction in the view frame
        Vector3f lead = kit.view.last().normal().transform(new Vector3f(FD));
        ModelDraw.Shade shade = (nx, ny, nz, out) -> {
            float lit = 0.2f + 0.8f * Math.max(0f, nx * sv.x + ny * sv.y + nz * sv.z);
            float l = Math.max(0f, nx * lead.x + ny * lead.y + nz * lead.z);
            float g = h * (0.3f + 0.9f * l * l);
            out[0] = lit * (1f - g * 0.5f) + hot[0] * g;
            out[1] = lit * (1f - g * 0.6f) + hot[1] * g * 0.85f;
            out[2] = lit * (1f - g * 0.7f) + hot[2] * g * 0.6f;
            out[3] = 1f;
        };
        if (model != null) {
            ModelDraw.Bounds bb = ModelDraw.bounds(model);
            kit.pushModel(f, right, up, fwd, FRAGMENT_SIZE / bb.size());
            kit.view.translate(-bb.centerX(), -bb.centerY(), -bb.centerZ());
            ModelDraw.render(model, kit.view, buffers, true, shade);
            kit.view.popPose();
        } else {
            kit.pushModel(f, right, up, fwd, FRAGMENT_SIZE * 0.5f);
            VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.solid(SceneKit.WHITE));
            PoseStack.Pose last = kit.view.last();
            ModelDraw.Shade grey = (nx, ny, nz, out) -> {
                shade.apply(nx, ny, nz, out);
                out[0] *= 0.55f;
                out[1] *= 0.54f;
                out[2] *= 0.56f;
            };
            ModelDraw.box(vc, last, -0.8f, -0.7f, -0.75f, 0.75f, 0.7f, 0.8f, 1f, grey);
            ModelDraw.box(vc, last, -0.45f, 0.5f, -0.5f, 0.4f, 1.0f, 0.35f, 1f, grey);
            ModelDraw.box(vc, last, 0.55f, -0.4f, -0.3f, 1.0f, 0.3f, 0.45f, 1f, grey);
            ModelDraw.box(vc, last, -1.0f, -0.35f, 0.1f, -0.6f, 0.25f, 0.7f, 1f, grey);
            kit.view.popPose();
        }
    }

    /** Small blocks of moon rock flung out when the fragment breaks off. */
    private void debris(MultiBufferSource buffers, float t) {
        if (t < 3f || t > MeteorEntity.PUSH_TICKS + 40f) return;
        float k = t - 3f;
        for (int i = 0; i < 18; i++) {
            float h1 = SceneKit.hash(i * 5 + 3), h2 = SceneKit.hash(i * 11 + 7), h3 = SceneKit.hash(i * 23 + 1);
            Vector3f out = new Vector3f(F0).sub(MOON).normalize().mul(0.6f)
                    .add(new Vector3f(SIDE).mul((h1 - 0.5f) * 1.6f)).add(new Vector3f(LIFT).mul((h2 - 0.5f) * 1.6f)).normalize();
            Vector3f p = SceneKit.along(F0, out, k * (0.8f + 1.6f * h3));
            float s = 1.5f + 3f * h1;
            kit.pushModel(p, new Vector3f(1f, 0f, 0f).rotateY(k * 0.05f * (h2 + 0.3f)), new Vector3f(0f, 1f, 0f),
                    new Vector3f(0f, 0f, 1f).rotateY(k * 0.05f * (h2 + 0.3f)), s);
            float g = 0.45f + 0.2f * h3;
            kit.box(buffers, -0.5f, -0.5f, -0.5f, 0.5f, 0.5f, 0.5f, g, g, g * 1.02f, 0.25f);
            kit.view.popPose();
        }
    }

    /** The dust spray of the break, and the smoke the fragment leaves once in the air. */
    private void dust(MultiBufferSource buffers, Vector3f f, float t) {
        VertexConsumer vc = buffers.getBuffer(BombRenderTypes.smoke(SpaceTex.rockDust()));
        if (t > 2f && t < 70f) {
            float k = t - 2f;
            float fade = 1f - smoothstep(20f, 68f, t);
            for (int i = 0; i < 14; i++) {
                float h1 = SceneKit.hash(i * 3 + 101), h2 = SceneKit.hash(i * 7 + 103);
                Vector3f out = new Vector3f(F0).sub(MOON).normalize().add(new Vector3f(SIDE).mul((h1 - 0.5f) * 1.4f))
                        .add(new Vector3f(LIFT).mul((h2 - 0.5f) * 1.4f)).normalize();
                Vector3f p = SceneKit.along(F0, out, 4f + k * (0.6f + h2));
                kit.sprite(vc, p, 10f + k * 0.9f, i * 40f, 0.55f, 0.54f, 0.52f, 0.55f * fade);
            }
        }
        float h = heatAt(f);
        if (h > 0.02f) {
            for (int i = 1; i <= 10; i++) {
                Vector3f p = SceneKit.along(f, FD, -i * 22f - 10f);
                kit.sprite(vc, p, 10f + i * 4f, i * 33f + t, 0.32f, 0.3f, 0.28f, 0.5f * h * (1f - i / 11f));
            }
        }
    }

    private void glow(MultiBufferSource buffers, Vector3f f, float t) {
        VertexConsumer flare = buffers.getBuffer(CinemaRenderTypes.glow(SceneKit.FLARE));
        // the flash that breaks the fragment off
        if (t > 1f && t < 30f) {
            float k = (float) Math.exp(-Math.max(0f, t - 3f) / 5f) * smoothstep(1f, 3f, t);
            kit.sprite(flare, F0, 40f + 160f * (1f - k), t * 2f, 1f, 0.9f, 0.75f, k);
        }
        float h = heatAt(f);
        if (h <= 0.01f) return;
        float[] c = MeteorVisuals.ramp(h);
        VertexConsumer fire = buffers.getBuffer(CinemaRenderTypes.glow(SpaceTex.meteorFire()));
        float flicker = 1f + 0.08f * Mth.sin(t * 3.7f);
        Vector3f tail = SceneKit.along(f, FD, -(80f + 260f * h));
        kit.ribbon(fire, tail, f, 2f, FRAGMENT_SIZE * 0.7f * flicker, 0f, 1f, c[0], c[1], c[2], 0f, 0.9f * h);
        Vector3f front = SceneKit.along(f, FD, FRAGMENT_SIZE * 0.45f);
        kit.ribbon(fire, SceneKit.along(f, FD, -FRAGMENT_SIZE * 0.3f), SceneKit.along(f, FD, FRAGMENT_SIZE * 0.7f),
                FRAGMENT_SIZE * 0.8f, FRAGMENT_SIZE * 0.55f, 0f, 1f, c[0], c[1], c[2], 0.7f * h, 0.95f * h);
        // fetch it again: getBuffer of another type ended the previous one (shared builder)
        flare = buffers.getBuffer(CinemaRenderTypes.glow(SceneKit.FLARE));
        kit.sprite(flare, front, FRAGMENT_SIZE * (0.7f + 0.6f * h) * flicker, t * 3f, c[0], c[1], c[2], 0.9f * h);
        kit.sprite(flare, f, FRAGMENT_SIZE * 4f, 0f, 1f, 0.5f, 0.2f, 0.18f * h);
    }
}
