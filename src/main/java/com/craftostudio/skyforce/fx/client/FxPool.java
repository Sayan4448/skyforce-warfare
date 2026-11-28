package com.craftostudio.skyforce.fx.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombDraw;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-only pool of light-weight effect sprites (V6 VFX): flashes, fireballs, smoke columns, sparks, debris, rings,
 * scorch marks, trail puffs. Hard capped at {@link #CAP}; {@link SkyFx} scales every spawn by distance (LOD).
 * Drawn camera-relative through {@link BombDraw} (same render types as the bomb visuals).
 */
final class FxPool {
    static final int CAP = 1400;

    enum Kind { GLOW, FLAME, STAR, SPARK, PUFF, DEBRIS, RING, SCORCH }

    static final RenderType GLOW = BombRenderTypes.glow(BombRenderTypes.GLOW);
    static final RenderType FLAME = BombRenderTypes.glow(BombRenderTypes.FLAME);
    static final RenderType SPARK = BombRenderTypes.glow(BombRenderTypes.SPARK);
    static final RenderType RING = BombRenderTypes.glow(BombRenderTypes.RING);
    static final RenderType STAR = BombRenderTypes.glow(new ResourceLocation(SkyForce.MOD_ID, "textures/effect/fx/muzzle_star.png"));
    static final RenderType PUFF = BombRenderTypes.smoke(BombRenderTypes.PUFF);
    static final RenderType DISC = BombRenderTypes.smoke(BombRenderTypes.DISC);

    static final class P {
        Kind kind;
        double x, y, z, ox, oy, oz, vx, vy, vz;
        float size0, size1, r0, g0, b0, r1, g1, b1, alpha, rot, spin;
        float gravity, drag = 1.0f, fadeIn;
        double floor = -Double.MAX_VALUE;
        int age, life;
        boolean trail;   // debris: sheds small smoke puffs

        P color(float r, float g, float b) { r0 = r1 = r; g0 = g1 = g; b0 = b1 = b; return this; }
        P to(float r, float g, float b) { r1 = r; g1 = g; b1 = b; return this; }
        P vel(double x, double y, double z) { vx = x; vy = y; vz = z; return this; }
        P phys(float gravity, float drag) { this.gravity = gravity; this.drag = drag; return this; }
        /** Places it where it was one tick ago too: drawn interpolated like an entity moving at its velocity. */
        P moving() { ox = x - vx; oy = y - vy; oz = z - vz; return this; }
    }

    private final List<P> live = new ArrayList<>();
    private final List<P> born = new ArrayList<>();

    int size() {
        return live.size() + born.size();
    }

    boolean full(int reserve) {
        return size() + reserve > CAP;
    }

    /** New sprite, or null when the pool is full (callers just skip it). */
    P add(Kind kind, double x, double y, double z, float size0, float size1, int life, float alpha) {
        // keep the last 200 slots for short-lived glows so long smoke/scorch cannot starve them
        if (size() >= CAP || (life > 40 && full(200))) return null;
        P p = new P();
        p.kind = kind;
        p.x = p.ox = x;
        p.y = p.oy = y;
        p.z = p.oz = z;
        p.size0 = size0;
        p.size1 = size1;
        p.life = Math.max(1, life);
        p.alpha = alpha;
        p.rot = (float) (Math.random() * Mth.TWO_PI);
        born.add(p);
        return p;
    }

    void clear() {
        live.clear();
        born.clear();
    }

    void tick() {
        List<P> shed = null;
        for (int i = live.size() - 1; i >= 0; i--) {
            P p = live.get(i);
            if (++p.age >= p.life) {
                live.set(i, live.get(live.size() - 1));
                live.remove(live.size() - 1);
                continue;
            }
            p.ox = p.x;
            p.oy = p.y;
            p.oz = p.z;
            p.x += p.vx;
            p.y += p.vy;
            p.z += p.vz;
            if (p.y < p.floor) {
                p.y = p.floor;
                p.vx *= 0.3;
                p.vz *= 0.3;
                p.vy = 0.0;
                p.trail = false;
            }
            p.vx *= p.drag;
            p.vy = p.vy * p.drag - p.gravity;
            p.vz *= p.drag;
            p.rot += p.spin;
            if (p.trail && (p.age & 1) == 0) {
                if (shed == null) shed = new ArrayList<>();
                shed.add(p);
            }
        }
        live.addAll(born);
        born.clear();
        if (shed != null) {
            for (P d : shed) {
                P s = add(Kind.PUFF, d.x, d.y, d.z, 0.25f, 0.9f, 18, 0.45f);
                if (s != null) s.color(0.3f, 0.28f, 0.26f).to(0.18f, 0.18f, 0.18f).vel(0.0, 0.02, 0.0);
            }
        }
    }

    void render(BombDraw draw, float pt) {
        for (P p : live) {
            float t = Mth.clamp((p.age + pt) / p.life, 0.0f, 1.0f);
            double x = Mth.lerp(pt, p.ox, p.x), y = Mth.lerp(pt, p.oy, p.y), z = Mth.lerp(pt, p.oz, p.z);
            float e = 1.0f - (1.0f - t) * (1.0f - t);   // size eases out
            float size = p.size0 + (p.size1 - p.size0) * e;
            float r = Mth.lerp(t, p.r0, p.r1), g = Mth.lerp(t, p.g0, p.g1), b = Mth.lerp(t, p.b0, p.b1);
            float a = p.alpha * (p.fadeIn > 0.0f ? Mth.clamp(t / p.fadeIn, 0.0f, 1.0f) : 1.0f);
            float rot = p.rot + p.spin * pt;
            switch (p.kind) {
                case GLOW -> draw.sprite(GLOW, false, x, y, z, size, rot, r, g, b, a * (1.0f - t * t));
                case FLAME -> draw.sprite(FLAME, false, x, y, z, size, rot, r, g, b, a * (1.0f - t) * (1.0f - t * 0.5f));
                case STAR -> draw.sprite(STAR, false, x, y, z, size, rot, r, g, b, a * (1.0f - t));
                case SPARK -> {
                    Vec3 head = new Vec3(x, y, z);
                    double sp = Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz);
                    double len = Math.min(2.5, sp * 1.6 + 0.15) / Math.max(sp, 1.0e-4);
                    Vec3 tail = head.subtract(p.vx * len, p.vy * len, p.vz * len);
                    draw.streak(SPARK, tail, head, size, r, g, b, a * (1.0f - t));
                }
                case PUFF, DEBRIS -> draw.sprite(PUFF, true, x, y, z, size, rot, r, g, b, a * (1.0f - t));
                case RING -> draw.ring(RING, x, y, z, size * 0.86f, size, 40, 1.0f, 0.0f, r, g, b, a * (1.0f - t));
                case SCORCH -> draw.flat(DISC, true, x, y, z, size, p.rot, r, g, b, a * (t < 0.7f ? 1.0f : (1.0f - t) / 0.3f));
            }
        }
    }
}
