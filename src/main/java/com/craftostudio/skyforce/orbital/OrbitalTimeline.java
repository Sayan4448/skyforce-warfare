package com.craftostudio.skyforce.orbital;

import net.minecraft.util.Mth;

/**
 * Side-agnostic timeline of one orbital strike, in ticks since spawn (see docs/orbital-timeline.md).
 * The server drives damage and block work from it; clients derive every visual from the synced age,
 * so all players see the same sequence. Pure math only: safe on both sides.
 */
public final class OrbitalTimeline {
    public static final int CHARGE_END = 60;            // rings form, tilt flat, shrink into the core
    public static final int BEAM_LAND = CHARGE_END + 3; // beam tip reaches the ground
    public static final int BEAM_END = 100;             // beam collapses, the dome bursts
    public static final int DOME_END = 140;             // dome reaches full radius
    public static final int FADE_END = 170;             // dome gone; entity then only finishes block work
    /**
     * Hard cap so a strike can never linger, sized from the real block work so the crater is never cut short:
     * {@link SphereShellCursor} spends one unit per ball offset (about 4/3 pi r^3) plus one per column
     * (sum of (2s+1)^2 < 4/3 r^3), at least {@code budget} units per tick once the front is full (from DOME_END).
     */
    public static int maxAge(float radius, int budget) {
        double r = Math.ceil(radius);
        double work = 4.0 / 3.0 * (Math.PI + 1) * r * r * r;
        return FADE_END + (int) Math.ceil(work / Math.max(1, budget)) + 200;
    }

    public static final int RING_COUNT = 4;
    public static final float FOCUS_HEIGHT = 35f;   // where the rings converge into the core
    public static final float BEAM_TOP = 150f;      // beam origin above the impact
    public static final float BEAM_RADIUS = 3.5f;   // damage cylinder radius
    public static final float CRATER_RADIUS = 4f;   // blocks pulverised by the beam before the dome

    public enum Phase { CHARGE, BEAM, DOME, FADE, DONE }

    public static Phase phase(float age) {
        if (age < CHARGE_END) return Phase.CHARGE;
        if (age < BEAM_END) return Phase.BEAM;
        if (age < DOME_END) return Phase.DOME;
        if (age < FADE_END) return Phase.FADE;
        return Phase.DONE;
    }

    // ---- rings -------------------------------------------------------------------------------

    /** Mutable ring state (reused to avoid allocations per frame). Angles in degrees, lengths in blocks. */
    public static final class Ring {
        public float alpha, radius, width, height, tilt, tiltAxis, spin;
        public int direction;
    }

    /** Fills {@code out} for ring {@code i} at {@code age}; returns false while the ring is not visible. */
    public static boolean ring(int i, float age, Ring out) {
        float appear = i * 9f;
        if (age < appear || age > CHARGE_END + 2) return false;
        float p = Mth.clamp((age - appear) / (CHARGE_END - appear), 0f, 1f);
        float fadeIn = Mth.clamp((age - appear) / 6f, 0f, 1f);
        float fadeOut = 1f - smoothstep(CHARGE_END - 4f, CHARGE_END + 2f, age);
        out.alpha = fadeIn * fadeOut;
        if (out.alpha <= 0.001f) return false;
        float r0 = 15f + i * 3.5f;
        // contracts into place while appearing, then converges toward the beam axis
        out.radius = Mth.lerp((float) Math.pow(p, 1.8), r0, 1.0f) * (1f + 0.25f * (1f - easeOut(fadeIn)));
        out.width = (2.2f + i * 0.5f) * (0.35f + 0.65f * (1f - p));
        out.height = Mth.lerp((float) Math.pow(p, 1.4), 26f + i * 6f, FOCUS_HEIGHT);
        out.tilt = (38f + i * 7f) * (1f - smoothstep(0f, 0.7f, p));
        out.tiltAxis = i * 77f + age * 1.5f;
        out.direction = (i & 1) == 0 ? 1 : -1;
        float t = age - appear;
        out.spin = out.direction * (t * 4f + t * t * 0.09f); // accelerating spin
        return true;
    }

    /** Local position (relative to the strike origin) of the point at {@code angleDeg} and {@code radius} on a ring. */
    public static void ringPoint(Ring ring, float angleDeg, float radius, float[] out) {
        double th = Math.toRadians(angleDeg + ring.spin);
        double vx = radius * Math.cos(th), vz = radius * Math.sin(th);
        // tilt: rotate around a horizontal axis (Rodrigues with k = (cos phi, 0, sin phi), v.y = 0)
        double phi = Math.toRadians(ring.tiltAxis), kx = Math.cos(phi), kz = Math.sin(phi);
        double al = Math.toRadians(ring.tilt), ca = Math.cos(al), sa = Math.sin(al);
        double kv = kx * vx + kz * vz;
        out[0] = (float) (vx * ca + kx * kv * (1 - ca));
        out[1] = (float) ((kz * vx - kx * vz) * sa) + ring.height;
        out[2] = (float) (vz * ca + kz * kv * (1 - ca));
    }

    /** Size of the energy core the rings converge into (0 = hidden). */
    public static float coreSize(float age) {
        if (age < 18f || age > BEAM_END) return 0f;
        float pulse = 1f + 0.12f * Mth.sin(age * 0.9f);
        if (age < CHARGE_END - 4f) return 3.2f * smoothstep(18f, CHARGE_END - 4f, age) * pulse;
        if (age < CHARGE_END + 4f) { // flare when the beam fires
            float f = 1f - Math.abs(age - CHARGE_END) / 4f;
            return (3.2f + 6f * f) * pulse;
        }
        return 3.2f * (1f - smoothstep(BEAM_END - 6f, BEAM_END, age)) * pulse;
    }

    // ---- beam --------------------------------------------------------------------------------

    /** Beam width multiplier: ramps in, overshoots on landing, collapses into the dome burst. */
    public static float beamPower(float age) {
        if (age < CHARGE_END || age >= BEAM_END) return 0f;
        float in = smoothstep(CHARGE_END, CHARGE_END + 2f, age);
        float overshoot = age >= BEAM_LAND ? 0.6f * (float) Math.exp(-(age - BEAM_LAND) / 4f) : 0f;
        float collapse = 1f - smoothstep(BEAM_END - 6f, BEAM_END, age);
        return in * (1f + overshoot) * collapse;
    }

    /** Height of the beam tip above the impact: it falls from BEAM_TOP to the ground in 3 ticks. */
    public static float beamTip(float age) {
        return BEAM_TOP * (1f - smoothstep(CHARGE_END, BEAM_LAND, age));
    }

    // ---- dome --------------------------------------------------------------------------------

    public static float domeRadius(float age, float maxRadius) {
        if (age < BEAM_END) return 0f;
        if (age < DOME_END) {
            float p = (age - BEAM_END) / (DOME_END - BEAM_END);
            return Math.max(1f, maxRadius * easeOutCubic(p));
        }
        return maxRadius * (1f + 0.06f * Mth.clamp((age - DOME_END) / (FADE_END - DOME_END), 0f, 1f));
    }

    public static float domeAlpha(float age) {
        if (age < BEAM_END || age >= FADE_END) return 0f;
        if (age < DOME_END) return 1f;
        float f = 1f - (age - DOME_END) / (FADE_END - DOME_END);
        return f * f;
    }

    /** Radius that block destruction may reach at this age (negative = nothing yet). */
    public static float breakFront(float age, float maxRadius) {
        if (age < BEAM_LAND) return -1f;
        if (age < BEAM_END) return CRATER_RADIUS * Mth.clamp((age - BEAM_LAND) / (BEAM_END - BEAM_LAND), 0f, 1f);
        return Math.max(CRATER_RADIUS, Math.min(maxRadius, domeRadius(age, maxRadius)));
    }

    // ---- screen effects (client) ---------------------------------------------------------------

    /** Camera shake strength at the impact point (1 = strong). */
    public static float shake(float age) {
        if (age < CHARGE_END) return 0.12f * smoothstep(20f, CHARGE_END, age);
        if (age < BEAM_END) {
            float land = age >= BEAM_LAND ? 0.9f * (float) Math.exp(-(age - BEAM_LAND) / 6f) : 0f;
            return 0.35f + land;
        }
        if (age < DOME_END) return 1.6f * (float) Math.exp(-(age - BEAM_END) / 12f) + 0.25f;
        if (age < FADE_END) return 0.25f * (1f - (age - DOME_END) / (FADE_END - DOME_END));
        return 0f;
    }

    /** White flash strength at the impact point (0..1). */
    public static float flash(float age) {
        float f = 0f;
        if (age >= CHARGE_END && age < BEAM_END) {
            f = age < BEAM_LAND ? 0.55f * smoothstep(CHARGE_END, BEAM_LAND, age)
                    : 0.55f * (float) Math.exp(-(age - BEAM_LAND) / 4f);
        }
        if (age >= BEAM_END - 1f && age < DOME_END) {
            f = Math.max(f, age < BEAM_END + 1f ? 1f : (float) Math.exp(-(age - BEAM_END - 1f) / 7f));
        }
        return f;
    }

    // ---- easing ------------------------------------------------------------------------------

    public static float smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    public static float easeOut(float t) {
        return 1f - (1f - t) * (1f - t);
    }

    public static float easeOutCubic(float t) {
        float u = 1f - Mth.clamp(t, 0f, 1f);
        return 1f - u * u * u;
    }

    private OrbitalTimeline() {}
}
