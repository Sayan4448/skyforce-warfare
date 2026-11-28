package com.craftostudio.skyforce.space.mothership.client;

import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.space.blackhole.client.FxTextures;
import com.craftostudio.skyforce.space.mothership.MothershipTimeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The mothership cinematic's space scene, on the ship's clock: deep space with the small blue Minecraft planet far
 * ahead; a dark vortex tears open (purple / green rim), and the gigantic ship comes out of it, rushes past the camera and
 * heads for the planet.
 * <p>Space frame (arbitrary units, about blocks): portal at the origin facing -Z (toward the camera side and the
 * planet), the planet 1400 away along -Z. Same drawing rules as the orbital scene: each object at (object - camera), the
 * view pose holding the camera rotation only.
 */
public final class MothershipSpaceScene implements SceneRenderer {
    static final Vector3f PORTAL = new Vector3f(0.0f, 0.0f, 0.0f);
    static final Vector3f PLANET = new Vector3f(60.0f, -140.0f, -1500.0f);
    static final float PLANET_RADIUS = 380.0f;
    static final Vector3f SUN = new Vector3f(0.6f, 0.45f, 0.65f).normalize();
    /** Ship flight start (behind the portal, hidden) and its run toward the planet. */
    static final float EMERGE_START = MothershipTimeline.OPEN_END, EMERGE_SPAN = 42.0f;

    private final MothershipVisuals.Ship ship;
    private final Vector3f sunView = new Vector3f();
    private float camX, camY, camZ;

    public MothershipSpaceScene(MothershipVisuals.Ship ship) {
        this.ship = ship;
    }

    float time(float partialTick) {
        return ship.clock.render(partialTick);
    }

    /** Ship centre in the scene at time {@code t}: behind the portal, then out along -Z, faster and faster. */
    static Vector3f shipAt(float t, float width) {
        float u = Mth.clamp((t - EMERGE_START) / EMERGE_SPAN, 0.0f, 1.0f);
        float z = width * 0.7f - 1150.0f * u * u - 40.0f * u;
        float y = -60.0f * u * u;
        return new Vector3f(8.0f * u, y, z);
    }

    @Override
    public void render(PoseStack view, MultiBufferSource.BufferSource buffers, CameraState cam, float partialTick) {
        float t = time(partialTick);
        camX = (float) cam.x;
        camY = (float) cam.y;
        camZ = (float) cam.z;
        Matrix4f m = view.last().pose();
        sunView.set(SUN);
        view.last().normal().transform(sunView);
        float w = ship.width();

        // backdrop, planet (opaque), then the ship, then the portal (hides the part still behind it), then light
        stars(buffers.getBuffer(CinemaRenderTypes.backdrop(FxTextures.STARS)), m);
        planet(buffers.getBuffer(CinemaRenderTypes.solid(FxTextures.WHITE)), m, t);
        BBModel model = MothershipModel.model();
        Vector3f s = shipAt(t, w);
        if (t > EMERGE_START - 2.0f) {
            if (model != null) {
                view.pushPose();
                view.translate(s.x - camX, s.y - camY, s.z - camZ);
                view.mulPose(Axis.YP.rotationDegrees(180.0f)); // nose (+Z) toward -Z, the planet
                view.mulPose(Axis.ZP.rotationDegrees(6.0f * Mth.sin(t * 0.06f)));
                MothershipModel.renderScene(model, view, buffers, w, t, sunView);
                view.popPose();
            } else {
                fallbackShip(buffers, view, s, w, t);
            }
        }
        buffers.endBatch(); // opaque first
        portal(buffers, view, t, w);
        glows(buffers, view, t, s, w);
    }

    private void stars(VertexConsumer vc, Matrix4f m) {
        int stacks = 16, slices = 32;
        float r = 20000.0f;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                for (int k = 0; k < 4; k++) {
                    int si = i + (k == 2 || k == 3 ? 1 : 0), sj = j + (k == 1 || k == 2 ? 1 : 0);
                    float lat = Mth.PI * (0.5f - si / (float) stacks), lon = Mth.TWO_PI * sj / slices;
                    float nx = Mth.cos(lat) * Mth.cos(lon), ny = Mth.sin(lat), nz = Mth.cos(lat) * Mth.sin(lon);
                    vert(vc, m, nx * r, ny * r, nz * r, 0.85f, 0.88f, 1.0f, 1.0f, sj / (float) slices * 2.0f, si / (float) stacks);
                }
            }
        }
    }

    /**
     * The small blue Minecraft planet: blocky continents (the colour of each quad picked from a coarse grid of the
     * surface), oceans, ice caps, lit by the sun.
     */
    private void planet(VertexConsumer vc, Matrix4f m, float t) {
        int stacks = 48, slices = 96;
        float r = PLANET_RADIUS, spin = t * 0.0006f;
        float[] col = new float[3];
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                float latC = Mth.PI * (0.5f - (i + 0.5f) / stacks), lonC = Mth.TWO_PI * (j + 0.5f) / slices + spin;
                surface(latC, lonC, col);
                for (int k = 0; k < 4; k++) {
                    int si = i + (k == 2 || k == 3 ? 1 : 0), sj = j + (k == 1 || k == 2 ? 1 : 0);
                    float lat = Mth.PI * (0.5f - si / (float) stacks), lon = Mth.TWO_PI * sj / slices + spin;
                    float nx = Mth.cos(lat) * Mth.cos(lon), ny = Mth.sin(lat), nz = Mth.cos(lat) * Mth.sin(lon);
                    float lit = 0.06f + 0.94f * smooth(-0.1f, 0.45f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
                    vert(vc, m, PLANET.x + nx * r - camX, PLANET.y + ny * r - camY, PLANET.z + nz * r - camZ,
                            col[0] * lit, col[1] * lit, col[2] * lit, 1.0f, 0.5f, 0.5f);
                }
            }
        }
    }

    /** Colour of the surface cell around (lat, lon): ice, land (grass, sand), ocean. */
    private static void surface(float lat, float lon, float[] out) {
        if (Math.abs(lat) > 1.25f) {
            out[0] = 0.92f;
            out[1] = 0.95f;
            out[2] = 1.0f;
            return;
        }
        int gx = Mth.floor(lon * 4.0f), gy = Mth.floor(lat * 4.0f);
        float n = hash(gx, gy) * 0.6f + hash(gx / 2, gy / 2) * 0.4f;
        if (n > 0.62f) {
            boolean sand = n < 0.66f;
            out[0] = sand ? 0.85f : 0.33f;
            out[1] = sand ? 0.8f : 0.62f;
            out[2] = sand ? 0.5f : 0.24f;
        } else {
            float deep = 0.75f + 0.25f * hash(gx * 3 + 1, gy * 5 + 2);
            out[0] = 0.12f * deep;
            out[1] = 0.32f * deep;
            out[2] = 0.85f * deep;
        }
    }

    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535.0f;
    }

    /** No model: a dark saucer of stacked discs. */
    private void fallbackShip(MultiBufferSource.BufferSource buffers, PoseStack view, Vector3f s, float w, float t) {
        VertexConsumer vc = buffers.getBuffer(BombRenderTypes.smoke(FxTextures.BOMB_DISC));
        Matrix4f m = view.last().pose();
        disc(vc, m, s.x, s.y, s.z, w * 0.5f, 0.22f, 0.24f, 0.28f);
        disc(vc, m, s.x, s.y + w * 0.05f, s.z, w * 0.36f, 0.3f, 0.32f, 0.36f);
        disc(vc, m, s.x, s.y - w * 0.05f, s.z, w * 0.32f, 0.16f, 0.17f, 0.2f);
    }

    private void disc(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float cr, float cg, float cb) {
        vert(vc, m, x - r - camX, y - camY, z - r - camZ, cr, cg, cb, 1.0f, 0.0f, 0.0f);
        vert(vc, m, x - r - camX, y - camY, z + r - camZ, cr, cg, cb, 1.0f, 0.0f, 1.0f);
        vert(vc, m, x + r - camX, y - camY, z + r - camZ, cr, cg, cb, 1.0f, 1.0f, 1.0f);
        vert(vc, m, x + r - camX, y - camY, z - r - camZ, cr, cg, cb, 1.0f, 1.0f, 0.0f);
    }

    /** The vortex: vertical disc facing -Z, tearing open like the world portal. */
    private void portal(MultiBufferSource.BufferSource buffers, PoseStack view, float t, float w) {
        float open = MothershipTimeline.portalOpen(t);
        if (open <= 0.0f) return;
        float R = MothershipTimeline.portalRadius(w) * 1.1f;
        float sx = R * MothershipVisuals.backOut(Mth.clamp(open * 1.6f, 0.0f, 1.0f));
        float sy = R * MothershipTimeline.smooth(open * 1.6f - 0.6f);
        if (sx < 0.05f || sy < 0.05f) return;
        ResourceLocation vortex = FxTextures.or(FxTextures.PORTAL_VORTEX, FxTextures.BOMB_SWIRL);
        Matrix4f m = view.last().pose();
        // an opaque dark disc first: whatever is still behind the portal stays hidden
        quad(buffers.getBuffer(BombRenderTypes.smoke(FxTextures.BOMB_DISC)), m, sx * 0.98f, sy * 0.98f, 0.0f, 0.0f, 0.05f, 0.01f, 0.08f, 0.98f);
        quad(buffers.getBuffer(BombRenderTypes.smoke(vortex)), m, sx, sy, t * 0.05f, -0.2f, 0.07f, 0.02f, 0.11f, 0.97f);
        quad(buffers.getBuffer(BombRenderTypes.smoke(FxTextures.BOMB_DISC)), m, sx * 0.55f, sy * 0.55f, 0.0f, -0.5f, 0.0f, 0.0f, 0.0f, 0.92f);
        quad(buffers.getBuffer(CinemaRenderTypes.glow(vortex)), m, sx * 1.05f, sy * 1.05f, -t * 0.07f, -1.0f, 0.55f, 0.2f, 1.0f, 0.55f);
        quad(buffers.getBuffer(CinemaRenderTypes.glow(vortex)), m, sx * 0.85f, sy * 0.85f, t * 0.11f, -1.5f, 0.25f, 1.0f, 0.45f, 0.35f);
        // rim: an ellipse of ring band quads
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.glow(FxTextures.BOMB_RING));
        float pulse = 0.5f + 0.5f * Mth.sin(t * 0.3f);
        int segs = 72;
        for (int k = 0; k < segs; k++) {
            float a0 = Mth.TWO_PI * k / segs, a1 = Mth.TWO_PI * (k + 1) / segs;
            for (int ring = 0; ring < 2; ring++) {
                float in = ring == 0 ? 0.9f : 1.02f, out = ring == 0 ? 1.08f : 1.16f;
                float r = ring == 0 ? 0.75f : 0.3f, g = ring == 0 ? 0.3f : 1.0f, b = ring == 0 ? 1.0f : 0.5f;
                float a = ring == 0 ? 0.85f * (0.6f + 0.4f * pulse) : 0.6f * (1.0f - 0.5f * pulse);
                float v0 = k * 8.0f / segs + t * 0.04f * (ring == 0 ? 1 : -1), v1 = v0 + 8.0f / segs;
                vert(vc, m, ellipse(a0, in, sx, true) - camX, ellipse(a0, in, sy, false) - camY, -2.0f - camZ, r, g, b, a, 0.0f, v0);
                vert(vc, m, ellipse(a0, out, sx, true) - camX, ellipse(a0, out, sy, false) - camY, -2.0f - camZ, r, g, b, a, 1.0f, v0);
                vert(vc, m, ellipse(a1, out, sx, true) - camX, ellipse(a1, out, sy, false) - camY, -2.0f - camZ, r, g, b, a, 1.0f, v1);
                vert(vc, m, ellipse(a1, in, sx, true) - camX, ellipse(a1, in, sy, false) - camY, -2.0f - camZ, r, g, b, a, 0.0f, v1);
            }
        }
    }

    private static float ellipse(float a, float k, float size, boolean x) {
        return (x ? Mth.cos(a) : Mth.sin(a)) * k * size;
    }

    /** A quad in the portal plane (z = {@code dz} in front of it), whole texture, UV turned by {@code rot}. */
    private void quad(VertexConsumer vc, Matrix4f m, float sx, float sy, float rot, float dz, float r, float g, float b, float a) {
        float c = Mth.cos(rot) * 0.5f, s = Mth.sin(rot) * 0.5f;
        for (int k = 0; k < 4; k++) {
            float i = (k == 1 || k == 2) ? 1.0f : -1.0f, j = (k >= 2) ? 1.0f : -1.0f;
            vert(vc, m, PORTAL.x + sx * i - camX, PORTAL.y + sy * j - camY, PORTAL.z + dz - camZ, r, g, b, a,
                    0.5f + c * i - s * j, 0.5f + s * i + c * j);
        }
    }

    /** Sun flare, core glow under the ship, the closing / opening flash. */
    private void glows(MultiBufferSource.BufferSource buffers, PoseStack view, float t, Vector3f s, float w) {
        VertexConsumer vc = buffers.getBuffer(CinemaRenderTypes.glow(FxTextures.FLARE));
        Vector3f sun = new Vector3f(SUN).mul(9000.0f).add(camX, camY, camZ);
        sprite(vc, view, sun.x, sun.y, sun.z, 700.0f, 0.0f, 1.0f, 0.95f, 0.85f, 0.9f);
        if (t > EMERGE_START - 2.0f) {
            float pulse = 1.0f + 0.15f * Mth.sin(t * 0.7f);
            sprite(vc, view, s.x, s.y - w * 0.1f, s.z, w * 0.12f * pulse, t * 2.0f, 0.4f, 1.0f, 0.55f, 0.7f);
        }
        float open = MothershipTimeline.portalOpen(t);
        if (open > 0.0f && open < 1.0f) {
            sprite(vc, view, PORTAL.x, PORTAL.y, PORTAL.z - 3.0f, MothershipTimeline.portalRadius(w) * 0.6f * open, t, 0.8f, 0.5f, 1.0f, 0.5f * (1.0f - open));
        }
    }

    private void sprite(VertexConsumer vc, PoseStack view, float x, float y, float z, float size, float rollDeg,
                        float r, float g, float b, float a) {
        if (size <= 0.0f || a <= 0.005f) return;
        Quaternionf inverse = view.last().pose().getNormalizedRotation(new Quaternionf()).conjugate();
        view.pushPose();
        view.translate(x - camX, y - camY, z - camZ);
        view.mulPose(inverse);
        view.mulPose(Axis.ZP.rotationDegrees(rollDeg));
        Matrix4f m = view.last().pose();
        vert(vc, m, -size, -size, 0.0f, r, g, b, a, 0.0f, 1.0f);
        vert(vc, m, size, -size, 0.0f, r, g, b, a, 1.0f, 1.0f);
        vert(vc, m, size, size, 0.0f, r, g, b, a, 1.0f, 0.0f);
        vert(vc, m, -size, size, 0.0f, r, g, b, a, 0.0f, 0.0f);
        view.popPose();
    }

    private static void vert(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        vc.vertex(m, x, y, z).color(Mth.clamp(r, 0.0f, 1.0f), Mth.clamp(g, 0.0f, 1.0f), Mth.clamp(b, 0.0f, 1.0f), Mth.clamp(a, 0.0f, 1.0f))
                .uv(u, v).endVertex();
    }

    private static float smooth(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }
}
