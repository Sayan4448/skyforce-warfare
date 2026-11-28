package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static com.craftostudio.skyforce.orbital.OrbitalTimeline.*;

/**
 * Draws the whole strike in code from the synced age: target marker, converging rings and core,
 * the layered beam, then the fresnel dome with its edge glow and ground shockwave.
 * Everything uses {@link OrbitalRenderTypes#glow} (additive, full bright).
 */
public class OrbitalStrikeRenderer extends EntityRenderer<OrbitalStrikeEntity> {
    static final ResourceLocation RING = tex("ring"), BEAM = tex("beam"), SWIRL = tex("swirl"), GLOW = tex("glow"),
            DOME = tex("dome"), SHOCKWAVE = tex("shockwave"), MARKER = tex("marker");
    private static final int RING_SEGMENTS = 72, BEAM_SEGMENTS = 16, DOME_STACKS = 18, DOME_SLICES = 36;
    private static final float[] RING_TINT = {0.75f, 0.95f, 1.0f, 1.0f, 0.9f, 0.7f, 0.7f, 0.85f, 1.0f, 0.9f, 0.78f, 1.0f};

    private final OrbitalTimeline.Ring ring = new OrbitalTimeline.Ring();
    private final float[] p0 = new float[3], p1 = new float[3];

    public OrbitalStrikeRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0f;
    }

    private static ResourceLocation tex(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, "textures/effect/" + name + ".png");
    }

    @Override
    public boolean shouldRender(OrbitalStrikeEntity entity, Frustum frustum, double x, double y, double z) {
        return true; // huge effect around a tiny entity: never frustum-cull it
    }

    @Override
    public ResourceLocation getTextureLocation(OrbitalStrikeEntity entity) {
        return GLOW;
    }

    @Override
    public void render(OrbitalStrikeEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        float age = entity.getRenderAge(partialTick);
        if (age >= FADE_END) return;
        float radius = entity.getRadius();
        Vec3 cam = entityRenderDispatcher.camera.getPosition();
        Vec3 origin = entity.getPosition(partialTick);
        float cx = (float) (cam.x - origin.x), cy = (float) (cam.y - origin.y), cz = (float) (cam.z - origin.z);
        Matrix4f m = pose.last().pose();

        // Grouped by texture: each getBuffer() switch flushes the shared buffer.
        if (age < BEAM_END) renderMarker(buffers.getBuffer(OrbitalRenderTypes.glow(MARKER)), m, age, radius);
        if (age < CHARGE_END + 2) renderRings(buffers.getBuffer(OrbitalRenderTypes.glow(RING)), m, age);
        float power = beamPower(age);
        if (age < CHARGE_END + 2 || power > 0) renderBeamLayers(buffers.getBuffer(OrbitalRenderTypes.glow(BEAM)), m, age, cx, cz);
        if (power > 0) {
            cylinder(buffers.getBuffer(OrbitalRenderTypes.glow(SWIRL)), m, 1.1f * power, beamTip(age), BEAM_TOP, 3f, age * 0.04f,
                    1f / 6f, age * 0.3f, 0.6f, 0.95f, 1f, 0.6f);
        }
        if (age < BEAM_END + 10f) renderSprites(buffers.getBuffer(OrbitalRenderTypes.glow(GLOW)), pose, age, radius);
        if (age >= BEAM_END) renderDome(buffers.getBuffer(OrbitalRenderTypes.glow(DOME)), m, age, radius, cx, cy, cz);
        if (age >= BEAM_LAND) renderShockwaves(buffers.getBuffer(OrbitalRenderTypes.glow(SHOCKWAVE)), m, age, radius);
    }

    // ---- charge ------------------------------------------------------------------------------

    private void renderMarker(VertexConsumer vc, Matrix4f m, float age, float radius) {
        float a = smoothstep(0f, 10f, age) * (1f - smoothstep(BEAM_END - 8f, BEAM_END, age));
        float pulse = 0.55f + 0.45f * Mth.square(Mth.sin(age * 0.25f));
        flatQuad(vc, m, 0.15f, radius, age * 0.6f, 1f, 1f, 1f, a * pulse);          // blast zone
        flatQuad(vc, m, 0.2f, 3.5f, -age * 4f, 1f, 1f, 1f, a * (0.6f + 0.4f * pulse)); // aim reticle
    }

    private void renderRings(VertexConsumer vc, Matrix4f m, float age) {
        for (int i = 0; i < RING_COUNT; i++) {
            if (!OrbitalTimeline.ring(i, age, ring)) continue;
            // rings whiten as they converge into the core
            float w = smoothstep(CHARGE_END - 20f, CHARGE_END, age);
            float r = Mth.lerp(w, RING_TINT[i * 3], 1f), g = Mth.lerp(w, RING_TINT[i * 3 + 1], 1f), b = Mth.lerp(w, RING_TINT[i * 3 + 2], 1f);
            float in = Math.max(0f, ring.radius - ring.width / 2), out = ring.radius + ring.width / 2;
            annulus(vc, m, in, out, ring.direction * age * 0.01f, false, r, g, b, ring.alpha, ring.alpha);
        }
    }

    // ---- beam (and everything else on the beam texture) -----------------------------------------

    private void renderBeamLayers(VertexConsumer vc, Matrix4f m, float age, float cx, float cz) {
        // ring halos: soft glow bands (beam texture with U across the band)
        for (int i = 0; i < RING_COUNT && age < CHARGE_END + 2; i++) {
            if (!OrbitalTimeline.ring(i, age, ring)) continue;
            float halo = ring.width * 2.2f;
            annulus(vc, m, Math.max(0f, ring.radius - halo), ring.radius + halo, age * 0.02f, true,
                    RING_TINT[i * 3], RING_TINT[i * 3 + 1], RING_TINT[i * 3 + 2], ring.alpha * 0.35f, ring.alpha * 0.35f);
        }
        // red guide laser from the core to the target while charging
        if (age > 25f && age < CHARGE_END) {
            float flicker = 0.35f + 0.25f * Mth.sin(age * 3.1f) * Mth.sin(age * 1.7f);
            ribbon(vc, m, cx, cz, 0f, FOCUS_HEIGHT, 0.18f, 1f, 0.25f, 0.2f, flicker, flicker, -age * 0.2f, 0.1f);
        }
        float power = beamPower(age);
        if (power <= 0f) return;
        float tip = beamTip(age), fadeStart = Mth.lerp(0.7f, tip, BEAM_TOP), scroll = age * 0.35f; // +V scroll: pattern flows down the beam
        float pulse = 1f + 0.15f * Mth.sin(age * 2.1f);
        // three billboard layers: white core, cyan glow, wide blue haze; fading out toward the sky
        beamLayer(vc, m, cx, cz, tip, fadeStart, 1.6f * power * pulse, 1f, 1f, 1f, 1f, scroll);
        beamLayer(vc, m, cx, cz, tip, fadeStart, 4.2f * power * (1f + 0.1f * Mth.sin(age * 1.3f + 1f)), 0.45f, 0.9f, 1f, 0.8f, scroll * 0.7f);
        beamLayer(vc, m, cx, cz, tip, fadeStart, 9f * power, 0.25f, 0.5f, 1f, 0.38f, scroll * 0.4f);
        // outer filament shell
        cylinder(vc, m, 2.4f * power, tip, BEAM_TOP, 6f, -age * 0.02f, 1f / 10f, scroll * 0.5f, 0.3f, 0.6f, 1f, 0.28f);
    }

    private void beamLayer(VertexConsumer vc, Matrix4f m, float cx, float cz, float y0, float yFade, float width,
                           float r, float g, float b, float a, float scroll) {
        ribbon(vc, m, cx, cz, y0, yFade, width, r, g, b, a, a, scroll, 1f / 8f);
        ribbon(vc, m, cx, cz, yFade, BEAM_TOP, width, r, g, b, a, 0f, scroll, 1f / 8f);
    }

    // ---- glow sprites --------------------------------------------------------------------------

    private void renderSprites(VertexConsumer vc, PoseStack pose, float age, float radius) {
        float core = coreSize(age);
        if (core > 0f) {
            sprite(vc, pose, FOCUS_HEIGHT, core * 2.4f, age * 2f, 0.4f, 0.85f, 1f, 0.6f);
            sprite(vc, pose, FOCUS_HEIGHT, core, -age * 3f, 1f, 1f, 1f, 1f);
        }
        float power = beamPower(age);
        if (power > 0f && age >= BEAM_LAND - 1) {
            float land = 10f * (float) Math.exp(-(age - BEAM_LAND) / 3f);
            float size = (6f + 1.5f * Mth.sin(age * 1.9f)) * power + land;
            sprite(vc, pose, 1f, size * 1.6f, age * 5f, 0.35f, 0.7f, 1f, 0.55f);
            sprite(vc, pose, 1f, size, -age * 7f, 0.85f, 0.97f, 1f, 0.95f);
        }
        // the impact point swells while the beam collapses, then bursts into the dome
        if (age > BEAM_END - 10f && age < BEAM_END + 10f) {
            float s = age < BEAM_END ? smoothstep(BEAM_END - 10f, BEAM_END, age) : 1f - (age - BEAM_END) / 10f;
            sprite(vc, pose, 1f, (4f + radius * 1.3f * s) * s, age * 4f, 1f, 1f, 1f, s);
        }
    }

    // ---- dome ----------------------------------------------------------------------------------

    private void renderDome(VertexConsumer vc, Matrix4f m, float age, float maxRadius, float cx, float cy, float cz) {
        float r = domeRadius(age, maxRadius), alpha = domeAlpha(age);
        if (r <= 0f || alpha <= 0f) return;
        float cool = smoothstep(BEAM_END, BEAM_END + 10f, age); // white-hot burst cooling to cyan
        float cr = Mth.lerp(cool, 1f, 0.45f), cg = Mth.lerp(cool, 1f, 0.85f), cb = 1f;
        float vScroll = age * 0.01f;
        for (int i = 0; i < DOME_STACKS; i++) {
            float lat0 = Mth.PI * (i / (float) DOME_STACKS - 0.5f), lat1 = Mth.PI * ((i + 1) / (float) DOME_STACKS - 0.5f);
            for (int j = 0; j < DOME_SLICES; j++) {
                float lon0 = Mth.TWO_PI * j / DOME_SLICES, lon1 = Mth.TWO_PI * (j + 1) / DOME_SLICES;
                float u0 = j * 12f / DOME_SLICES, u1 = (j + 1) * 12f / DOME_SLICES;
                float v0 = i * 6f / DOME_STACKS + vScroll, v1 = (i + 1) * 6f / DOME_STACKS + vScroll;
                domeVertex(vc, m, r, lat0, lon0, u0, v0, cx, cy, cz, cr, cg, cb, alpha);
                domeVertex(vc, m, r, lat0, lon1, u1, v0, cx, cy, cz, cr, cg, cb, alpha);
                domeVertex(vc, m, r, lat1, lon1, u1, v1, cx, cy, cz, cr, cg, cb, alpha);
                domeVertex(vc, m, r, lat1, lon0, u0, v1, cx, cy, cz, cr, cg, cb, alpha);
            }
        }
    }

    /** Sphere vertex with CPU fresnel: transparent where seen face-on, bright at the rim. */
    private static void domeVertex(VertexConsumer vc, Matrix4f m, float r, float lat, float lon, float u, float v,
                                   float cx, float cy, float cz, float cr, float cg, float cb, float alpha) {
        float nx = Mth.cos(lat) * Mth.cos(lon), ny = Mth.sin(lat), nz = Mth.cos(lat) * Mth.sin(lon);
        float x = nx * r, y = ny * r, z = nz * r;
        float vx = x - cx, vy = y - cy, vz = z - cz;
        float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
        float facing = len < 1e-3f ? 1f : Math.abs((nx * vx + ny * vy + nz * vz) / len);
        float rim = (float) Math.pow(1f - facing, 2.2f);
        vert(vc, m, x, y, z, cr, cg, cb, alpha * (0.08f + 0.92f * rim), u, v);
    }

    private void renderShockwaves(VertexConsumer vc, Matrix4f m, float age, float radius) {
        // beam landing scorch ring
        if (age >= BEAM_LAND && age < BEAM_LAND + 12f) {
            float t = (age - BEAM_LAND) / 12f, s = 2f + 14f * easeOut(t);
            flatAnnulus(vc, m, 0.3f, s - 3f, s, 0.8f, 0.95f, 1f, 1f - t);
        }
        if (age < BEAM_END || age >= FADE_END) return;
        float r = domeRadius(age, radius), alpha = domeAlpha(age);
        flatAnnulus(vc, m, 0.15f, r - 2.5f, r + 0.3f, 0.6f, 0.95f, 1f, alpha);  // dome edge glow on the ground
        if (age < BEAM_END + 30f) {                                              // fast ground shockwave
            float t = (age - BEAM_END) / 30f, s = 1.7f * radius * easeOut(t), w = 4f + 0.1f * s;
            flatAnnulus(vc, m, 0.4f, s - w, s, 1f, 0.95f, 0.85f, (float) Math.pow(1f - t, 1.5f));
        }
    }

    // ---- geometry helpers ----------------------------------------------------------------------

    /**
     * Band of the current {@code ring} from {@code in} to {@code out} (ring transform from OrbitalTimeline.ringPoint).
     * {@code radialU}: U runs across the band (beam texture glow); otherwise U runs around it.
     */
    private void annulus(VertexConsumer vc, Matrix4f m, float in, float out, float uOffset, boolean radialU,
                         float r, float g, float b, float aIn, float aOut) {
        for (int s = 0; s < RING_SEGMENTS; s++) {
            float ang0 = 360f * s / RING_SEGMENTS, ang1 = 360f * (s + 1) / RING_SEGMENTS;
            float t0 = s * 4f / RING_SEGMENTS + uOffset, t1 = (s + 1) * 4f / RING_SEGMENTS + uOffset;
            OrbitalTimeline.ringPoint(ring, ang0, in, p0);
            OrbitalTimeline.ringPoint(ring, ang1, in, p1);
            if (radialU) {
                vert(vc, m, p0[0], p0[1], p0[2], r, g, b, aIn, 0f, t0);
                vert(vc, m, p1[0], p1[1], p1[2], r, g, b, aIn, 0f, t1);
            } else {
                vert(vc, m, p0[0], p0[1], p0[2], r, g, b, aIn, t0, 0f);
                vert(vc, m, p1[0], p1[1], p1[2], r, g, b, aIn, t1, 0f);
            }
            OrbitalTimeline.ringPoint(ring, ang1, out, p1);
            OrbitalTimeline.ringPoint(ring, ang0, out, p0);
            if (radialU) {
                vert(vc, m, p1[0], p1[1], p1[2], r, g, b, aOut, 1f, t1);
                vert(vc, m, p0[0], p0[1], p0[2], r, g, b, aOut, 1f, t0);
            } else {
                vert(vc, m, p1[0], p1[1], p1[2], r, g, b, aOut, t1, 1f);
                vert(vc, m, p0[0], p0[1], p0[2], r, g, b, aOut, t0, 1f);
            }
        }
    }

    /** Horizontal ring at height {@code y}; V goes from the inner (0) to the outer (1) edge. */
    private static void flatAnnulus(VertexConsumer vc, Matrix4f m, float y, float in, float out, float r, float g, float b, float a) {
        if (a <= 0f || out <= 0f) return;
        in = Math.max(0f, in);
        for (int s = 0; s < RING_SEGMENTS; s++) {
            float ang0 = Mth.TWO_PI * s / RING_SEGMENTS, ang1 = Mth.TWO_PI * (s + 1) / RING_SEGMENTS;
            float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0), c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
            float u0 = s * 8f / RING_SEGMENTS, u1 = (s + 1) * 8f / RING_SEGMENTS;
            vert(vc, m, c0 * in, y, s0 * in, r, g, b, a, u0, 0f);
            vert(vc, m, c1 * in, y, s1 * in, r, g, b, a, u1, 0f);
            vert(vc, m, c1 * out, y, s1 * out, r, g, b, a, u1, 1f);
            vert(vc, m, c0 * out, y, s0 * out, r, g, b, a, u0, 1f);
        }
    }

    /** Ground decal of half-size {@code half}, rotated by {@code angleDeg}. */
    private static void flatQuad(VertexConsumer vc, Matrix4f m, float y, float half, float angleDeg, float r, float g, float b, float a) {
        float rad = angleDeg * Mth.DEG_TO_RAD, c = Mth.cos(rad) * half, s = Mth.sin(rad) * half;
        vert(vc, m, -c + s, y, -s - c, r, g, b, a, 0f, 0f);
        vert(vc, m, c + s, y, s - c, r, g, b, a, 1f, 0f);
        vert(vc, m, c - s, y, s + c, r, g, b, a, 1f, 1f);
        vert(vc, m, -c - s, y, -s + c, r, g, b, a, 0f, 1f);
    }

    /** Vertical quad on the beam axis, turned toward the camera around Y; U across, V along (scrolling). */
    private static void ribbon(VertexConsumer vc, Matrix4f m, float cx, float cz, float y0, float y1, float width,
                               float r, float g, float b, float a0, float a1, float vScroll, float vScale) {
        float len = Mth.sqrt(cx * cx + cz * cz);
        float nx = len < 1e-4f ? 1f : -cz / len, nz = len < 1e-4f ? 0f : cx / len;
        float hx = nx * width / 2, hz = nz * width / 2;
        float v0 = y0 * vScale + vScroll, v1 = y1 * vScale + vScroll;
        vert(vc, m, -hx, y0, -hz, r, g, b, a0, 0f, v0);
        vert(vc, m, hx, y0, hz, r, g, b, a0, 1f, v0);
        vert(vc, m, hx, y1, hz, r, g, b, a1, 1f, v1);
        vert(vc, m, -hx, y1, -hz, r, g, b, a1, 0f, v1);
    }

    private static void cylinder(VertexConsumer vc, Matrix4f m, float radius, float y0, float y1, float uRepeat, float uOffset,
                                 float vScale, float vOffset, float r, float g, float b, float a) {
        float fade = Mth.lerp(0.7f, y0, y1);
        for (int s = 0; s < BEAM_SEGMENTS; s++) {
            float ang0 = Mth.TWO_PI * s / BEAM_SEGMENTS, ang1 = Mth.TWO_PI * (s + 1) / BEAM_SEGMENTS;
            float x0 = Mth.cos(ang0) * radius, z0 = Mth.sin(ang0) * radius, x1 = Mth.cos(ang1) * radius, z1 = Mth.sin(ang1) * radius;
            float u0 = s * uRepeat / BEAM_SEGMENTS + uOffset, u1 = (s + 1) * uRepeat / BEAM_SEGMENTS + uOffset;
            cylinderQuad(vc, m, x0, z0, x1, z1, y0, fade, u0, u1, vScale, vOffset, r, g, b, a, a);
            cylinderQuad(vc, m, x0, z0, x1, z1, fade, y1, u0, u1, vScale, vOffset, r, g, b, a, 0f);
        }
    }

    private static void cylinderQuad(VertexConsumer vc, Matrix4f m, float x0, float z0, float x1, float z1, float y0, float y1,
                                     float u0, float u1, float vScale, float vOffset, float r, float g, float b, float a0, float a1) {
        float v0 = y0 * vScale + vOffset, v1 = y1 * vScale + vOffset;
        vert(vc, m, x0, y0, z0, r, g, b, a0, u0, v0);
        vert(vc, m, x1, y0, z1, r, g, b, a0, u1, v0);
        vert(vc, m, x1, y1, z1, r, g, b, a1, u1, v1);
        vert(vc, m, x0, y1, z0, r, g, b, a1, u0, v1);
    }

    /** Camera-facing glow sprite on the beam axis at height {@code y}, {@code size} = half extent. */
    private void sprite(VertexConsumer vc, PoseStack pose, float y, float size, float rollDeg, float r, float g, float b, float a) {
        if (size <= 0f || a <= 0f) return;
        pose.pushPose();
        pose.translate(0f, y, 0f);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        Matrix4f m = pose.last().pose();
        vert(vc, m, -size, -size, 0f, r, g, b, a, 0f, 1f);
        vert(vc, m, size, -size, 0f, r, g, b, a, 1f, 1f);
        vert(vc, m, size, size, 0f, r, g, b, a, 1f, 0f);
        vert(vc, m, -size, size, 0f, r, g, b, a, 0f, 0f);
        pose.popPose();
    }

    private static void vert(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        vc.vertex(m, x, y, z).color(Mth.clamp(r, 0f, 1f), Mth.clamp(g, 0f, 1f), Mth.clamp(b, 0f, 1f), Mth.clamp(a, 0f, 1f)).uv(u, v).endVertex();
    }
}
