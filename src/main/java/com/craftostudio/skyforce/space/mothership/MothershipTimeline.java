package com.craftostudio.skyforce.space.mothership;

import com.craftostudio.skyforce.space.SpaceRemoteItem;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The mothership's script, shared by the server entity (position, damage, sounds) and the client visuals (drawn from the
 * same functions on a smooth clock, so the giant ship moves smoothly at any distance). Times in ticks since spawn.
 * <ol>
 * <li>0 - {@link #OPEN_END}: the portal tears open high in the sky (sound {@code portal_open});</li>
 * <li>- {@link #EMERGE_END}: the ship comes down out of the portal;</li>
 * <li>- {@link #GLIDE_END}: it glides above the target (hum);</li>
 * <li>- {@link #CORE_END}: its core opens;</li>
 * <li>- {@link #CHARGE_END}: it charges (rotating light rings);</li>
 * <li>- {@link #BEAM_END}: the green beam burns down to the target; the giant explosion at {@link #BLAST_AT};</li>
 * <li>- {@link #COOL_END}: the core closes;</li>
 * <li>- {@link #ENTER_END}: it rises back into the portal;</li>
 * <li>- {@link #CLOSE_END}: the portal closes (flash); removed at {@link #END}.</li>
 * </ol>
 */
public final class MothershipTimeline {
    // V7: short glide and a sudden charge (1.5 s) right after it comes out of the wormhole.
    public static final int OPEN_END = 25, EMERGE_END = 65, GLIDE_END = 100, CORE_END = 108, CHARGE_END = 138,
            BEAM_END = 188, COOL_END = 208, RETURN_END = 258, ENTER_END = 288, CLOSE_END = 313, END = 319;
    /** The beam reaches the ground 3 ticks after it fires; the explosion right after. */
    public static final int BEAM_LAND = CHARGE_END + 3, BLAST_AT = CHARGE_END + 5;
    /** Portal centre above the hover point (V7: low, the wormhole opens right in front of the target). */
    public static final double PORTAL_LIFT = 22.0;
    /** Attack modes (remote setting, saved on the entity): deep and precise beam, or wide sweeping barrage. */
    public static final int MODE_PRECISE = 0, MODE_WIDE = 1;

    /** Ship width in blocks (V7, 20 % smaller: 54 at power 1 to 80 at power 5). */
    public static float width(int power) {
        return 48.0f + 6.4f * SpaceRemoteItem.clampPower(power);
    }

    /** Hover height of the ship's centre above the target (54 to 78 blocks). */
    public static int hoverHeight(int power) {
        return 48 + 6 * SpaceRemoteItem.clampPower(power);
    }

    /** Portal radius for a ship of this width. */
    public static float portalRadius(float width) {
        return width * 0.62f;
    }

    /** Where the ship starts / ends, in the portal disc (drawn small there, see {@link #emergeScale}). */
    public static Vec3 hidden(Vec3 portal, float width) {
        return portal.add(0.0, width * 0.12, 0.0);
    }

    /**
     * Drawn size of the ship (0 = not drawn): it grows out of the vortex while it emerges (25 % to 100 %) and shrinks back
     * into it when it leaves, so it seems to come through the portal from every side, not only from below.
     */
    public static float emergeScale(float t) {
        if (t < OPEN_END || t >= ENTER_END) return 0.0f;
        if (t < EMERGE_END) return 0.25f + 0.75f * smooth((t - OPEN_END) / (EMERGE_END - OPEN_END));
        if (t >= RETURN_END) return 0.25f + 0.75f * (1.0f - smooth((t - RETURN_END) / (ENTER_END - RETURN_END)));
        return 1.0f;
    }

    /** Just below the portal once out. */
    public static Vec3 exit(Vec3 portal, float width) {
        return portal.add(0.0, -(width * 0.22 + 8.0), 0.0);
    }

    /** Ship centre at time {@code t}. */
    public static Vec3 shipPosition(Vec3 portal, Vec3 hover, float t, float width) {
        Vec3 hidden = hidden(portal, width), exit = exit(portal, width);
        if (t < OPEN_END) return hidden;
        if (t < EMERGE_END) return lerp(hidden, exit, smooth((t - OPEN_END) / (EMERGE_END - OPEN_END)));
        if (t < GLIDE_END) {
            float u = (t - EMERGE_END) / (GLIDE_END - EMERGE_END);
            // ease in and out, with a slight dip in the middle of the glide
            return lerp(exit, hover, smooth(u)).add(0.0, -6.0 * Mth.sin(u * Mth.PI), 0.0);
        }
        if (t < COOL_END) return hover.add(0.0, 0.8 * Mth.sin((t - GLIDE_END) * 0.07f), 0.0);
        if (t < RETURN_END) return lerp(hover, exit, smooth((t - COOL_END) / (RETURN_END - COOL_END)));
        if (t < ENTER_END) return lerp(exit, hidden, smooth((t - RETURN_END) / (ENTER_END - RETURN_END)));
        return hidden;
    }

    /** 0 closed .. 1 fully open. */
    public static float portalOpen(float t) {
        if (t < OPEN_END) return Mth.clamp(t / OPEN_END, 0.0f, 1.0f);
        if (t < ENTER_END) return 1.0f;
        return 1.0f - Mth.clamp((t - ENTER_END) / (CLOSE_END - ENTER_END), 0.0f, 1.0f);
    }

    /** Core opening, 0..1 (open from GLIDE_END to COOL_END). */
    public static float coreOpen(float t) {
        if (t < GLIDE_END) return 0.0f;
        if (t < CORE_END) return smooth((t - GLIDE_END) / (CORE_END - GLIDE_END));
        if (t < BEAM_END) return 1.0f;
        return 1.0f - smooth((t - BEAM_END) / (COOL_END - BEAM_END));
    }

    /** Charge, 0..1 from CORE_END to CHARGE_END, then 1 until the beam ends. */
    public static float charge(float t) {
        if (t < CORE_END) return 0.0f;
        if (t < CHARGE_END) return (t - CORE_END) / (CHARGE_END - CORE_END);
        return t < BEAM_END ? 1.0f : 0.0f;
    }

    /** True while the beam burns. */
    public static boolean beamOn(float t) {
        return t >= CHARGE_END && t < BEAM_END;
    }

    /** Beam length factor 0..1 (it shoots down in 3 ticks). */
    public static float beamReach(float t) {
        return Mth.clamp((t - CHARGE_END) / (BEAM_LAND - CHARGE_END), 0.0f, 1.0f);
    }

    /** Beam radius in blocks at this power (EXPLOSION_SCALE applied by the caller). */
    public static float beamRadius(int power) {
        return 2.5f + 0.7f * SpaceRemoteItem.clampPower(power);
    }

    /** Beam radius in this mode: thin and focused (precise) or broad (wide). */
    public static float beamRadius(int power, int mode) {
        return beamRadius(power) * (mode == MODE_WIDE ? 1.5f : 0.65f);
    }

    /** Half-length of the wide sweep for a blast (damage) radius: the swept beam stays inside the danger zone. */
    public static float sweep(float blastRadius) {
        return blastRadius * 0.55f;
    }

    /**
     * Where the beam hits at time {@code t}: the target (precise), or a point sweeping across it, perpendicular to the
     * wormhole-to-target line, from one side to the other and back (wide). {@code sweep} = half-length in blocks.
     */
    public static Vec3 beamPoint(Vec3 portal, Vec3 target, int mode, float sweep, float t) {
        if (mode != MODE_WIDE || sweep <= 0.0f) return target;
        double dx = target.x - portal.x, dz = target.z - portal.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0) { dx = 1.0; dz = 0.0; len = 1.0; }
        float u = Mth.clamp((t - BEAM_LAND) / (BEAM_END - BEAM_LAND), 0.0f, 1.0f);
        float k = -sweep * Mth.cos(u * Mth.TWO_PI); // -1 .. +1 .. -1: across the target and back, eased at the ends
        return target.add(-dz / len * k, 0.0, dx / len * k);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, float u) {
        return new Vec3(Mth.lerp(u, a.x, b.x), Mth.lerp(u, a.y, b.y), Mth.lerp(u, a.z, b.z));
    }

    public static float smooth(float u) {
        u = Mth.clamp(u, 0.0f, 1.0f);
        return u * u * (3.0f - 2.0f * u);
    }

    private MothershipTimeline() {}
}
