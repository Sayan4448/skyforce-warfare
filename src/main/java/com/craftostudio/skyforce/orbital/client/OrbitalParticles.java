package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import static com.craftostudio.skyforce.orbital.OrbitalTimeline.*;

/**
 * Client-side particles of a strike, spawned once per client tick from its {@link OrbitalVisual} (V4: no entity).
 * Forced (visible beyond 32 blocks) but scaled by the player's particle setting.
 */
final class OrbitalParticles {
    private static final OrbitalTimeline.Ring RING = new OrbitalTimeline.Ring();
    private static final float[] P = new float[3], Q = new float[3];

    /** Particles of the strike's whole age {@code age} (OrbitalVisuals calls it once per whole age). */
    static void tick(ClientLevel level, OrbitalVisual strike, int age, float density) {
        OrbitalTimeline t = strike.timeline;
        RandomSource rnd = level.random;
        double x = strike.x, y = strike.y, z = strike.z;
        float radius = strike.radius;

        if (age < CHARGE_END) {
            // energy spiralling inward from each ring toward the core
            for (int i = 0; i < RING_COUNT; i++) {
                if (!OrbitalTimeline.ring(i, age, RING)) continue;
                for (int k = n(2f, density, rnd); k > 0; k--) {
                    float ang = rnd.nextFloat() * 360f;
                    OrbitalTimeline.ringPoint(RING, ang, RING.radius, P);
                    OrbitalTimeline.ringPoint(RING, ang + 5f * RING.direction, RING.radius, Q);
                    float tx = Q[0] - P[0], ty = Q[1] - P[1], tz = Q[2] - P[2];
                    float tl = Math.max(1e-4f, Mth.sqrt(tx * tx + ty * ty + tz * tz));
                    add(level, ParticleTypes.END_ROD, x + P[0], y + P[1], z + P[2],
                            -P[0] * 0.04 + tx / tl * 0.25, (FOCUS_HEIGHT - P[1]) * 0.04 + ty / tl * 0.25, -P[2] * 0.04 + tz / tl * 0.25);
                }
            }
            float core = t.coreSize(age);
            for (int k = n(core > 0 ? 2f : 0f, density, rnd); k > 0; k--) {
                double dx = rnd.nextGaussian(), dy = rnd.nextGaussian(), dz = rnd.nextGaussian();
                double l = Math.max(1e-4, Math.sqrt(dx * dx + dy * dy + dz * dz)) / (core * 1.6);
                add(level, ParticleTypes.ELECTRIC_SPARK, x + dx / l, y + FOCUS_HEIGHT + dy / l, z + dz / l, -dx / l * 0.1, -dy / l * 0.1, -dz / l * 0.1);
            }
            if (age > 25) { // sparks rising from the blast-zone edge
                for (int k = n(3f, density, rnd); k > 0; k--) {
                    float ang = rnd.nextFloat() * Mth.TWO_PI;
                    add(level, ParticleTypes.END_ROD, x + Mth.cos(ang) * radius, y + 0.3, z + Mth.sin(ang) * radius, 0, 0.06 + rnd.nextFloat() * 0.08, 0);
                }
            }
            if (age >= CHARGE_END - 2) burst(level, rnd, ParticleTypes.FIREWORK, x, y + FOCUS_HEIGHT, z, n(12f, density, rnd), 0.7);
            return;
        }

        if (age < t.beamEnd) {
            if (age == BEAM_LAND) { // impact
                add(level, ParticleTypes.EXPLOSION_EMITTER, x, y + 1, z, 0, 0, 0);
                ring(level, rnd, ParticleTypes.FLAME, x, y + 0.5, z, 1.5f, n(40f, density, rnd), 0.6, 0.3);
                ring(level, rnd, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 2f, n(25f, density, rnd), 0.35, 0.15);
                burst(level, rnd, ParticleTypes.LAVA, x, y + 0.5, z, n(20f, density, rnd), 0.2);
            }
            if (age >= BEAM_LAND) {
                for (int k = n(2f, density, rnd); k > 0; k--) add(level, ParticleTypes.LAVA, x + gauss(rnd, 1.5), y + 0.5, z + gauss(rnd, 1.5), 0, 0, 0);
                ring(level, rnd, ParticleTypes.FLAME, x, y + 0.3, z, 1f + rnd.nextFloat() * 2f, n(4f, density, rnd), 0.25, 0.12);
                ring(level, rnd, ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y + 0.5, z, 3f + rnd.nextFloat() * 2f, n(1.5f, density, rnd), 0.02, 0.09);
                ring(level, rnd, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 3f + rnd.nextFloat() * 3f, n(1.5f, density, rnd), 0.08, 0.04);
                for (int k = n(4f, density, rnd); k > 0; k--) { // sparks thrown off the column
                    float ang = rnd.nextFloat() * Mth.TWO_PI;
                    double h = rnd.nextFloat() * 8f;
                    add(level, ParticleTypes.ELECTRIC_SPARK, x + Mth.cos(ang) * 1.5, y + h, z + Mth.sin(ang) * 1.5, Mth.cos(ang) * 0.4, 0.05, Mth.sin(ang) * 0.4);
                }
                for (int k = n(3f, density, rnd); k > 0; k--) { // energy streaming down the beam
                    add(level, ParticleTypes.END_ROD, x + gauss(rnd, 0.5), y + 2 + rnd.nextFloat() * 60f, z + gauss(rnd, 0.5), 0, -0.8 - rnd.nextFloat() * 0.6, 0);
                }
                for (int k = n(1.5f, density, rnd); k > 0; k--) {
                    float ang = rnd.nextFloat() * Mth.TWO_PI;
                    add(level, ParticleTypes.FIREWORK, x + Mth.cos(ang) * 1.2, y + rnd.nextFloat() * 30f, z + Mth.sin(ang) * 1.2,
                            Mth.cos(ang) * 0.3, 0, Mth.sin(ang) * 0.3);
                }
            }
            if (age >= t.beamEnd - 6) { // energy gathering before the burst
                for (int k = n(8f, density, rnd); k > 0; k--) {
                    float ang = rnd.nextFloat() * Mth.TWO_PI, d = 6f + rnd.nextFloat() * 4f;
                    add(level, ParticleTypes.END_ROD, x + Mth.cos(ang) * d, y + 0.5 + rnd.nextFloat() * 3f, z + Mth.sin(ang) * d,
                            -Mth.cos(ang) * 0.5, 0, -Mth.sin(ang) * 0.5);
                }
            }
            return;
        }

        if (age < t.domeEnd) {
            float r = t.domeRadius(age, radius);
            if (age == t.beamEnd) { // burst
                for (int k = 0; k < 3; k++) add(level, ParticleTypes.EXPLOSION_EMITTER, x + gauss(rnd, 3), y + 1, z + gauss(rnd, 3), 0, 0, 0);
                add(level, ParticleTypes.FLASH, x, y + 2, z, 0, 0, 0);
                ring(level, rnd, ParticleTypes.CLOUD, x, y + 0.5, z, 2f, n(60f, density, rnd), 1.0 + rnd.nextFloat() * 0.6, 0.05);
                ring(level, rnd, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, 3f, n(30f, density, rnd), 0.8, 0.1);
            }
            ring(level, rnd, ParticleTypes.CLOUD, x, y + 0.5, z, r, n(6f, density, rnd), 0.25, 0.05);
            ring(level, rnd, ParticleTypes.LARGE_SMOKE, x, y + 0.5, z, r, n(2f, density, rnd), 0.1, 0.05);
            ring(level, rnd, ParticleTypes.FLAME, x, y + 0.5, z, r, n(2f, density, rnd), 0.1, 0.05);
            for (int k = n(4f, density, rnd); k > 0; k--) { // sparkles on the dome shell
                double dx = rnd.nextGaussian(), dy = Math.abs(rnd.nextGaussian()), dz = rnd.nextGaussian();
                double l = Math.max(1e-4, Math.sqrt(dx * dx + dy * dy + dz * dz));
                add(level, ParticleTypes.END_ROD, x + dx / l * r, y + dy / l * r, z + dz / l * r, dx / l * 0.03, dy / l * 0.03, dz / l * 0.03);
            }
            return;
        }

        if (age < t.fadeEnd) { // smoke column, embers in the crater, falling ash
            for (int k = n(1.5f, density, rnd); k > 0; k--) {
                add(level, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, x + gauss(rnd, 3), y + 0.5, z + gauss(rnd, 3), 0, 0.12, 0);
            }
            for (int k = n(2f, density, rnd); k > 0; k--) {
                double dx = rnd.nextGaussian(), dy = -Math.abs(rnd.nextGaussian()), dz = rnd.nextGaussian();
                double l = Math.max(1e-4, Math.sqrt(dx * dx + dy * dy + dz * dz)) / (radius * 0.9);
                add(level, rnd.nextBoolean() ? ParticleTypes.FLAME : ParticleTypes.LAVA, x + dx / l, y + dy / l + 0.5, z + dz / l, 0, 0.02, 0);
            }
            for (int k = n(6f, density, rnd); k > 0; k--) {
                add(level, ParticleTypes.WHITE_ASH, x + gauss(rnd, radius * 0.6), y + rnd.nextFloat() * radius, z + gauss(rnd, radius * 0.6), 0, -0.02, 0);
            }
        }
    }

    /** Random rounding of {@code base * density} so low densities still emit occasionally. */
    private static int n(float base, float density, RandomSource rnd) {
        float f = base * density;
        int i = (int) f;
        return rnd.nextFloat() < f - i ? i + 1 : i;
    }

    private static double gauss(RandomSource rnd, double spread) {
        return rnd.nextGaussian() * spread;
    }

    /** {@code count} particles on a horizontal circle of radius {@code r}, moving outward (and up by {@code up}). */
    private static void ring(ClientLevel level, RandomSource rnd, ParticleOptions type, double x, double y, double z, float r,
                             int count, double out, double up) {
        for (int k = 0; k < count; k++) {
            float ang = rnd.nextFloat() * Mth.TWO_PI;
            float c = Mth.cos(ang), s = Mth.sin(ang);
            add(level, type, x + c * r, y, z + s * r, c * out, up * (0.5 + rnd.nextFloat()), s * out);
        }
    }

    /** {@code count} particles from one point in random directions at {@code speed}. */
    private static void burst(ClientLevel level, RandomSource rnd, ParticleOptions type, double x, double y, double z, int count, double speed) {
        for (int k = 0; k < count; k++) {
            add(level, type, x, y, z, rnd.nextGaussian() * speed, rnd.nextGaussian() * speed, rnd.nextGaussian() * speed);
        }
    }

    private static void add(ClientLevel level, ParticleOptions type, double x, double y, double z, double vx, double vy, double vz) {
        level.addParticle(type, true, x, y, z, vx, vy, vz);
    }

    private OrbitalParticles() {}
}
