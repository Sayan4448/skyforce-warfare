package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CameraState;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.craftostudio.skyforce.cinema.client.SceneRenderer;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.function.Function;

import static com.craftostudio.skyforce.orbital.OrbitalTimeline.smoothstep;

/**
 * The orbital cinematic's space scene (V5): Jupiter with a wide tilted ring, two moons, and far away a small blue
 * Minecraft planet made of blocks. On the ring an energy core is born from sparks, races around Jupiter along the ring's
 * dark gap lap after lap, faster and faster with a light trail, then leaves the ring on its tangent and shoots into the
 * blue planet. Everything is a function of the strike's age {@code T} (ticks), so the scene stays in step with the real
 * strike: the core hits the blue planet at {@link OrbitalTimeline#BEAM_LAND}, when the beam lands in the world.
 * <p>
 * Space frame (units, about blocks): Jupiter at the origin, radius 1000. The ring plane (and the planet's equator) is
 * tilted 15 degrees about Z: normal {@link #N}, plane axes {@link #U1} (ring angle 0) and {@link #U2} (+Z, ring angle 90).
 * The core is released at ring angle 0, so it leaves along +Z and the blue planet sits on that line, about 25 000 out.
 * <p>
 * {@code docs/orbital-v5-preview.py} ray-traces the same layout, core path and cameras for framing checks: keep the
 * constants in sync.
 */
public final class SpaceScene implements SceneRenderer {
    // ---- layout ---------------------------------------------------------------------------------------
    static final float JUPITER_RADIUS = 1000f;
    static final float RING_INNER = 1.30f * JUPITER_RADIUS, RING_OUTER = 2.35f * JUPITER_RADIUS;
    /** The core's race track: the dark gap of the ring (texture U 0.55 to 0.62). */
    static final float TRACK = RING_INNER + (RING_OUTER - RING_INNER) * 0.585f;
    private static final float TILT = (float) Math.toRadians(15.0);
    /** Ring normal (and Jupiter's pole); U1 / U2: the ring plane axes. */
    static final Vector3f N = new Vector3f((float) -Math.sin(TILT), (float) Math.cos(TILT), 0f);
    static final Vector3f U1 = new Vector3f((float) Math.cos(TILT), (float) Math.sin(TILT), 0f);
    static final Vector3f U2 = new Vector3f(0f, 0f, 1f);
    /** Toward the sun: behind and left of the wide camera, so the ring's lit face and Jupiter's day side face it. */
    static final Vector3f SUN = new Vector3f(0.5f, 0.5f, -0.7f).normalize();
    /** Jupiter's poles: rotated like the ring, so the belts run parallel to it. */
    private static final Matrix3f PLANET_AXIS = new Matrix3f().rotateZ(TILT);
    private static final Vector3f MOON_IO = new Vector3f(-3600f, 700f, 5200f), MOON_EUROPA = new Vector3f(5200f, 1900f, 9800f);

    // ---- core timeline (strike age, ticks) ----------------------------------------------------------
    /** Sparks gather from age 0; the core is fully born at CORE_BORN and starts racing at RACE_START. */
    static final float CORE_BORN = 11f, RACE_START = 12f;
    /** Leaves the ring (ring angle 0) and flies straight on; hits the blue planet when the beam lands in the world. */
    static final float RELEASE = 54f, IMPACT = OrbitalTimeline.BEAM_LAND;
    /** Laps between RACE_START and RELEASE (a quarter more than 7: it is born on the near side of the ring). */
    static final float LAPS = 7.25f;
    private static final float RACE = RELEASE - RACE_START;
    /** Angular speed grows as e^(GROWTH u): the last lap is 3.5 times faster than the first (about 12 then 3.2 ticks). */
    private static final double GROWTH = Math.log(3.5) / RACE;
    private static final float STEP = 0.05f;
    /** Integral of the speed profile on a STEP grid (Simpson per step). */
    private static final float[] RACED;
    private static final float THETA_START = (float) (-2.0 * Math.PI * LAPS);
    /** Speed along the track when released, units per tick (the straight flight keeps it). */
    static final float EXIT_SPEED;
    /**
     * Birth point, release point, the blue planet's centre, the hit point on it and the flight direction. The hit point
     * faces both Jupiter and the impact camera (normal {@link #HIT_NORMAL}), so the strike lands on the face the camera
     * sees; the flight aims at it, less than a degree off the ring's tangent.
     */
    static final Vector3f P_START, P_EXIT, BLUE, HIT, EXIT_DIR;
    static final Vector3f HIT_NORMAL = new Vector3f(U2).mul(-0.3f).add(U1.x * 0.9f, U1.y * 0.9f, U1.z * 0.9f)
            .add(N.x * 0.3f, N.y * 0.3f, N.z * 0.3f).normalize();
    /** Two unit vectors across HIT_NORMAL (the shockwave runs over the planet around it). */
    private static final Vector3f HIT_T1 = new Vector3f(HIT_NORMAL).cross(N).normalize(),
            HIT_T2 = new Vector3f(HIT_NORMAL).cross(HIT_T1).normalize();
    static final float BLUE_RADIUS = 260f;
    private static final float CORE_SIZE = 70f;
    /** Trail length in ticks of the core's path: its length on screen grows with the speed. */
    private static final float TRAIL_TICKS = 2f;
    private static final int TRAIL_POINTS = 40;

    static {
        int n = Math.round(RACE / STEP);
        RACED = new float[n + 1];
        double acc = 0;
        for (int i = 0; i < n; i++) {
            double a = i * STEP, b = (i + 1) * STEP;
            acc += (profile(a) + 4 * profile((a + b) / 2) + profile(b)) / 6 * STEP;
            RACED[i + 1] = (float) acc;
        }
        EXIT_SPEED = (float) (2 * Math.PI * LAPS * profile(RACE) / RACED[n] * TRACK);
        P_START = ringPoint(THETA_START, TRACK, new Vector3f());
        P_EXIT = new Vector3f(U1).mul(TRACK);
        // the planet sits on the tangent line, at the distance that puts the hit point one flight time away
        double flight = EXIT_SPEED * (IMPACT - RELEASE), cosine = U2.dot(HIT_NORMAL);
        float along = (float) (-BLUE_RADIUS * cosine + Math.sqrt(BLUE_RADIUS * BLUE_RADIUS * (cosine * cosine - 1) + flight * flight));
        BLUE = new Vector3f(U2).mul(along).add(P_EXIT);
        HIT = new Vector3f(HIT_NORMAL).mul(BLUE_RADIUS).add(BLUE);
        EXIT_DIR = new Vector3f(HIT).sub(P_EXIT).normalize();
    }

    private static final ResourceLocation JUPITER = cinema("jupiter"), STARS = cinema("stars"), IO = cinema("io"),
            EUROPA = cinema("europa"), FLARE = cinema("flare"), WHITE = cinema("white"), RING = cinema("jupiter_ring"),
            CORE = cinema("energy_core"), SPARK = cinema("spark"), TRAIL = cinema("trail"), BLOCKS = cinema("mc_planet");

    private final OrbitalVisual strike;
    private final Vector3f tmp = new Vector3f(), a = new Vector3f(), b = new Vector3f(), c = new Vector3f();
    private final Vector3f right = new Vector3f(), up = new Vector3f();
    private final Quaternionf rot = new Quaternionf();
    private final float[] col = new float[4];
    private float camX, camY, camZ;

    public SpaceScene(OrbitalVisual strike) {
        this.strike = strike;
    }

    private static ResourceLocation cinema(String name) {
        return new ResourceLocation(SkyForce.MOD_ID, "textures/effect/cinema/" + name + ".png");
    }

    /** Strike age used by the scene. */
    float time(float partialTick) {
        return strike.renderAge(partialTick);
    }

    /** Power level 1-5: a bigger, brighter core. */
    private float powerScale() {
        return 0.85f + 0.06f * strike.timeline.level;
    }

    // ---- core path ------------------------------------------------------------------------------------

    private static double profile(double u) {
        double x = Mth.clamp(u / 5.0, 0.0, 1.0);
        return Math.exp(GROWTH * u) * x * x * (3 - 2 * x);
    }

    private static float raced(float u) {
        float x = Mth.clamp(u, 0f, RACE) / STEP;
        int i = Math.min((int) x, RACED.length - 2);
        return Mth.lerp(x - i, RACED[i], RACED[i + 1]);
    }

    private static Vector3f ringPoint(float theta, float radius, Vector3f out) {
        float ct = (float) Math.cos(theta) * radius, st = (float) Math.sin(theta) * radius;
        return out.set(U1.x * ct + U2.x * st, U1.y * ct + U2.y * st, U1.z * ct + U2.z * st);
    }

    /** Laps done since the race started (0 to {@link #LAPS}). */
    static float lapsDone(float age) {
        return LAPS * raced(age - RACE_START) / RACED[RACED.length - 1];
    }

    /** Where the core is at {@code age}: on the track until RELEASE, then on the straight line to the hit point. */
    static Vector3f corePos(float age, Vector3f out) {
        if (age <= RELEASE) return ringPoint(THETA_START + (float) (2 * Math.PI) * lapsDone(age), TRACK, out);
        float d = EXIT_SPEED * (Math.min(age, IMPACT) - RELEASE);
        return out.set(P_EXIT.x + EXIT_DIR.x * d, P_EXIT.y + EXIT_DIR.y * d, P_EXIT.z + EXIT_DIR.z * d);
    }

    /** Core speed (units per tick) over EXIT_SPEED: 0 before the race, about 0.3 on the first lap, 1 when released. */
    static float speedNorm(float age) {
        if (age < RACE_START || age >= IMPACT) return 0f;
        if (age >= RELEASE) return 1f;
        return (float) (profile(age - RACE_START) / profile(RACE));
    }

    // ---- frame ----------------------------------------------------------------------------------------

    @Override
    public void render(PoseStack view, MultiBufferSource.BufferSource buffers, CameraState cam, float partialTick) {
        float t = time(partialTick);
        camX = (float) cam.x;
        camY = (float) cam.y;
        camZ = (float) cam.z;
        Matrix4f m = view.last().pose();
        // camera right / up in space (inverse of the view rotation) for billboards
        view.last().pose().getNormalizedRotation(rot).conjugate();
        rot.transform(right.set(1f, 0f, 0f));
        rot.transform(up.set(0f, 1f, 0f));

        // 1. backdrop (no depth): covers the world rendered underneath
        stars(buffers.getBuffer(CinemaRenderTypes.backdrop(STARS)), m);
        // 2. opaque bodies (depth written)
        jupiter(buffers.getBuffer(CinemaRenderTypes.solid(JUPITER)), m, t);
        moon(buffers.getBuffer(CinemaRenderTypes.solid(IO)), m, MOON_IO, 70f, t * 0.002f);
        moon(buffers.getBuffer(CinemaRenderTypes.solid(EUROPA)), m, MOON_EUROPA, 45f, t * 0.0015f);
        boolean near = BLUE_RADIUS / distance(BLUE) > 0.035f;
        if (near) blueVoxels(view, buffers.getBuffer(CinemaRenderTypes.cutout(BLOCKS)), t);
        else blueSphere(buffers.getBuffer(CinemaRenderTypes.solid(WHITE)), m, t);
        // 3. translucent: the ring, the blue planet's clouds
        ring(buffers.getBuffer(Types.translucent(RING)), m);
        if (near) clouds(view, buffers.getBuffer(Types.translucent(WHITE)), t);
        // 4. additive light, after every opaque thing
        VertexConsumer white = buffers.getBuffer(CinemaRenderTypes.glow(WHITE));
        jupiterAtmosphere(white, m);
        blueAtmosphere(white, m);
        VertexConsumer trail = buffers.getBuffer(CinemaRenderTypes.glow(TRAIL));
        trackGlow(trail, m, t);
        ignition(trail, m, t);
        impactShock(trail, m, t);
        trail(trail, m, t);
        sparks(buffers.getBuffer(CinemaRenderTypes.glow(SPARK)), m, t);
        coreBody(buffers.getBuffer(CinemaRenderTypes.glow(CORE)), m, t);
        flares(buffers.getBuffer(CinemaRenderTypes.glow(FLARE)), m, t);
    }

    private float distance(Vector3f p) {
        float dx = p.x - camX, dy = p.y - camY, dz = p.z - camZ;
        return Mth.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ---- backdrop, Jupiter, moons ---------------------------------------------------------------------

    private void stars(VertexConsumer vc, Matrix4f m) {
        // centred on the camera: no parallax, like a sky
        sphere(vc, m, camX, camY, camZ, 20000f, 16, 32, 2f, 1f, 0f, null, (nx, ny, nz, out) -> {
            out[0] = 0.85f;
            out[1] = 0.88f;
            out[2] = 1f;
            out[3] = 1f;
        });
    }

    private void jupiter(VertexConsumer vc, Matrix4f m, float t) {
        float r = JUPITER_RADIUS;
        float denom = SUN.dot(N);
        // -0.09: turns the Great Red Spot (texture u 0.62) toward the wide camera
        sphere(vc, m, 0f, 0f, 0f, r, 64, 128, 1f, 1f, -0.09f + t * 0.0004f, PLANET_AXIS, (nx, ny, nz, out) -> {
            float lit = smoothstep(-0.12f, 0.5f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            float px = nx * r, py = ny * r, pz = nz * r;
            float vx = camX - px, vy = camY - py, vz = camZ - pz;
            float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
            float facing = Math.max(0f, (nx * vx + ny * vy + nz * vz) / Math.max(len, 1e-3f));
            float s = (0.04f + 0.96f * lit) * (0.55f + 0.45f * Mth.sqrt(facing));
            // the ring's shadow: follow the ray toward the sun to the ring plane
            float k = -(px * N.x + py * N.y + pz * N.z) / denom;
            if (k > 0f) {
                float qx = px + SUN.x * k, qy = py + SUN.y * k, qz = pz + SUN.z * k;
                float u = (Mth.sqrt(qx * qx + qy * qy + qz * qz) - RING_INNER) / (RING_OUTER - RING_INNER);
                if (u > 0f && u < 1f) s *= 1f - 0.75f * ringDensity(u);
            }
            out[0] = s;
            out[1] = s * 0.97f;
            out[2] = s * 0.94f;
            out[3] = 1f;
        });
    }

    /** Density (0..1) across the ring, U 0 = inner edge: the main profile of jupiter_ring.png (docs/cinema-textures-v5.py). */
    static float ringDensity(float u) {
        float d = 0.28f * smoothstep(0.00f, 0.04f, u) * (1f - smoothstep(0.16f, 0.20f, u));
        d += 0.92f * smoothstep(0.17f, 0.21f, u) * (1f - smoothstep(0.53f, 0.555f, u));
        d += 0.04f * smoothstep(0.55f, 0.56f, u) * (1f - smoothstep(0.61f, 0.62f, u));
        d += 0.66f * smoothstep(0.615f, 0.64f, u) * (1f - smoothstep(0.86f, 0.89f, u));
        d *= 1f - 0.85f * smoothstep(0.785f, 0.79f, u) * (1f - smoothstep(0.80f, 0.805f, u));
        d += 0.50f * smoothstep(0.935f, 0.945f, u) * (1f - smoothstep(0.955f, 0.965f, u));
        return d;
    }

    private void moon(VertexConsumer vc, Matrix4f m, Vector3f c, float r, float spin) {
        sphere(vc, m, c.x, c.y, c.z, r, 16, 32, 1f, 1f, spin, null, (nx, ny, nz, out) -> {
            float lit = smoothstep(-0.05f, 0.4f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            float s = 0.05f + 0.95f * lit;
            out[0] = s;
            out[1] = s;
            out[2] = s;
            out[3] = 1f;
        });
    }

    /** Additive rim glow around Jupiter (bright edge, warm on the day side). */
    private void jupiterAtmosphere(VertexConsumer vc, Matrix4f m) {
        float r = JUPITER_RADIUS * 1.025f;
        sphere(vc, m, 0f, 0f, 0f, r, 32, 64, 1f, 1f, 0f, null, (nx, ny, nz, out) -> {
            float rim = rim(nx, ny, nz, 0f, 0f, 0f, r, 3f);
            float lit = 0.25f + 0.75f * smoothstep(-0.3f, 0.4f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            float k = rim * lit * 0.85f; // additive: strength in the colour (see glow)
            out[0] = k;
            out[1] = 0.72f * k;
            out[2] = 0.42f * k;
            out[3] = 1f;
        });
    }

    /** (1 - |cos view angle|)^power on a sphere: bright at the silhouette. */
    private float rim(float nx, float ny, float nz, float cx, float cy, float cz, float r, float power) {
        float vx = camX - (cx + nx * r), vy = camY - (cy + ny * r), vz = camZ - (cz + nz * r);
        float len = Mth.sqrt(vx * vx + vy * vy + vz * vz);
        float facing = Math.abs((nx * vx + ny * vy + nz * vz) / Math.max(len, 1e-3f));
        return (float) Math.pow(1f - facing, power);
    }

    // ---- the ring -------------------------------------------------------------------------------------

    private static final int RING_SEGMENTS = 256, RING_BANDS = 8;

    /** Flat textured annulus (U across, V around x16), sunlit or back-lit, darkened in Jupiter's shadow. */
    private void ring(VertexConsumer vc, Matrix4f m) {
        for (int k = 0; k < RING_SEGMENTS; k++) {
            float a0 = Mth.TWO_PI * k / RING_SEGMENTS, a1 = Mth.TWO_PI * (k + 1) / RING_SEGMENTS;
            float v0 = 16f * k / RING_SEGMENTS, v1 = 16f * (k + 1) / RING_SEGMENTS;
            for (int j = 0; j < RING_BANDS; j++) {
                float u0 = j / (float) RING_BANDS, u1 = (j + 1) / (float) RING_BANDS;
                float r0 = Mth.lerp(u0, RING_INNER, RING_OUTER), r1 = Mth.lerp(u1, RING_INNER, RING_OUTER);
                ringVertex(vc, m, a0, r0, u0, v0);
                ringVertex(vc, m, a1, r0, u0, v1);
                ringVertex(vc, m, a1, r1, u1, v1);
                ringVertex(vc, m, a0, r1, u1, v0);
            }
        }
    }

    private void ringVertex(VertexConsumer vc, Matrix4f m, float angle, float radius, float u, float v) {
        ringPoint(angle, radius, tmp);
        float side = (camX - tmp.x) * N.x + (camY - tmp.y) * N.y + (camZ - tmp.z) * N.z;
        float light = (side > 0f) == (SUN.dot(N) > 0f) ? 1f : 0.55f; // lit face, or light through the ring
        float s = -tmp.dot(SUN);
        if (s > 0f) {
            float closest = tmp.lengthSquared() - s * s;
            float r2 = JUPITER_RADIUS * JUPITER_RADIUS;
            float shadow = 1f - Mth.clamp((closest - r2 * 0.9f) / (r2 * 0.15f), 0f, 1f);
            light *= 1f - 0.92f * shadow;
        }
        vert(vc, m, tmp.x - camX, tmp.y - camY, tmp.z - camZ, light, light, light * 0.98f, 0.92f, u, v);
    }

    /** The race track lights up as the core charges it. */
    private void trackGlow(VertexConsumer vc, Matrix4f m, float t) {
        float charge = smoothstep(RACE_START, RELEASE, t) * (1f - smoothstep(RELEASE, RELEASE + 4f, t));
        if (charge <= 0.01f) return;
        float pulse = 0.85f + 0.15f * Mth.sin(t * 1.9f);
        annulus(vc, m, 0f, 0f, 0f, U1, U2, TRACK - 55f, TRACK + 55f, 128, 0.35f, 0.75f, 1f, 0.6f * charge * pulse);
    }

    /** Shockwave on the ring when the core ignites. */
    private void ignition(VertexConsumer vc, Matrix4f m, float t) {
        if (t < CORE_BORN || t > CORE_BORN + 8f) return;
        float p = (t - CORE_BORN) / 8f;
        float r = (30f + 440f * OrbitalTimeline.easeOut(p)) * powerScale();
        float alpha = 0.9f * (1f - p) * (1f - p);
        annulus(vc, m, P_START.x, P_START.y, P_START.z, U1, U2, r * 0.7f, r, 48, 0.6f, 0.9f, 1f, alpha);
    }

    /** Annulus around a centre in the plane of {@code ax}, {@code ay}; texture U across (trail profile), V around. */
    private void annulus(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, Vector3f ax, Vector3f ay, float in,
                         float out, int segments, float r, float g, float b, float alpha) {
        if (alpha <= 0.005f || out <= 0f) return;
        for (int k = 0; k < segments; k++) {
            float a0 = Mth.TWO_PI * k / segments, a1 = Mth.TWO_PI * (k + 1) / segments;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float v0 = k / (float) segments, v1 = (k + 1) / (float) segments;
            annulusVertex(vc, m, cx, cy, cz, ax, ay, c0, s0, in, r, g, b, alpha, 0f, v0);
            annulusVertex(vc, m, cx, cy, cz, ax, ay, c1, s1, in, r, g, b, alpha, 0f, v1);
            annulusVertex(vc, m, cx, cy, cz, ax, ay, c1, s1, out, r, g, b, alpha, 1f, v1);
            annulusVertex(vc, m, cx, cy, cz, ax, ay, c0, s0, out, r, g, b, alpha, 1f, v0);
        }
    }

    private void annulusVertex(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, Vector3f ax, Vector3f ay,
                               float cos, float sin, float rad, float r, float g, float b, float alpha, float u, float v) {
        float x = cx + (ax.x * cos + ay.x * sin) * rad, y = cy + (ax.y * cos + ay.y * sin) * rad,
                z = cz + (ax.z * cos + ay.z * sin) * rad;
        glow(vc, m, x - camX, y - camY, z - camZ, r, g, b, alpha, u, v);
    }

    // ---- the core, its trail, the sparks ------------------------------------------------------------

    /** Ribbon along the core's last TRAIL_TICKS of path, turned toward the camera, thinner and fainter to the tail. */
    private void trail(VertexConsumer vc, Matrix4f m, float t) {
        if (t < RACE_START || t > IMPACT + TRAIL_TICKS) return;
        float bright = 0.45f + 0.55f * (t >= IMPACT ? 1f : speedNorm(t));
        float fade = 1f - smoothstep(IMPACT, IMPACT + TRAIL_TICKS, t);
        float ps = powerScale();
        trailRibbon(vc, m, t, 34f * ps, 0.35f, 0.8f, 1f, 0.8f * bright * fade);
        trailRibbon(vc, m, t, 11f * ps, 1f, 1f, 1f, 0.9f * bright * fade);
    }

    private final Vector3f[] trailPts = new Vector3f[TRAIL_POINTS + 1];
    private final float[] trailW = new float[TRAIL_POINTS + 1], trailA = new float[TRAIL_POINTS + 1];

    private void trailRibbon(VertexConsumer vc, Matrix4f m, float t, float width, float cr, float cg, float cb, float alpha) {
        if (alpha <= 0.005f) return;
        int count = 0;
        for (int i = 0; i <= TRAIL_POINTS; i++) {
            float age = t - TRAIL_TICKS * i / TRAIL_POINTS;
            boolean last = age <= RACE_START;
            if (trailPts[i] == null) trailPts[i] = new Vector3f();
            corePos(Math.max(age, RACE_START), trailPts[i]);
            float f = i / (float) TRAIL_POINTS;
            float dist = distance(trailPts[i]);
            // never thinner than about 1.5 pixels; fades out right next to the camera
            trailW[i] = Math.max(width, dist * 0.0012f) * (float) Math.pow(1f - f, 0.7f) + 1f;
            trailA[i] = alpha * (float) Math.pow(1f - f, 1.5f) * smoothstep(60f, 400f, dist);
            count = i + 1;
            if (last) break;
        }
        for (int i = 0; i < count - 1; i++) {
            Vector3f p0 = trailPts[i], p1 = trailPts[i + 1];
            if (p0.distanceSquared(p1) < 1e-2f) continue;
            if (!ribbonSide(i, count, a) || !ribbonSide(i + 1, count, b)) continue;
            float w0 = trailW[i], w1 = trailW[i + 1];
            float v0 = i / (float) TRAIL_POINTS, v1 = (i + 1) / (float) TRAIL_POINTS;
            glow(vc, m, p0.x - a.x * w0 - camX, p0.y - a.y * w0 - camY, p0.z - a.z * w0 - camZ, cr, cg, cb, trailA[i], 0f, v0);
            glow(vc, m, p0.x + a.x * w0 - camX, p0.y + a.y * w0 - camY, p0.z + a.z * w0 - camZ, cr, cg, cb, trailA[i], 1f, v0);
            glow(vc, m, p1.x + b.x * w1 - camX, p1.y + b.y * w1 - camY, p1.z + b.z * w1 - camZ, cr, cg, cb, trailA[i + 1], 1f, v1);
            glow(vc, m, p1.x - b.x * w1 - camX, p1.y - b.y * w1 - camY, p1.z - b.z * w1 - camZ, cr, cg, cb, trailA[i + 1], 0f, v1);
        }
    }

    /** Unit side vector of the ribbon at point {@code i}: path tangent x direction to the camera. */
    private boolean ribbonSide(int i, int count, Vector3f out) {
        Vector3f prev = trailPts[Math.max(0, i - 1)], next = trailPts[Math.min(count - 1, i + 1)];
        float tx = prev.x - next.x, ty = prev.y - next.y, tz = prev.z - next.z;
        Vector3f p = trailPts[i];
        float vx = camX - p.x, vy = camY - p.y, vz = camZ - p.z;
        out.set(ty * vz - tz * vy, tz * vx - tx * vz, tx * vy - ty * vx);
        float len = out.length();
        if (len < 1e-6f) return false;
        out.div(len);
        return true;
    }

    /** Core size at this age (0 before the sparks gather), and never smaller than a few pixels from far away. */
    private float coreSize(float t, Vector3f pos) {
        float grow = smoothstep(4f, CORE_BORN, t);
        if (grow <= 0f || t >= IMPACT) return 0f;
        return Math.max(CORE_SIZE * powerScale(), distance(pos) * 0.0022f) * grow;
    }

    /** The plasma body of the core, spinning. */
    private void coreBody(VertexConsumer vc, Matrix4f m, float t) {
        corePos(t, c);
        float s = coreSize(t, c);
        if (s <= 0f) return;
        float pop = (float) Math.exp(-Math.pow((t - (CORE_BORN + 0.3f)) / 1.1f, 2));
        s *= (1f + 0.1f * Mth.sin(t * 2.3f)) * (1f + 0.6f * pop);
        float roll = t * 0.35f;
        a.set(right).mul(Mth.cos(roll)).add(tmp.set(up).mul(Mth.sin(roll)));
        b.set(up).mul(Mth.cos(roll)).sub(tmp.set(right).mul(Mth.sin(roll)));
        quad(vc, m, c, a, b, s * 1.25f, s * 1.25f, 1f, 1f, 1f, 1f);
    }

    /** Glows: the core's halo, motion streak, hot centre and lens streak; the blue planet's halo; the impact flash. */
    private void flares(VertexConsumer vc, Matrix4f m, float t) {
        corePos(t, c);
        float s = coreSize(t, c);
        if (s > 0f) {
            float pop = (float) Math.exp(-Math.pow((t - (CORE_BORN + 0.3f)) / 1.1f, 2));
            float flicker = 1f + 0.1f * Mth.sin(t * 2.3f);
            quad(vc, m, c, right, up, s * 2.8f * (1f + 1.2f * pop) * flicker, s * 2.8f * (1f + 1.2f * pop) * flicker,
                    0.35f, 0.75f, 1f, 0.65f);
            // motion streak along the projected velocity
            float sp = speedNorm(t);
            if (sp > 0f) {
                corePos(t + 0.1f, a);
                corePos(t - 0.1f, b);
                a.sub(b);
                tmp.set(c.x - camX, c.y - camY, c.z - camZ).normalize();
                a.sub(new Vector3f(tmp).mul(a.dot(tmp)));           // velocity across the view
                float across = a.length();
                if (across > 1e-3f) {
                    a.div(across);
                    b.set(tmp).cross(a).normalize();
                    float along = Math.min(1f, across / (EXIT_SPEED * 0.2f));
                    quad(vc, m, c, a, b, s * (1f + 3f * sp * along), s * 0.55f, 0.75f, 0.95f, 1f, 0.8f * sp);
                }
            }
            quad(vc, m, c, right, up, s * 0.5f, s * 0.5f, 1f, 1f, 1f, 1f);
            quad(vc, m, c, right, up, s * 7f, s * 0.09f, 0.5f, 0.8f, 1f, 0.45f); // anamorphic lens streak
        }
        // the blue planet, a small glowing dot from far away
        float dist = distance(BLUE);
        float far = 1f - smoothstep(0.02f, 0.06f, BLUE_RADIUS / dist);
        if (far > 0f) {
            float h = Math.max(BLUE_RADIUS * 1.5f, dist * 0.012f);
            quad(vc, m, BLUE, right, up, h, h, 0.3f, 0.55f, 1f, 0.6f * far);
        }
        // impact on the blue planet (centred a little above the ground so the blocks do not hide it)
        if (t >= IMPACT) {
            float since = t - IMPACT;
            float flash = (float) Math.exp(-since / 3f);
            float ps = powerScale();
            float f0 = (120f + 380f * (1f - flash)) * ps, f1 = (400f + 1100f * (1f - flash)) * ps;
            tmp.set(HIT_NORMAL).mul(60f).add(HIT);
            quad(vc, m, tmp, right, up, f0, f0, 1f, 0.97f, 0.9f, 0.4f + 0.6f * flash);
            quad(vc, m, tmp, right, up, f1, f1, 0.4f, 0.7f, 1f, 0.12f + 0.35f * flash);
            quad(vc, m, tmp, right, up, f1 * 2.2f, f0 * 0.12f, 0.6f, 0.85f, 1f, 0.5f * flash);
        }
    }

    /** Shockwave duration: it spreads in the 3 ticks the impact shot holds before its white fade. */
    private static final float SHOCK_TICKS = 7f;

    /** Shockwave racing over the blue planet from the impact point, hugging its surface (hidden past the limb). */
    private void impactShock(VertexConsumer vc, Matrix4f m, float t) {
        if (t < IMPACT || t > IMPACT + SHOCK_TICKS) return;
        float p = (t - IMPACT) / SHOCK_TICKS;
        float front = 0.05f + 1.25f * OrbitalTimeline.easeOutCubic(p); // angle from the hit point, radians
        float alpha = (1f - p) * (1f - p);
        float shell = BLUE_RADIUS * 1.15f; // above the highest blocks
        capRing(vc, m, shell, front * 0.78f, front, 0.6f, 0.9f, 1f, alpha);
        capRing(vc, m, shell, front * 0.35f, front * 0.7f, 1f, 1f, 1f, alpha * 0.35f);
    }

    /** Band on a sphere around the blue planet, between two angles from the hit point; U across, V around. */
    private void capRing(VertexConsumer vc, Matrix4f m, float radius, float in, float out, float r, float g, float b, float alpha) {
        if (alpha <= 0.005f || out <= in) return;
        int segments = 64;
        for (int k = 0; k < segments; k++) {
            float a0 = Mth.TWO_PI * k / segments, a1 = Mth.TWO_PI * (k + 1) / segments;
            capVertex(vc, m, radius, in, a0, r, g, b, alpha, 0f, k / (float) segments);
            capVertex(vc, m, radius, in, a1, r, g, b, alpha, 0f, (k + 1) / (float) segments);
            capVertex(vc, m, radius, out, a1, r, g, b, alpha, 1f, (k + 1) / (float) segments);
            capVertex(vc, m, radius, out, a0, r, g, b, alpha, 1f, k / (float) segments);
        }
    }

    private void capVertex(VertexConsumer vc, Matrix4f m, float radius, float polar, float around, float r, float g, float b,
                           float alpha, float u, float v) {
        float sp = Mth.sin(polar) * radius, cp = Mth.cos(polar) * radius, ca = Mth.cos(around), sa = Mth.sin(around);
        float x = BLUE.x + HIT_NORMAL.x * cp + (HIT_T1.x * ca + HIT_T2.x * sa) * sp;
        float y = BLUE.y + HIT_NORMAL.y * cp + (HIT_T1.y * ca + HIT_T2.y * sa) * sp;
        float z = BLUE.z + HIT_NORMAL.z * cp + (HIT_T1.z * ca + HIT_T2.z * sa) * sp;
        glow(vc, m, x - camX, y - camY, z - camZ, r, g, b, alpha, u, v);
    }

    private static final int SPARKS = 40, TRACK_SPARKS = 14;

    /** Sparks gathering into the birth point: spiralling in from around it, and sliding in along the track. */
    private void sparks(VertexConsumer vc, Matrix4f m, float t) {
        if (t > CORE_BORN + 0.5f) return;
        for (int i = 0; i < SPARKS + TRACK_SPARKS; i++) {
            float h1 = hash01(i, 0), h2 = hash01(i, 1), h3 = hash01(i, 2), h4 = hash01(i, 3);
            float s0 = 0.5f + 5.5f * h1;
            float s1 = Math.min(CORE_BORN, s0 + 3.5f + 3f * h2);
            if (t < s0 || t > s1) continue;
            float q = (t - s0) / (s1 - s0);
            float q2 = Math.min(1f, q + 0.04f);
            sparkPos(i, q, h2, h3, h4, a);
            sparkPos(i, q2, h2, h3, h4, b);
            float alpha = smoothstep(0f, 0.15f, q) * (0.6f + 0.4f * q);
            float size = (9f + 6f * h4) * powerScale();
            float cr, cg, cb;
            switch (i % 3) {
                case 0 -> { cr = 1f; cg = 1f; cb = 1f; }
                case 1 -> { cr = 0.55f; cg = 0.9f; cb = 1f; }
                default -> { cr = 1f; cg = 0.86f; cb = 0.55f; }
            }
            // stretched along its motion
            b.sub(a);
            tmp.set(a.x - camX, a.y - camY, a.z - camZ).normalize();
            b.sub(new Vector3f(tmp).mul(b.dot(tmp)));
            float across = b.length();
            if (across > 1e-3f) {
                b.div(across);
                c.set(tmp).cross(b).normalize();
                quad(vc, m, a, b, c, size * (1f + Math.min(3f, across / 12f)), size, cr, cg, cb, alpha);
            } else {
                quad(vc, m, a, right, up, size, size, cr, cg, cb, alpha);
            }
        }
    }

    private void sparkPos(int i, float q, float h2, float h3, float h4, Vector3f out) {
        if (i >= SPARKS) { // along the track, toward the birth point
            float side = (i & 1) == 0 ? 1f : -1f;
            float delta = side * (0.12f + 0.5f * h3) * (1f - q) * (1f - q);
            ringPoint(THETA_START + delta, TRACK + (h4 - 0.5f) * 40f * (1f - q), out);
            return;
        }
        float ang = h3 * Mth.TWO_PI;
        // a direction around the birth point, mostly near the ring plane, swirled about the ring normal as it closes in
        float dx = U1.x * Mth.cos(ang) + U2.x * Mth.sin(ang) + N.x * (h4 - 0.5f) * 0.8f;
        float dy = U1.y * Mth.cos(ang) + U2.y * Mth.sin(ang) + N.y * (h4 - 0.5f) * 0.8f;
        float dz = U1.z * Mth.cos(ang) + U2.z * Mth.sin(ang) + N.z * (h4 - 0.5f) * 0.8f;
        out.set(dx, dy, dz).normalize();
        rotateAboutN(out, ((i & 1) == 0 ? 2f : -2f) * q);
        out.mul((220f + 600f * h2) * (float) Math.pow(1f - q, 1.6f)).add(P_START);
    }

    private static void rotateAboutN(Vector3f v, float angle) {
        float cs = Mth.cos(angle), sn = Mth.sin(angle);
        float kv = N.dot(v);
        float cx = N.y * v.z - N.z * v.y, cy = N.z * v.x - N.x * v.z, cz = N.x * v.y - N.y * v.x;
        v.set(v.x * cs + cx * sn + N.x * kv * (1 - cs), v.y * cs + cy * sn + N.y * kv * (1 - cs),
                v.z * cs + cz * sn + N.z * kv * (1 - cs));
    }

    private static float hash01(int i, int j) {
        double v = Math.sin(i * 12.9898 + j * 78.233) * 43758.5453;
        return (float) (v - Math.floor(v));
    }

    // ---- the blue Minecraft planet --------------------------------------------------------------------

    /** Spin of the blue planet (radians about its tilted pole); the clouds drift a little faster. */
    private static void blueRotation(float t, float drift, Quaternionf out) {
        out.rotationZ(0.35f).rotateY(1.2f + t * 0.002f * drift);
    }

    private final Quaternionf blueRot = new Quaternionf();
    private final float[] faceLight = new float[6];

    private void blueVoxels(PoseStack view, VertexConsumer vc, float t) {
        BluePlanet planet = BluePlanet.get();
        blueRotation(t, 1f, blueRot);
        for (int d = 0; d < 6; d++) {
            blueRot.transform(tmp.set(BluePlanet.DIRS[d][0], BluePlanet.DIRS[d][1], BluePlanet.DIRS[d][2]));
            faceLight[d] = 0.07f + 0.93f * smoothstep(-0.08f, 0.55f, tmp.dot(SUN));
        }
        view.pushPose();
        view.translate(BLUE.x - camX, BLUE.y - camY, BLUE.z - camZ);
        view.mulPose(blueRot);
        float vs = BLUE_RADIUS / BluePlanet.RADIUS;
        view.scale(vs, vs, vs);
        Matrix4f m = view.last().pose();
        planet.ground.emit(vc, m, faceLight, 1f);
        view.popPose();
    }

    private void clouds(PoseStack view, VertexConsumer vc, float t) {
        blueRotation(t, 1.6f, blueRot);
        for (int d = 0; d < 6; d++) {
            blueRot.transform(tmp.set(BluePlanet.DIRS[d][0], BluePlanet.DIRS[d][1], BluePlanet.DIRS[d][2]));
            faceLight[d] = 0.1f + 0.9f * smoothstep(-0.08f, 0.55f, tmp.dot(SUN));
        }
        view.pushPose();
        view.translate(BLUE.x - camX, BLUE.y - camY, BLUE.z - camZ);
        view.mulPose(blueRot);
        float vs = BLUE_RADIUS / BluePlanet.RADIUS;
        view.scale(vs, vs, vs);
        BluePlanet.get().clouds.emit(vc, view.last().pose(), faceLight, 0.82f);
        view.popPose();
    }

    /** Smooth stand-in seen from far away (voxels would shimmer below a pixel): same colours, per vertex. */
    private void blueSphere(VertexConsumer vc, Matrix4f m, float t) {
        BluePlanet planet = BluePlanet.get();
        blueRotation(t, 1f, blueRot);
        int stacks = BluePlanet.LOD_STACKS, slices = BluePlanet.LOD_SLICES;
        for (int i = 0; i < stacks; i++) {
            for (int j = 0; j < slices; j++) {
                blueVertex(vc, m, planet, i, j);
                blueVertex(vc, m, planet, i, j + 1);
                blueVertex(vc, m, planet, i + 1, j + 1);
                blueVertex(vc, m, planet, i + 1, j);
            }
        }
    }

    private void blueVertex(VertexConsumer vc, Matrix4f m, BluePlanet planet, int i, int j) {
        int stacks = BluePlanet.LOD_STACKS, slices = BluePlanet.LOD_SLICES;
        BluePlanet.lodDir(i, j % slices, tmp);
        blueRot.transform(tmp);
        float light = 0.07f + 0.93f * smoothstep(-0.08f, 0.55f, tmp.dot(SUN));
        int idx = (i * slices + j % slices) * 3;
        float r = BLUE_RADIUS * 1.03f;
        vert(vc, m, BLUE.x + tmp.x * r - camX, BLUE.y + tmp.y * r - camY, BLUE.z + tmp.z * r - camZ,
                planet.lodColour[idx] * light, planet.lodColour[idx + 1] * light, planet.lodColour[idx + 2] * light, 1f,
                j / (float) slices, i / (float) stacks);
    }

    /** Thin blue air glow at the rim, on the day side. */
    private void blueAtmosphere(VertexConsumer vc, Matrix4f m) {
        float r = BLUE_RADIUS * 1.16f;
        sphere(vc, m, BLUE.x, BLUE.y, BLUE.z, r, 24, 48, 1f, 1f, 0f, null, (nx, ny, nz, out) -> {
            float rim = rim(nx, ny, nz, BLUE.x, BLUE.y, BLUE.z, r, 2.2f);
            float day = 0.15f + 0.85f * smoothstep(-0.25f, 0.4f, nx * SUN.x + ny * SUN.y + nz * SUN.z);
            float k = rim * day * 0.9f; // additive: strength in the colour (see glow)
            out[0] = 0.35f * k;
            out[1] = 0.62f * k;
            out[2] = k;
            out[3] = 1f;
        });
    }

    /**
     * A small Earth-like planet built of blocks, as Minecraft would: oceans, grass, forests, sand on the coasts, stone
     * and snow on the mountains, ice caps, and a layer of block clouds. Built once (about 6000 visible faces), drawn in
     * voxel units (1 = one block; the planet's sea level is at {@link #RADIUS}).
     */
    static final class BluePlanet {
        static final float RADIUS = 17.5f;
        private static final int GRID = 23;
        static final int WATER = 0, GRASS = 1, SAND = 2, SNOW = 3, STONE = 4, FOREST = 5, ICE = 6, CLOUD = 7, TILES = 8;
        static final int[][] DIRS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        /** Corners of the face of a unit block toward each direction (block centre at the origin). */
        private static final float[][][] CORNERS = {
                {{0.5f, -0.5f, -0.5f}, {0.5f, 0.5f, -0.5f}, {0.5f, 0.5f, 0.5f}, {0.5f, -0.5f, 0.5f}},
                {{-0.5f, -0.5f, 0.5f}, {-0.5f, 0.5f, 0.5f}, {-0.5f, 0.5f, -0.5f}, {-0.5f, -0.5f, -0.5f}},
                {{-0.5f, 0.5f, -0.5f}, {-0.5f, 0.5f, 0.5f}, {0.5f, 0.5f, 0.5f}, {0.5f, 0.5f, -0.5f}},
                {{-0.5f, -0.5f, 0.5f}, {-0.5f, -0.5f, -0.5f}, {0.5f, -0.5f, -0.5f}, {0.5f, -0.5f, 0.5f}},
                {{0.5f, -0.5f, 0.5f}, {0.5f, 0.5f, 0.5f}, {-0.5f, 0.5f, 0.5f}, {-0.5f, -0.5f, 0.5f}},
                {{-0.5f, -0.5f, -0.5f}, {-0.5f, 0.5f, -0.5f}, {0.5f, 0.5f, -0.5f}, {0.5f, -0.5f, -0.5f}}};
        private static final float[] UV_U = {0f, 0f, 1f, 1f}, UV_V = {1f, 0f, 0f, 1f};
        /** Mean colour of each tile (mc_planet.png), for the smooth far stand-in. */
        private static final float[][] TILE_COLOUR = {{0.20f, 0.36f, 0.77f}, {0.38f, 0.62f, 0.24f}, {0.86f, 0.81f, 0.63f},
                {0.94f, 0.97f, 0.99f}, {0.50f, 0.50f, 0.50f}, {0.19f, 0.40f, 0.16f}, {0.59f, 0.75f, 0.96f}, {0.98f, 0.98f, 0.98f}};
        static final int LOD_STACKS = 24, LOD_SLICES = 48;

        @Nullable private static BluePlanet instance;

        final Faces ground, clouds;
        final float[] lodColour = new float[(LOD_STACKS + 1) * LOD_SLICES * 3];

        static BluePlanet get() {
            if (instance == null) instance = new BluePlanet();
            return instance;
        }

        private BluePlanet() {
            int size = 2 * GRID + 1;
            int[] tile = new int[size * size * size];      // -1 = air
            boolean[] cloud = new boolean[size * size * size];
            Vector3f d = new Vector3f();
            int[] surface = new int[2];
            for (int x = -GRID; x <= GRID; x++) {
                for (int y = -GRID; y <= GRID; y++) {
                    for (int z = -GRID; z <= GRID; z++) {
                        int idx = index(x, y, z);
                        tile[idx] = -1;
                        float len = Mth.sqrt(x * x + y * y + z * z);
                        if (len < RADIUS - 1.5f) { // deep inside: solid, never seen
                            tile[idx] = STONE;
                            continue;
                        }
                        if (len >= RADIUS + 4.5f) continue;
                        d.set(x, y, z).div(len);
                        surface(d, surface);
                        if (len <= RADIUS + surface[1]) tile[idx] = surface[0];
                        else if (len >= RADIUS + 3.5f && len < RADIUS + 4.5f && cloudCover(d)) cloud[idx] = true;
                    }
                }
            }
            ground = new Faces();
            clouds = new Faces();
            for (int x = -GRID; x <= GRID; x++) {
                for (int y = -GRID; y <= GRID; y++) {
                    for (int z = -GRID; z <= GRID; z++) {
                        int idx = index(x, y, z);
                        for (int f = 0; f < 6; f++) {
                            int nx = x + DIRS[f][0], ny = y + DIRS[f][1], nz = z + DIRS[f][2];
                            boolean inside = Math.abs(nx) <= GRID && Math.abs(ny) <= GRID && Math.abs(nz) <= GRID;
                            int n = inside ? index(nx, ny, nz) : -1;
                            if (tile[idx] >= 0 && (n < 0 || tile[n] < 0)) ground.add(x, y, z, f, tile[idx]);
                            if (cloud[idx] && (n < 0 || !cloud[n])) clouds.add(x, y, z, f, CLOUD);
                        }
                    }
                }
            }
            for (int i = 0; i <= LOD_STACKS; i++) {
                for (int j = 0; j < LOD_SLICES; j++) {
                    lodDir(i, j, d);
                    surface(d, surface);
                    float[] c = TILE_COLOUR[surface[0]];
                    int o = (i * LOD_SLICES + j) * 3;
                    lodColour[o] = c[0];
                    lodColour[o + 1] = c[1];
                    lodColour[o + 2] = c[2];
                }
            }
        }

        private static int index(int x, int y, int z) {
            int size = 2 * GRID + 1;
            return ((x + GRID) * size + (y + GRID)) * size + (z + GRID);
        }

        static void lodDir(int i, int j, Vector3f out) {
            float lat = Mth.PI * (0.5f - i / (float) LOD_STACKS), lon = Mth.TWO_PI * j / LOD_SLICES;
            float cl = (float) Math.cos(lat);
            out.set(cl * (float) Math.cos(lon), (float) Math.sin(lat), cl * (float) Math.sin(lon));
        }

        /** Tile and height (blocks above sea level) of the surface toward unit direction {@code d}. */
        static void surface(Vector3f d, int[] out) {
            float h = 0.75f * fbm(d, 2.2f, 1) + 0.25f * fbm(d, 6f, 2);
            boolean land = h > 0.535f;
            float lat = Math.abs(d.y);
            if (lat > 0.86f) {
                out[0] = land ? SNOW : ICE;
                out[1] = 1;
            } else if (!land) {
                out[0] = WATER;
                out[1] = 0;
            } else if (h > 0.655f) {
                out[0] = h > 0.72f || lat > 0.62f ? SNOW : STONE;
                out[1] = 2;
            } else {
                out[0] = h < 0.55f ? SAND : (fbm(d, 4f, 3) > 0.55f ? FOREST : GRASS);
                out[1] = 1;
            }
        }

        static boolean cloudCover(Vector3f d) {
            return fbm(d, 3.2f, 4) > 0.6f;
        }

        /** 3 octaves of value noise on the unit sphere scaled by {@code freq} (0..1, about 0.5 on average). */
        static float fbm(Vector3f d, float freq, int seed) {
            float sum = 0f, amp = 1f, norm = 0f, f = freq;
            for (int o = 0; o < 3; o++) {
                sum += amp * noise(d.x * f + 7.1f * seed, d.y * f + 3.3f * seed, d.z * f + 5.7f * seed, seed * 31 + o);
                norm += amp;
                amp *= 0.5f;
                f *= 2f;
            }
            return sum / norm;
        }

        private static float noise(float x, float y, float z, int seed) {
            int x0 = Mth.floor(x), y0 = Mth.floor(y), z0 = Mth.floor(z);
            float fx = x - x0, fy = y - y0, fz = z - z0;
            fx = fx * fx * (3 - 2 * fx);
            fy = fy * fy * (3 - 2 * fy);
            fz = fz * fz * (3 - 2 * fz);
            float c00 = Mth.lerp(fx, hash(x0, y0, z0, seed), hash(x0 + 1, y0, z0, seed));
            float c10 = Mth.lerp(fx, hash(x0, y0 + 1, z0, seed), hash(x0 + 1, y0 + 1, z0, seed));
            float c01 = Mth.lerp(fx, hash(x0, y0, z0 + 1, seed), hash(x0 + 1, y0, z0 + 1, seed));
            float c11 = Mth.lerp(fx, hash(x0, y0 + 1, z0 + 1, seed), hash(x0 + 1, y0 + 1, z0 + 1, seed));
            return Mth.lerp(fz, Mth.lerp(fy, c00, c10), Mth.lerp(fy, c01, c11));
        }

        private static float hash(int x, int y, int z, int seed) {
            int h = x * 374761393 + y * 668265263 + z * 2147483647 + seed * 144269504;
            h = (h ^ (h >>> 13)) * 1274126177;
            h ^= h >>> 16;
            return (h & 0xFFFFFF) / (float) 0x1000000;
        }

        /** Visible block faces: block centre (voxel units), direction, tile. */
        static final class Faces {
            private int[] data = new int[4096 * 5];
            private int count;

            void add(int x, int y, int z, int dir, int tile) {
                if ((count + 1) * 5 > data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
                int o = count * 5;
                data[o] = x;
                data[o + 1] = y;
                data[o + 2] = z;
                data[o + 3] = dir;
                data[o + 4] = tile;
                count++;
            }

            int size() {
                return count;
            }

            /** Emits every face in voxel units; {@code light[dir]} shades each of the six directions. */
            void emit(VertexConsumer vc, Matrix4f m, float[] light, float alpha) {
                for (int i = 0; i < count; i++) {
                    int o = i * 5;
                    int x = data[o], y = data[o + 1], z = data[o + 2], dir = data[o + 3], tile = data[o + 4];
                    float l = light[dir];
                    float u0 = tile / (float) TILES, du = 1f / TILES;
                    float[][] corners = CORNERS[dir];
                    for (int k = 0; k < 4; k++) {
                        float[] cn = corners[k];
                        // UVs inset a little: nearest sampling never picks the neighbouring tile at a face edge
                        vert(vc, m, x + cn[0], y + cn[1], z + cn[2], l, l, l, alpha, u0 + (0.02f + 0.96f * UV_U[k]) * du,
                                0.02f + 0.96f * UV_V[k]);
                    }
                }
            }
        }
    }

    // ---- primitives -----------------------------------------------------------------------------------

    interface Shade {
        /** out = r, g, b, a for the unit normal (nx, ny, nz). */
        void apply(float nx, float ny, float nz, float[] out);
    }

    /**
     * UV sphere around (cx, cy, cz) (space coordinates); U = longitude (+ uOffset), V = north (0) to south (1);
     * {@code axis}: rotation of the sphere's poles (null = +Y up). The shade gets the rotated (space) normal.
     */
    private void sphere(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float r, int stacks, int slices,
                        float uRepeat, float vRepeat, float uOffset, @Nullable Matrix3f axis, Shade shade) {
        for (int i = 0; i < stacks; i++) {
            float v0 = i / (float) stacks, v1 = (i + 1) / (float) stacks;
            for (int j = 0; j < slices; j++) {
                float u0 = j / (float) slices, u1 = (j + 1) / (float) slices;
                sphereVertex(vc, m, cx, cy, cz, r, u0, v0, uRepeat, vRepeat, uOffset, axis, shade);
                sphereVertex(vc, m, cx, cy, cz, r, u1, v0, uRepeat, vRepeat, uOffset, axis, shade);
                sphereVertex(vc, m, cx, cy, cz, r, u1, v1, uRepeat, vRepeat, uOffset, axis, shade);
                sphereVertex(vc, m, cx, cy, cz, r, u0, v1, uRepeat, vRepeat, uOffset, axis, shade);
            }
        }
    }

    private void sphereVertex(VertexConsumer vc, Matrix4f m, float cx, float cy, float cz, float r, float u, float v,
                              float uRepeat, float vRepeat, float uOffset, @Nullable Matrix3f axis, Shade shade) {
        float lat = Mth.PI * (0.5f - v), lon = Mth.TWO_PI * u;
        float cl = Mth.cos(lat);
        float nx = cl * Mth.cos(lon), ny = Mth.sin(lat), nz = cl * Mth.sin(lon);
        if (axis != null) {
            tmp.set(nx, ny, nz);
            axis.transform(tmp);
            nx = tmp.x;
            ny = tmp.y;
            nz = tmp.z;
        }
        shade.apply(nx, ny, nz, col);
        vert(vc, m, cx + nx * r - camX, cy + ny * r - camY, cz + nz * r - camZ, col[0], col[1], col[2], col[3],
                u * uRepeat + uOffset, v * vRepeat);
    }

    /** Additive quad centred on a space point: corners centre +- ax * ha +- ay * hb (ax, ay unit vectors). */
    private void quad(VertexConsumer vc, Matrix4f m, Vector3f centre, Vector3f ax, Vector3f ay, float ha, float hb,
                      float r, float g, float b, float alpha) {
        if (ha <= 0f || hb <= 0f || alpha <= 0.005f) return;
        float x = centre.x - camX, y = centre.y - camY, z = centre.z - camZ;
        float ax0 = ax.x * ha, ay0 = ax.y * ha, az0 = ax.z * ha, bx0 = ay.x * hb, by0 = ay.y * hb, bz0 = ay.z * hb;
        glow(vc, m, x - ax0 - bx0, y - ay0 - by0, z - az0 - bz0, r, g, b, alpha, 0f, 1f);
        glow(vc, m, x + ax0 - bx0, y + ay0 - by0, z + az0 - bz0, r, g, b, alpha, 1f, 1f);
        glow(vc, m, x + ax0 + bx0, y + ay0 + by0, z + az0 + bz0, r, g, b, alpha, 1f, 0f);
        glow(vc, m, x - ax0 + bx0, y - ay0 + by0, z - az0 + bz0, r, g, b, alpha, 0f, 0f);
    }

    /**
     * Additive vertex: the strength goes into the colour, alpha stays 1. The scene shader discards fragments under 0.1
     * alpha, which would cut faint glows off with a hard edge; this way only the texture's own transparent rim is cut.
     */
    private static void glow(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        float k = Mth.clamp(a, 0f, 1f);
        vert(vc, m, x, y, z, r * k, g * k, b * k, 1f, u, v);
    }

    private static void vert(VertexConsumer vc, Matrix4f m, float x, float y, float z, float r, float g, float b, float a, float u, float v) {
        vc.vertex(m, x, y, z).color(Mth.clamp(r, 0f, 1f), Mth.clamp(g, 0f, 1f), Mth.clamp(b, 0f, 1f), Mth.clamp(a, 0f, 1f)).uv(u, v).endVertex();
    }

    /** Scene render type missing from CinemaRenderTypes: alpha blended, depth tested, not written (ring, clouds). */
    private static final class Types extends RenderType {
        private static final Function<ResourceLocation, RenderType> TRANSLUCENT = Util.memoize(texture -> create(
                "skyforce_scene_translucent", DefaultVertexFormat.POSITION_COLOR_TEX, VertexFormat.Mode.QUADS, 65536, false, true,
                CompositeState.builder()
                        .setShaderState(POSITION_COLOR_TEX_SHADER)
                        .setTextureState(new TextureStateShard(texture, true, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .createCompositeState(false)));

        static RenderType translucent(ResourceLocation texture) {
            return TRANSLUCENT.apply(texture);
        }

        private Types(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                      boolean sort, Runnable setup, Runnable clear) {
            super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
        }
    }
}
