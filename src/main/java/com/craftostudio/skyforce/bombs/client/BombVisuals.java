package com.craftostudio.skyforce.bombs.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.BombType;
import com.craftostudio.skyforce.bombs.BombVisualMessage;
import com.craftostudio.skyforce.bombs.EmpEffect;
import com.craftostudio.skyforce.bombs.SmokeZones;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client: draws every bomb effect from the {@link BombVisualMessage}s (so they are seen from far away, beyond entity
 * tracking): mushroom cloud, fireballs, shockwave rings, fire sheet, vapour, black hole, frost, storm cloud, dust,
 * smoke dome, shrapnel streaks. Also the near particles, the camera shake (client config screenShake, accessibility
 * slider), the white flash and the EMP static (GUI overlay), and the client side of the EMP engine cut.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BombVisuals {
    private static final RenderType PUFF = BombRenderTypes.smoke(BombRenderTypes.PUFF);
    private static final RenderType HOLE = BombRenderTypes.smoke(BombRenderTypes.DISC);
    private static final RenderType GLOW = BombRenderTypes.glow(BombRenderTypes.GLOW);
    private static final RenderType FLAME = BombRenderTypes.glow(BombRenderTypes.FLAME);
    private static final RenderType RING = BombRenderTypes.glow(BombRenderTypes.RING);
    private static final RenderType SWIRL = BombRenderTypes.glow(BombRenderTypes.SWIRL);
    private static final RenderType SPARK = BombRenderTypes.glow(BombRenderTypes.SPARK);
    private static final RenderType SHELL = BombRenderTypes.glow(BombRenderTypes.SHELL);

    private static final int RADIATION_END = 40 + 1200;
    /** Radiation zone radius in units of the nuke radius: NukeBehavior.ZONE (1.1 x the 3x wide crater). */
    private static final float NUKE_ZONE = 3.3f;
    private static final double PARTICLE_RANGE = 96.0;

    /** One bomb effect being drawn. Times are client game ticks. */
    static final class Visual {
        final int id;
        final BombType type;
        final Vec3 pos;
        final float radius;
        final int flags;
        final float[] rnd = new float[512];
        long start;
        long phaseStart = Long.MIN_VALUE;
        Vec3 aux;
        int duration;

        Visual(int id, BombType type, Vec3 pos, float radius, int flags) {
            this.id = id;
            this.type = type;
            this.pos = pos;
            this.radius = radius;
            this.flags = flags;
            this.aux = pos;
            RandomSource random = RandomSource.create(id * 31L + type.ordinal());
            for (int i = 0; i < rnd.length; i++) rnd[i] = random.nextFloat();
            duration = type.visualTicks();
            if (type == BombType.NUKE && (flags & BombVisualMessage.FLAG_RADIATION) != 0) duration = RADIATION_END;
        }

        float r(int i) {
            return rnd[i & 511];
        }

        float age(long now, float pt) {
            return now - start + pt;
        }

        /** Ticks since the second phase, or -1 before it. */
        float phase(long now, float pt) {
            return phaseStart == Long.MIN_VALUE || now < phaseStart ? -1.0f : now - phaseStart + pt;
        }
    }

    private static final Map<Integer, Visual> VISUALS = new LinkedHashMap<>();
    private static final BombDraw DRAW = new BombDraw();
    private static ClientLevel lastLevel;

    /** From a {@link BombVisualMessage}: adds the effect or re-syncs its clock and phase. */
    static void upsert(BombVisualMessage m) {
        Minecraft mc = Minecraft.getInstance();
        BombType type = BombType.byOrdinal(m.type);
        if (mc.level == null || type == null) return;
        checkLevel(mc);
        long now = mc.level.getGameTime();
        Vec3 pos = new Vec3(m.x, m.y, m.z);
        Visual v = VISUALS.get(m.effectId);
        if (v == null || v.type != type) {
            v = new Visual(m.effectId, type, pos, Mth.clamp(m.radius, 1.0f, 128.0f), m.flags);
            v.start = now - m.age;
            VISUALS.put(m.effectId, v);
        } else if (Math.abs(now - m.age - v.start) > 3) {
            v.start = now - m.age;
        }
        if (m.phaseAge >= 0) {
            long ps = now - m.phaseAge;
            if (v.phaseStart == Long.MIN_VALUE || Math.abs(ps - v.phaseStart) > 3) v.phaseStart = ps;
            v.aux = new Vec3(m.ax, m.ay, m.az);
        }
        if (type == BombType.SMOKE) {
            SmokeZones.add(mc.level, pos.add(0.0, SmokeZones.LIFT, 0.0), v.radius + 1.0, Math.max(1, SmokeZones.SMOKE_TICKS - m.age));
        }
    }

    private static void checkLevel(Minecraft mc) {
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            VISUALS.clear();
            BombClientState.clear();
            SmokeZones.clientClear();
        }
    }

    // ---- ticking -------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        checkLevel(mc);
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        // EMP: no thrust for EMP'd vehicles (after the level tick, so their next tick reads 0 power)
        Iterator<Map.Entry<Integer, Long>> emp = EmpEffect.clientEntries().entrySet().iterator();
        while (emp.hasNext()) {
            Map.Entry<Integer, Long> e = emp.next();
            if (e.getValue() <= now) {
                emp.remove();
                continue;
            }
            Entity vehicle = mc.level.getEntity(e.getKey());
            if (vehicle != null) EmpEffect.killEngine(vehicle);
        }
        if (mc.isPaused()) return;
        Iterator<Visual> it = VISUALS.values().iterator();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        int density = switch (mc.options.particles().get()) {
            case ALL -> 3;
            case DECREASED -> 2;
            default -> 0;
        };
        while (it.hasNext()) {
            Visual v = it.next();
            float t = v.age(now, 0.0f);
            if (t > v.duration || t < -40) {
                it.remove();
                continue;
            }
            if (density > 0 && cam.distanceToSqr(v.pos) < Mth.square(PARTICLE_RANGE + v.radius)) particles(mc.level, v, t, density, cam);
            if (v.type == BombType.NUKE && mc.player != null) geiger(mc, v, radiation(v, t, mc.player.position()));
        }
    }

    /** Radiation strength (0 outside, 1 at ground zero) at {@code at}, while the nuke's zone lasts; same zone as the server. */
    private static float radiation(Visual v, float t, Vec3 at) {
        if ((v.flags & BombVisualMessage.FLAG_RADIATION) == 0 || t <= 40 || t >= RADIATION_END) return 0.0f;
        double zone = v.radius * NUKE_ZONE;
        double d = Math.sqrt(Mth.square(at.x - v.pos.x) + Mth.square(at.z - v.pos.z) + Mth.square(Math.max(0.0, Math.abs(at.y - v.pos.y) - 8.0)));
        return (float) Mth.clamp(1.0 - d / zone, 0.0, 1.0);
    }

    /** Geiger counter in the zone: random clicks (vanilla comparator click, high-pitched), denser near ground zero. */
    private static void geiger(Minecraft mc, Visual v, float k) {
        if (k <= 0.0f) return;
        RandomSource rand = mc.level.getRandom();
        int clicks = (rand.nextFloat() < 0.15f + 0.85f * k ? 1 : 0) + (rand.nextFloat() < k * k ? 1 : 0) + (rand.nextFloat() < k * k * k ? 1 : 0);
        Vec3 p = mc.player.position();
        for (int i = 0; i < clicks; i++) {
            mc.level.playLocalSound(p.x, p.y + 1.0, p.z, SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS,
                    0.18f + 0.2f * k, 1.7f + rand.nextFloat() * 0.3f, false);
        }
    }

    /** A few near particles per tick (vanilla only shows them within 32 blocks anyway). */
    private static void particles(ClientLevel level, Visual v, float t, int n, Vec3 cam) {
        RandomSource rand = level.getRandom();
        Vec3 c = v.pos;
        float r = v.radius;
        switch (v.type) {
            case NUKE -> {
                if (t < 200) for (int i = 0; i < n; i++) around(level, rand, ParticleTypes.LARGE_SMOKE, c, r * 1.2, 2.0, 0.0, 0.15, 0.0);
                float k = radiation(v, t, cam);
                if (k > 0.0f) {
                    for (int i = 0; i < n * (1 + Math.round(3.0f * k)); i++) {
                        level.addParticle(new DustParticleOptions(new Vector3f(0.35f, 1.0f, 0.2f), 0.8f + 0.8f * rand.nextFloat()),
                                cam.x + (rand.nextDouble() - 0.5) * 14, cam.y + (rand.nextDouble() - 0.6) * 6, cam.z + (rand.nextDouble() - 0.5) * 14, 0, 0.02, 0);
                    }
                    if (rand.nextFloat() < k) {  // glowing motes rising off the irradiated floor
                        level.addParticle(ParticleTypes.GLOW, cam.x + (rand.nextDouble() - 0.5) * 10, cam.y - 1.5, cam.z + (rand.nextDouble() - 0.5) * 10, 0, 0.05, 0);
                    }
                }
            }
            case NAPALM -> {
                if (t < 200) {
                    float sheet = r * Math.min(1.0f, t / 16.0f);
                    for (int i = 0; i < n * 2; i++) around(level, rand, ParticleTypes.FLAME, c, sheet, 0.3, 0.0, 0.04, 0.0);
                    for (int i = 0; i < n; i++) around(level, rand, ParticleTypes.LARGE_SMOKE, c, sheet, 1.0, 0.0, 0.12, 0.0);
                    if (rand.nextInt(3) == 0) around(level, rand, ParticleTypes.LAVA, c, sheet, 0.3, 0.0, 0.0, 0.0);
                }
            }
            case THERMOBARIC -> {
                if (t < 20) for (int i = 0; i < n; i++) around(level, rand, ParticleTypes.CLOUD, c, r * 0.7, 1.0, 0.0, 0.02, 0.0);
                else if (t < 60) for (int i = 0; i < n; i++) around(level, rand, ParticleTypes.LARGE_SMOKE, c, r * 0.8, 2.0, 0.0, 0.1, 0.0);
            }
            case BUNKER_BUSTER -> {
                if (t < 30) for (int i = 0; i < n; i++) around(level, rand, ParticleTypes.CAMPFIRE_COSY_SMOKE, c, 2.0, 0.5, 0.0, 0.05, 0.0);
            }
            case TITAN -> {
                if (t < 120) for (int i = 0; i < n * 2; i++) around(level, rand, ParticleTypes.LARGE_SMOKE, c, r * 1.4, 1.5, 0.0, 0.08, 0.0);
            }
            case EMP -> {
                if (t < 40) for (int i = 0; i < n * 3; i++) around(level, rand, ParticleTypes.ELECTRIC_SPARK, c, r * Math.min(1.0f, t / 15.0f), 6.0, 0.0, 0.0, 0.0);
            }
            case SINGULARITY -> {
                if (t < 100) {
                    Vec3 core = c.add(0.0, 3.0, 0.0);
                    for (int i = 0; i < n * 3; i++) {
                        double a = rand.nextDouble() * Math.PI * 2, d = 4.0 + rand.nextDouble() * 10.0;
                        Vec3 p = core.add(Math.cos(a) * d, (rand.nextDouble() - 0.5) * 4.0, Math.sin(a) * d);
                        Vec3 vel = core.subtract(p).scale(0.08);
                        level.addParticle(rand.nextBoolean() ? ParticleTypes.REVERSE_PORTAL : ParticleTypes.PORTAL, p.x, p.y, p.z, vel.x, vel.y, vel.z);
                    }
                }
            }
            case CRYO -> {
                if (t < 160) for (int i = 0; i < n * 2; i++) around(level, rand, ParticleTypes.SNOWFLAKE, c, r, 4.0, 0.0, -0.02, 0.0);
            }
            case TESLA -> {
                if (t >= 8 && t < 108) for (int i = 0; i < n * 2; i++) around(level, rand, ParticleTypes.ELECTRIC_SPARK, c.add(0.0, 18.0, 0.0), r, 3.0, 0.0, -0.1, 0.0);
            }
            case SEISMIC -> {
                if (t < 100) for (int i = 0; i < n * 2; i++) around(level, rand, ParticleTypes.CAMPFIRE_COSY_SMOKE, c, r, 0.3, 0.0, 0.03, 0.0);
            }
            case SMOKE -> {
                if (t < 380) for (int i = 0; i < n; i++) around(level, rand, ParticleTypes.CAMPFIRE_COSY_SMOKE, c, r * 0.8, 3.0, 0.0, 0.02, 0.0);
            }
            case SHRAPNEL -> {
                if (t < 2) for (int i = 0; i < 30; i++) {
                    Vec3 p = c.add(0.0, 2.5, 0.0);
                    level.addParticle(ParticleTypes.CRIT, p.x, p.y, p.z, rand.nextGaussian(), rand.nextGaussian() * 0.5, rand.nextGaussian());
                }
            }
        }
    }

    /** One particle at a random point of a disc of radius {@code spread} around {@code c}, up to {@code height} above it. */
    private static void around(ClientLevel level, RandomSource rand, ParticleOptions type, Vec3 c, double spread, double height,
                               double vx, double vy, double vz) {
        double a = rand.nextDouble() * Math.PI * 2.0, d = Math.sqrt(rand.nextDouble()) * spread;
        level.addParticle(type, c.x + Math.cos(a) * d, c.y + 0.2 + rand.nextDouble() * height, c.z + Math.sin(a) * d, vx, vy, vz);
    }

    // ---- rendering -----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || VISUALS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float pt = event.getPartialTick();
        DRAW.begin(event.getCamera(), mc.level.getSkyDarken(pt));
        DRAW.markLate(HOLE);
        for (Visual v : VISUALS.values()) {
            float t = v.age(now, pt);
            if (t < 0.0f || t > v.duration) continue;
            draw(v, t, v.phase(now, pt), now);
        }
        DRAW.flush(mc.renderBuffers().bufferSource(), event.getPoseStack().last().pose(), farPlane(event.getProjectionMatrix(), mc));
    }

    /**
     * Far plane of this frame's projection, read from the matrix (a mod may change it), else vanilla's
     * {@code getDepthFar()} (4 × the render distance in blocks). The matrix is P·M: the JOML perspective P
     * (m22 = A = (f + n) / (n - f), m32 = B = 2fn / (n - f), m23 = -1, so f = B / (A + 1)) times the view bobbing M
     * (affine), which gives m22 = A·r, m23 = -r, m32 = A·t + B, m33 = -t (r, t: M's z-z term and z translation).
     */
    private static float farPlane(Matrix4f projection, Minecraft mc) {
        float r = -projection.m23();
        if (r > 0.5f) {
            float a = projection.m22() / r;
            float b = projection.m32() + a * projection.m33();
            float denom = a + 1.0f;
            float far = Math.abs(denom) > 1.0e-9f ? b / denom : Float.NaN;
            if (far > 16.0f && far < 1.0e7f) return far;
        }
        return mc.gameRenderer.getDepthFar();
    }

    private static float ss(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static float fadeOut(float t, float from, float to) {
        return 1.0f - ss(from, to, t);
    }

    private static float ease(float t, float ticks) {
        float x = Mth.clamp(t / ticks, 0.0f, 1.0f);
        return 1.0f - (1.0f - x) * (1.0f - x);
    }

    private static void draw(Visual v, float t, float pa, long now) {
        switch (v.type) {
            case NUKE -> nuke(v, t);
            case NAPALM -> napalm(v, t);
            case THERMOBARIC -> thermobaric(v, t, pa >= 0 ? pa : t - 20.0f);
            case BUNKER_BUSTER -> bunker(v, t, pa);
            case TITAN -> titan(v, t);
            case EMP -> emp(v, t, now);
            case SINGULARITY -> singularity(v, t, pa >= 0 ? pa : t - 100.0f, now);
            case CRYO -> cryo(v, t);
            case TESLA -> tesla(v, t, now);
            case SEISMIC -> seismic(v, t);
            case SMOKE -> smoke(v, t);
            case SHRAPNEL -> shrapnel(v, t);
        }
    }

    /**
     * Mushroom cloud: a rolling torus cap (puffs turning around the tube), its filled top, the stem, the base surge and
     * the condensation collar. Incandescent at first (additive glow under the puffs), cooling to grey-brown.
     */
    private static void mushroom(Visual v, float t, float size, float height, float heatTau, float fade) {
        Vec3 c = v.pos;
        float heat = (float) Math.exp(-t / heatTau);
        float rise = 1.0f - (float) Math.exp(-t / (heatTau * 1.6f));
        float capY = size * 0.35f + size * height * rise;
        float rc = size * (0.30f + 0.55f * rise), rt = size * (0.20f + 0.22f * rise), stemR = size * (0.10f + 0.10f * rise);
        float alpha = 0.92f * ss(0.0f, 6.0f, t) * fade;
        float roll = t * 0.012f;
        // cap torus
        for (int i = 0; i < 72; i++) {
            float th = i / 72.0f * Mth.TWO_PI + v.r(i) * 0.2f;
            float ph = v.r(i + 100) * Mth.TWO_PI + roll;
            float sp = Mth.sin(ph), cp = Mth.cos(ph);
            float radial = rc + rt * cp;
            double x = c.x + Mth.cos(th) * radial, y = c.y + capY + rt * sp * 0.8f, z = c.z + Mth.sin(th) * radial;
            float s = rt * (0.75f + 0.5f * v.r(i + 200));
            float grey = 0.40f + 0.16f * sp + 0.08f * v.r(i + 250);
            float hot = heat * (0.65f - 0.35f * sp);
            DRAW.sprite(PUFF, true, x, y, z, s, v.r(i + 300) * 6.28f + t * 0.003f,
                    Mth.lerp(hot, grey * 1.02f, 1.0f), Mth.lerp(hot, grey * 0.96f, 0.5f), Mth.lerp(hot, grey * 0.9f, 0.18f), alpha);
            if (heat > 0.04f) DRAW.sprite(GLOW, false, x, y, z, s * 0.9f, 0.0f, 1.0f, 0.45f, 0.12f, heat * 0.7f * fade);
        }
        // filled top of the cap
        for (int i = 0; i < 18; i++) {
            float th = v.r(i + 400) * Mth.TWO_PI, d = rc * 0.85f * Mth.sqrt(v.r(i + 420));
            double x = c.x + Mth.cos(th) * d, y = c.y + capY + rt * (0.5f + 0.3f * v.r(i + 440)), z = c.z + Mth.sin(th) * d;
            float grey = 0.5f + 0.1f * v.r(i + 460);
            DRAW.sprite(PUFF, true, x, y, z, rt * 1.1f, v.r(i + 480) * 6.28f, Mth.lerp(heat * 0.5f, grey, 1.0f),
                    Mth.lerp(heat * 0.5f, grey * 0.95f, 0.55f), Mth.lerp(heat * 0.5f, grey * 0.9f, 0.2f), alpha);
        }
        // stem, only up to the cap
        for (int i = 0; i < 26; i++) {
            float h = i / 26.0f;
            float y = h * (capY - rt * 0.3f);
            float j = stemR * 0.4f * (v.r(i + 500) - 0.5f);
            float s = stemR * (1.1f + 0.4f * v.r(i + 30)) * (1.0f - 0.25f * h);
            float dust = 1.0f - h;
            float grey = 0.38f + 0.12f * h;
            float hot = heat * (1.0f - h * 0.5f);
            DRAW.sprite(PUFF, true, c.x + j, c.y + y, c.z + j * 0.7f, s, v.r(i + 60) * 6.28f - t * 0.004f,
                    Mth.lerp(hot, grey + 0.1f * dust, 1.0f), Mth.lerp(hot, grey + 0.04f * dust, 0.5f), Mth.lerp(hot, grey - 0.02f * dust, 0.15f), alpha * 0.95f);
            if (hot > 0.05f) DRAW.sprite(GLOW, false, c.x + j, c.y + y, c.z, s * 0.8f, 0.0f, 1.0f, 0.5f, 0.15f, hot * 0.6f * fade);
        }
        // base surge: dust rolling out on the ground
        float surge = size * (0.3f + 1.3f * (1.0f - (float) Math.exp(-t / 40.0f)));
        for (int i = 0; i < 36; i++) {
            float th = i / 36.0f * Mth.TWO_PI + v.r(i + 140) * 0.3f, d = surge * (0.55f + 0.45f * v.r(i + 160));
            float s = size * 0.18f * (1.0f + v.r(i + 180));
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 1.0f + v.r(i + 220) * size * 0.12f, c.z + Mth.sin(th) * d, s,
                    v.r(i + 230) * 6.28f, 0.52f, 0.45f, 0.38f, 0.75f * ss(0.0f, 8.0f, t) * fade);
        }
        // condensation collar around the stem
        if (t > 15.0f && t < 170.0f) {
            float a = 0.55f * ss(15.0f, 40.0f, t) * fadeOut(t, 110.0f, 170.0f) * fade;
            float cr = stemR * 2.2f + size * 0.25f * ss(15.0f, 120.0f, t);
            for (int i = 0; i < 24; i++) {
                float th = i / 24.0f * Mth.TWO_PI;
                DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * cr, c.y + capY * 0.55f, c.z + Mth.sin(th) * cr, size * 0.12f,
                        v.r(i + 260) * 6.28f, 0.95f, 0.96f, 0.98f, a);
            }
        }
    }

    /** Fireball: hot core growing then fading, white at first, then yellow and orange. */
    private static void fireball(Visual v, double y, float t, float size, float tau) {
        if (t > tau * 5.0f) return;
        Vec3 c = v.pos;
        float a = (float) Math.exp(-t / tau);
        float s = size * (0.3f + 0.7f * (1.0f - (float) Math.exp(-t / 3.0f)));
        float w = (float) Math.exp(-t / 5.0f);
        DRAW.sprite(GLOW, false, c.x, y, c.z, s * 1.6f, t * 0.01f, 1.0f, Mth.lerp(w, 0.55f, 1.0f), Mth.lerp(w, 0.2f, 0.95f), a * 0.8f);
        DRAW.sprite(GLOW, false, c.x, y, c.z, s, -t * 0.02f, 1.0f, Mth.lerp(w, 0.8f, 1.0f), Mth.lerp(w, 0.5f, 1.0f), a);
    }

    /** Ground shock ring expanding to {@code max} with a {@code tau} time constant. */
    private static void shockRing(Vec3 c, float t, float max, float tau, float r, float g, float b, float alphaTau) {
        if (t > alphaTau * 5.0f) return;
        float outer = max * (1.0f - (float) Math.exp(-t / tau));
        float a = (float) Math.exp(-t / alphaTau);
        DRAW.ring(RING, c.x, c.y + 0.6, c.z, outer * 0.8f, outer, 64, 6.0f, t * 0.01f, r, g, b, a);
    }

    private static void nuke(Visual v, float t) {
        float r = v.radius;
        float fade = fadeOut(t, v.duration * 0.72f, v.duration);
        nukeCloud(v, t, r, fade);
        if (t < 16.0f) {  // the flash: a blinding white sky-filling glow, then the fireball shows through
            float f = 1.0f - t / 16.0f;
            if (t < 3.0f) DRAW.sprite(GLOW, false, v.pos.x, v.pos.y + r * 0.3f, v.pos.z, r * 6.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f - t / 3.0f);
            DRAW.sprite(GLOW, false, v.pos.x, v.pos.y + r * 0.3f, v.pos.z, r * 3.2f, 0.0f, 1.0f, 1.0f, 1.0f, f * f);
            DRAW.sprite(GLOW, false, v.pos.x, v.pos.y + r * 0.2f, v.pos.z, r * 1.3f, 0.0f, 1.0f, 1.0f, 1.0f, f);
        }
        shockRing(v.pos, t, 2.5f * r, 16.0f, 1.0f, 0.88f, 0.7f, 28.0f);
        shockRing(v.pos, t - 4.0f, 2.2f * r, 18.0f, 1.0f, 0.95f, 0.9f, 22.0f);
        if ((v.flags & BombVisualMessage.FLAG_RADIATION) != 0 && t > 40.0f) {
            float a = 0.13f * (0.75f + 0.25f * Mth.sin(t * 0.1f)) * ss(40.0f, 120.0f, t) * fadeOut(t, RADIATION_END - 200.0f, RADIATION_END);
            DRAW.flat(GLOW, false, v.pos.x, v.pos.y + 0.4, v.pos.z, r * NUKE_ZONE, t * 0.002f, 0.35f, 1.0f, 0.2f, a);
        }
    }

    /**
     * V7 mushroom cloud after test footage: a white-hot fireball that rises and darkens, rolls up into a toroidal cap
     * (puffs circulate up the middle, out over the top and down the rim) with a glowing underside; a Wilson
     * condensation shell flashes around it; a dust skirt is sucked into a long-lasting stem; late on the cap stops
     * rising and spreads. Brownish while hot (nitrogen oxides), white-grey once cooled.
     */
    private static void nukeCloud(Visual v, float t, float r, float fade) {
        Vec3 c = v.pos;
        float heat = (float) Math.exp(-t / 55.0f);
        float rise = 1.0f - (float) Math.exp(-t / 120.0f);
        float spread = ss(380.0f, 1100.0f, t);  // stabilised: wider, flatter cap
        float capY = r * (0.3f + 2.5f * rise);
        float rc = r * (0.18f + 0.62f * rise + 0.45f * spread), rt = r * (0.2f + 0.24f * rise) * (1.0f - 0.25f * spread);
        float stemR = r * (0.08f + 0.12f * rise);
        float alpha = 0.92f * ss(2.0f, 10.0f, t) * fade;
        float brown = ss(15.0f, 120.0f, t) * (1.0f - ss(260.0f, 700.0f, t));
        float roll = 3.2f * (1.0f - (float) Math.exp(-t / 150.0f)) + t * 0.003f;  // fast early, slow later

        // fireball core: white, then yellow, orange and a dull red as it climbs into the cap
        if (t < 200.0f) {
            float y = (float) c.y + Mth.lerp(ss(0.0f, 80.0f, t), r * 0.25f, capY);
            float s = r * (0.35f + 0.4f * (1.0f - (float) Math.exp(-t / 4.0f)));
            float w = (float) Math.exp(-t / 8.0f), a = (float) Math.exp(-t / 45.0f) * fade;
            DRAW.sprite(GLOW, false, c.x, y, c.z, s * 1.7f, t * 0.01f, 1.0f, Mth.lerp(w, 0.5f, 1.0f), Mth.lerp(w, 0.15f, 0.95f), a * 0.8f);
            DRAW.sprite(GLOW, false, c.x, y, c.z, s, -t * 0.02f, 1.0f, Mth.lerp(w, 0.75f, 1.0f), Mth.lerp(w, 0.4f, 1.0f), a);
        }
        // Wilson condensation shell: a white dome racing out behind the shock, gone in two seconds
        if (t > 4.0f && t < 45.0f) {
            float a = 0.45f * ss(4.0f, 9.0f, t) * fadeOut(t, 20.0f, 45.0f) * fade;
            DRAW.sphere(SHELL, c.x, c.y, c.z, r * (0.7f + 1.6f * ss(4.0f, 45.0f, t)), 10, 24, t * 0.01f, 0.8f, 0.96f, 0.97f, 1.0f, a);
        }

        // toroidal cap with poloidal roll
        for (int i = 0; i < 96; i++) {
            float th = i / 96.0f * Mth.TWO_PI + v.r(i) * 0.15f;
            float ph = v.r(i + 100) * Mth.TWO_PI - roll;  // decreasing: up the inside, down the outer rim
            float sp = Mth.sin(ph), cp = Mth.cos(ph);
            float radial = rc + rt * cp;
            double x = c.x + Mth.cos(th) * radial, y = c.y + capY + rt * sp * 0.75f, z = c.z + Mth.sin(th) * radial;
            float s = rt * (0.7f + 0.5f * v.r(i + 200));
            float light = 0.5f + 0.22f * sp + 0.08f * v.r(i + 250);  // sunlit top, shaded underside
            float hot = heat * (0.7f - 0.4f * sp) + 0.25f * heat * (1.0f - sp) * (1.0f - cp);  // the glowing belly lasts longest
            float pr = light * Mth.lerp(brown, 1.0f, 1.12f), pg = light * Mth.lerp(brown, 0.98f, 0.82f), pb = light * Mth.lerp(brown, 0.96f, 0.62f);
            DRAW.sprite(PUFF, true, x, y, z, s, v.r(i + 300) * 6.28f + t * 0.002f,
                    Mth.lerp(hot, pr, 1.0f), Mth.lerp(hot, pg, 0.48f), Mth.lerp(hot, pb, 0.15f), alpha);
            if (heat > 0.03f && sp < 0.3f) DRAW.sprite(GLOW, false, x, y, z, s * 0.9f, 0.0f, 1.0f, 0.42f, 0.1f, hot * 0.75f * fade);
        }
        // filled crown over the torus
        for (int i = 0; i < 22; i++) {
            float th = v.r(i + 400) * Mth.TWO_PI, d = rc * 0.9f * Mth.sqrt(v.r(i + 420));
            double x = c.x + Mth.cos(th) * d, y = c.y + capY + rt * (0.55f + 0.35f * v.r(i + 440)), z = c.z + Mth.sin(th) * d;
            float g = 0.62f + 0.1f * v.r(i + 460);
            DRAW.sprite(PUFF, true, x, y, z, rt * 1.15f, v.r(i + 480) * 6.28f, Mth.lerp(heat * 0.5f, g * Mth.lerp(brown, 1.0f, 1.1f), 1.0f),
                    Mth.lerp(heat * 0.5f, g * Mth.lerp(brown, 0.98f, 0.82f), 0.55f), Mth.lerp(heat * 0.5f, g * Mth.lerp(brown, 0.96f, 0.64f), 0.2f), alpha);
        }
        // condensation skirt rings: one hugging the cap's underside, one collar around the stem
        if (t > 12.0f && t < 260.0f) {
            float a = 0.6f * ss(12.0f, 35.0f, t) * fadeOut(t, 150.0f, 260.0f) * fade;
            float sr = rc + rt * 0.9f + r * 0.2f * ss(12.0f, 200.0f, t);
            for (int i = 0; i < 30; i++) {
                float th = i / 30.0f * Mth.TWO_PI + t * 0.002f;
                DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * sr, c.y + capY - rt * 0.85f, c.z + Mth.sin(th) * sr, r * 0.11f,
                        v.r(i + 260) * 6.28f, 0.96f, 0.97f, 0.99f, a);
            }
            float cr = stemR * 2.4f + r * 0.22f * ss(20.0f, 200.0f, t);
            for (int i = 0; i < 22; i++) {
                float th = i / 22.0f * Mth.TWO_PI - t * 0.003f;
                DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * cr, c.y + capY * 0.5f, c.z + Mth.sin(th) * cr, r * 0.1f,
                        v.r(i + 290) * 6.28f, 0.95f, 0.96f, 0.98f, a * 0.85f);
            }
        }
        // stem: dust drawn up from the ground, flowing upward, thinning very slowly (lasts the whole effect)
        float stemTop = capY - rt * 0.4f;
        float stemA = alpha * ss(8.0f, 40.0f, t) * (1.0f - 0.45f * ss(500.0f, 1200.0f, t));
        for (int i = 0; i < 30; i++) {
            float h = (i / 30.0f + t * 0.0025f) % 1.0f;  // puffs climb the column
            float j = stemR * 0.45f * (v.r(i + 500) - 0.5f);
            float s = stemR * (1.1f + 0.4f * v.r(i + 30)) * (1.0f - 0.2f * h) * (1.0f + 0.35f * spread);
            float g = 0.26f + 0.2f * h;  // V8: dark, sooty stem, lighter where it meets the cap
            float hot = heat * (1.0f - h * 0.6f);
            float edge = ss(0.0f, 0.06f, h) * (1.0f - ss(0.94f, 1.0f, h));  // no pop at the wrap
            DRAW.sprite(PUFF, true, c.x + j, c.y + h * stemTop, c.z - j * 0.7f, s, v.r(i + 60) * 6.28f - t * 0.004f,
                    Mth.lerp(hot, g * 1.12f, 1.0f), Mth.lerp(hot, g * 1.0f, 0.5f), Mth.lerp(hot, g * 0.86f, 0.15f), stemA * edge);
            if (hot > 0.05f) DRAW.sprite(GLOW, false, c.x + j, c.y + h * stemTop, c.z, s * 0.8f, 0.0f, 1.0f, 0.5f, 0.15f, hot * 0.6f * fade);
        }
        // dust skirt: an inverted cone of dust funnelling into the stem's foot
        float skirtA = 0.8f * ss(15.0f, 60.0f, t) * (1.0f - 0.6f * ss(300.0f, 1000.0f, t)) * fade;
        for (int i = 0; i < 28; i++) {
            float th = v.r(i + 520) * Mth.TWO_PI + t * 0.0015f, h = v.r(i + 540);
            float d = Mth.lerp(h, r * (0.6f + 0.5f * rise), stemR * 1.2f);
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 1.0f + h * r * 0.55f, c.z + Mth.sin(th) * d, r * (0.16f + 0.1f * v.r(i + 560)),
                    v.r(i + 580) * 6.28f, 0.55f, 0.47f, 0.38f, skirtA);
        }
        // base surge: dust rolling out across the ground
        float surge = r * (0.3f + 2.4f * (1.0f - (float) Math.exp(-t / 25.0f)));  // V8: races out fast, then crawls
        float surgeA = 0.75f * ss(0.0f, 8.0f, t) * (1.0f - 0.7f * ss(200.0f, 700.0f, t)) * fade;
        for (int i = 0; i < 36; i++) {
            float th = i / 36.0f * Mth.TWO_PI + v.r(i + 140) * 0.3f, d = surge * (0.55f + 0.45f * v.r(i + 160));
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 1.0f + v.r(i + 220) * r * 0.12f, c.z + Mth.sin(th) * d,
                    r * 0.18f * (1.0f + v.r(i + 180)), v.r(i + 230) * 6.28f, 0.52f, 0.45f, 0.38f, surgeA);
        }
    }

    private static void napalm(Visual v, float t) {
        Vec3 c = v.pos;
        float r = v.radius * ease(t, 16.0f);
        float fade = fadeOut(t, 190.0f, 225.0f);
        float flick = 0.85f + 0.15f * Mth.sin(t * 1.7f) * Mth.sin(t * 0.9f + 1.0f);
        DRAW.flat(GLOW, false, c.x, c.y + 0.35, c.z, r * 1.2f, t * 0.01f, 1.0f, 0.45f, 0.1f, 0.6f * flick * fade);
        for (int i = 0; i < 46; i++) {
            float th = v.r(i) * Mth.TWO_PI, d = r * Mth.sqrt(v.r(i + 50));
            float f = 0.7f + 0.3f * Mth.sin(t * (0.6f + v.r(i + 100)) + i);
            float h = (1.2f + 1.8f * v.r(i + 150)) * f;
            DRAW.upright(FLAME, false, c.x + Mth.cos(th) * d, c.y - 0.2, c.z + Mth.sin(th) * d, h * 0.45f, h,
                    1.0f, 0.55f + 0.3f * v.r(i + 200), 0.2f, 0.9f * fade * ss(0.0f, 3.0f, t));
        }
        // columns of black smoke drifting downwind
        for (int col = 0; col < 10; col++) {
            float th = v.r(col + 300) * Mth.TWO_PI, d = v.radius * 0.8f * Mth.sqrt(v.r(col + 310));
            double bx = c.x + Mth.cos(th) * d, bz = c.z + Mth.sin(th) * d;
            for (int k = 0; k < 6; k++) {
                float p = Mth.frac(t * 0.012f + k / 6.0f + v.r(col + 320));
                float a = 0.8f * (float) Math.pow(1.0f - p, 0.7f) * fade * ss(0.0f, 10.0f, t) * fadeOut(t, 200.0f, 228.0f);
                DRAW.sprite(PUFF, true, bx + p * 6.0f, c.y + 2.0f + p * 30.0f, bz + p * 2.0f, 2.0f + p * 7.0f,
                        v.r(col * 7 + k + 330) * 6.28f + t * 0.004f, 0.08f, 0.07f, 0.07f, a);
            }
        }
        fireball(v, c.y + 1.5, t, v.radius * 0.5f, 6.0f);
    }

    private static void thermobaric(Visual v, float t, float pa) {
        Vec3 c = v.pos;
        float r = v.radius;
        if (t < 24.0f) {
            float spread = r * 0.75f * ease(t, 20.0f);
            float a = 0.45f * ss(0.0f, 5.0f, t) * (t < 20.0f ? 1.0f : (24.0f - t) / 4.0f);
            for (int i = 0; i < 40; i++) {
                float th = v.r(i) * Mth.TWO_PI, d = spread * Mth.sqrt(v.r(i + 40));
                DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 0.5f + v.r(i + 80) * 3.0f, c.z + Mth.sin(th) * d,
                        2.5f + 2.0f * v.r(i + 120), t * 0.01f + v.r(i + 160) * 6.28f, 0.88f, 0.9f, 0.85f, a);
            }
        }
        if (pa < 0.0f) return;
        fireball(v, c.y + 2.0, pa, r * 0.9f, 12.0f);
        if (pa < 40.0f) {
            float ring = r * 0.6f * ease(pa, 5.0f);
            for (int i = 0; i < 16; i++) {
                float th = i / 16.0f * Mth.TWO_PI;
                DRAW.sprite(GLOW, false, c.x + Mth.cos(th) * ring, c.y + 1.5, c.z + Mth.sin(th) * ring, r * 0.35f, 0.0f,
                        1.0f, 0.62f, 0.25f, (float) Math.exp(-pa / 10.0f));
            }
        }
        shockRing(c, pa, 2.0f * r, 6.0f, 1.0f, 0.85f, 0.6f, 10.0f);
        float fade = fadeOut(pa, 110.0f, 150.0f) * ss(4.0f, 12.0f, pa);
        for (int i = 0; i < 30; i++) {
            float th = v.r(i + 200) * Mth.TWO_PI, d = r * 0.7f * Mth.sqrt(v.r(i + 230));
            float y = 2.0f + v.r(i + 260) * 6.0f + pa * 0.06f * (1.0f + v.r(i + 290));
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + y, c.z + Mth.sin(th) * d, 3.0f + 4.0f * v.r(i + 320),
                    v.r(i + 350) * 6.28f, 0.2f, 0.18f, 0.17f, 0.7f * fade);
        }
    }

    private static void bunker(Visual v, float t, float pa) {
        Vec3 c = v.pos;
        if (t < 60.0f) {
            for (int i = 0; i < 10; i++) {
                float th = v.r(i) * Mth.TWO_PI, d = 1.5f + 3.0f * ease(t, 10.0f) * v.r(i + 10);
                DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 0.5f + v.r(i + 20) * 2.0f + t * 0.04f, c.z + Mth.sin(th) * d,
                        1.5f + 1.5f * v.r(i + 30), v.r(i + 40) * 6.28f, 0.48f, 0.4f, 0.32f, 0.7f * (1.0f - t / 60.0f));
            }
        }
        if (pa < 0.0f) return;
        if (pa < 8.0f) DRAW.sprite(GLOW, false, c.x, c.y + 1.0, c.z, 4.0f, 0.0f, 1.0f, 0.6f, 0.25f, 1.0f - pa / 8.0f);
        float fade = fadeOut(pa, 50.0f, 100.0f);
        for (int i = 0; i < 16; i++) {
            float p = Mth.clamp(pa / (20.0f + 20.0f * v.r(i + 60)), 0.0f, 1.0f);
            float th = v.r(i + 80) * Mth.TWO_PI, d = 1.0f + 2.5f * p * v.r(i + 100);
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 1.0f + p * (8.0f + 8.0f * v.r(i + 120)), c.z + Mth.sin(th) * d,
                    2.0f + 2.0f * p, v.r(i + 140) * 6.28f, 0.42f, 0.36f, 0.3f, 0.8f * fade);
        }
        shockRing(c, pa, 18.0f, 5.0f, 0.85f, 0.7f, 0.5f, 8.0f);
    }

    private static void titan(Visual v, float t) {
        Vec3 c = v.pos;
        float r = v.radius;
        fireball(v, c.y + 2.0, t, r * 1.1f, 14.0f);
        if (t < 60.0f) {
            float ring = r * 0.8f * ease(t, 6.0f);
            for (int i = 0; i < 14; i++) {
                float th = i / 14.0f * Mth.TWO_PI + v.r(i) * 0.2f;
                DRAW.sprite(GLOW, false, c.x + Mth.cos(th) * ring, c.y + 1.5, c.z + Mth.sin(th) * ring, r * 0.4f, 0.0f,
                        1.0f, 0.6f, 0.25f, (float) Math.exp(-t / 16.0f));
            }
        }
        shockRing(c, t, 2.2f * r, 10.0f, 1.0f, 0.85f, 0.65f, 16.0f);
        float fade = fadeOut(t, 240.0f, 320.0f);
        float spread = 1.4f * r * ease(t, 30.0f);
        for (int i = 0; i < 40; i++) {
            float th = v.r(i + 100) * Mth.TWO_PI, d = spread * (0.5f + 0.5f * v.r(i + 140));
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 1.0f + v.r(i + 180) * 3.0f + t * 0.01f, c.z + Mth.sin(th) * d,
                    3.0f + 3.0f * v.r(i + 220), v.r(i + 260) * 6.28f, 0.5f, 0.42f, 0.34f, 0.75f * fade * ss(0.0f, 6.0f, t));
        }
        mushroom(v, t, r * 0.6f, 1.0f, 40.0f, fade);
    }

    private static void emp(Visual v, float t, long now) {
        Vec3 c = v.pos;
        if (t > 45.0f) return;
        float grow = Math.min(1.0f, t / 15.0f);
        float a = Mth.clamp(1.0f - t / 40.0f, 0.0f, 1.0f);
        float rad = v.radius * grow;
        DRAW.sphere(SHELL, c.x, c.y, c.z, rad, 14, 28, t * 0.03f, 0.85f, 0.35f, 0.75f, 1.0f, a * 0.7f);
        DRAW.ring(RING, c.x, c.y + 0.3, c.z, Math.max(0.0f, rad - 4.0f), rad + 1.0f, 72, 8.0f, t * 0.05f, 0.5f, 0.85f, 1.0f, a);
        if (t < 8.0f) DRAW.sprite(GLOW, false, c.x, c.y + 1.0, c.z, 10.0f, 0.0f, 0.7f, 0.9f, 1.0f, 1.0f - t / 8.0f);
        RandomSource rand = RandomSource.create(now * 7919L + v.id);
        for (int i = 0; i < 14; i++) {
            double th = rand.nextDouble() * Math.PI * 2.0, ph = Math.acos(rand.nextDouble() * 2.0 - 1.0);
            Vec3 n = new Vec3(Math.sin(ph) * Math.cos(th), Math.abs(Math.cos(ph)), Math.sin(ph) * Math.sin(th));
            Vec3 p = c.add(n.scale(rad));
            Vec3 q = p.add((rand.nextDouble() - 0.5) * 6.0, (rand.nextDouble() - 0.5) * 4.0, (rand.nextDouble() - 0.5) * 6.0);
            DRAW.streak(SPARK, p, q, 0.15f, 0.6f, 0.9f, 1.0f, a);
        }
    }

    private static void singularity(Visual v, float t, float pa, long now) {
        Vec3 core = v.pos.add(0.0, 3.0, 0.0);
        if (pa < 0.0f) {
            float grow = ss(0.0f, 20.0f, t);
            float coreR = 1.2f + 1.6f * grow;
            Vector3f ax = new Vector3f(1.0f, 0.0f, 0.0f);
            Vector3f ay = new Vector3f(0.0f, (float) Math.sin(Math.toRadians(20.0)), (float) Math.cos(Math.toRadians(20.0)));
            DRAW.plane(SWIRL, false, core.x, core.y, core.z, ax, ay, 9.0f * grow, t * 0.25f, 0.75f, 0.35f, 1.0f, 0.85f);
            DRAW.plane(SWIRL, false, core.x, core.y, core.z, ax, ay, 6.0f * grow, -t * 0.4f, 1.0f, 0.6f, 0.3f, 0.6f);
            float pulse = 0.4f + 0.15f * Mth.sin(t * 0.6f);
            DRAW.ringFacing(RING, core.x, core.y, core.z, coreR * 1.1f, coreR * 2.6f, 48, t * 0.05f, 0.85f, 0.7f, 1.0f, pulse * grow);
            DRAW.sprite(HOLE, true, core.x, core.y, core.z, coreR, 0.0f, 0.0f, 0.0f, 0.0f, grow);
            for (int i = 0; i < 24; i++) {
                float p = Mth.frac(t * 0.02f + v.r(i));
                float rr = 14.0f * (1.0f - p) + 1.5f, th = v.r(i + 30) * Mth.TWO_PI + p * 4.0f;
                DRAW.sprite(PUFF, true, core.x + Mth.cos(th) * rr, core.y + (v.r(i + 60) - 0.5f) * 6.0f * (1.0f - p), core.z + Mth.sin(th) * rr,
                        1.2f + 1.5f * (1.0f - p), th, 0.25f, 0.1f, 0.35f, 0.6f * Mth.sin(Mth.PI * p) * grow);
            }
            return;
        }
        if (pa < 5.0f) DRAW.sprite(HOLE, true, core.x, core.y, core.z, 2.8f * (1.0f - pa / 5.0f), 0.0f, 0.0f, 0.0f, 0.0f, 1.0f);
        float a = (float) Math.exp(-pa / 8.0f);
        DRAW.sprite(GLOW, false, core.x, core.y, core.z, 14.0f * (1.0f - (float) Math.exp(-pa / 2.0f)), 0.0f, 0.9f, 0.75f, 1.0f, a);
        DRAW.ring(RING, core.x, core.y - 2.5, core.z, 0.0f, 22.0f * (1.0f - (float) Math.exp(-pa / 5.0f)), 64, 6.0f, 0.0f, 0.8f, 0.6f, 1.0f,
                (float) Math.exp(-pa / 10.0f));
    }

    private static void cryo(Visual v, float t) {
        Vec3 c = v.pos;
        float r = v.radius;
        float grow = Math.min(1.0f, t / 10.0f);
        if (t < 30.0f) DRAW.sphere(SHELL, c.x, c.y, c.z, r * grow * 1.05f, 12, 24, t * 0.02f, 0.7f, 0.7f, 0.95f, 1.0f, (1.0f - t / 30.0f) * 0.5f);
        if (t < 40.0f) DRAW.ring(RING, c.x, c.y + 0.3, c.z, Math.max(0.0f, r * grow - 2.0f), r * grow + 1.0f, 64, 6.0f, 0.0f, 0.8f, 0.95f, 1.0f, 1.0f - t / 40.0f);
        float fade = ss(0.0f, 6.0f, t) * fadeOut(t, 120.0f, 180.0f);
        for (int i = 0; i < 34; i++) {
            float th = v.r(i) * Mth.TWO_PI, d = r * Mth.sqrt(v.r(i + 40)) * grow;
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 0.4f + v.r(i + 80) * 1.5f, c.z + Mth.sin(th) * d,
                    2.0f + 2.0f * v.r(i + 120), v.r(i + 160) * 6.28f + t * 0.002f, 0.85f, 0.95f, 1.0f, 0.45f * fade);
        }
        for (int i = 0; i < 20; i++) {
            float th = v.r(i + 200) * Mth.TWO_PI, d = r * Mth.sqrt(v.r(i + 220)) * grow;
            float tw = Mth.sin(t * 0.5f + i * 1.7f);
            DRAW.sprite(GLOW, false, c.x + Mth.cos(th) * d, c.y + 0.3f + v.r(i + 240) * 2.5f, c.z + Mth.sin(th) * d, 0.45f, 0.0f,
                    0.8f, 0.95f, 1.0f, Math.max(0.0f, tw) * fade);
        }
    }

    private static void tesla(Visual v, float t, long now) {
        Vec3 c = v.pos;
        float r = v.radius;
        float cloud = ss(0.0f, 10.0f, t) * fadeOut(t, 110.0f, 130.0f);
        for (int i = 0; i < 32; i++) {
            float th = v.r(i) * Mth.TWO_PI, d = r * 1.1f * Mth.sqrt(v.r(i + 40));
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 20.0f + v.r(i + 80) * 4.0f, c.z + Mth.sin(th) * d,
                    4.0f + 3.0f * v.r(i + 120), v.r(i + 160) * 6.28f + t * 0.003f, 0.18f, 0.19f, 0.24f, 0.85f * cloud);
        }
        RandomSource rand = RandomSource.create(now * 104729L + v.id);
        float flick = rand.nextFloat() > 0.6f ? 1.0f : 0.25f;
        DRAW.flat(GLOW, false, c.x, c.y + 19.0, c.z, r, 0.0f, 0.5f, 0.7f, 1.0f, 0.35f * flick * cloud);
        if (t >= 8.0f && t < 108.0f) {
            for (int i = 0; i < 6; i++) {
                double a = rand.nextDouble() * Math.PI * 2.0, d = Math.sqrt(rand.nextDouble()) * r;
                Vec3 p = c.add(Math.cos(a) * d, 19.0, Math.sin(a) * d);
                Vec3 q = p.add((rand.nextDouble() - 0.5) * 8.0, -rand.nextDouble() * 3.0, (rand.nextDouble() - 0.5) * 8.0);
                DRAW.streak(SPARK, p, q, 0.12f, 0.6f, 0.8f, 1.0f, cloud);
            }
        }
    }

    private static void seismic(Visual v, float t) {
        Vec3 c = v.pos;
        float r = v.radius;
        float fade = fadeOut(t, 90.0f, 130.0f);
        float spread = r * ease(t, 25.0f);
        for (int i = 0; i < 44; i++) {
            float th = v.r(i) * Mth.TWO_PI, d = spread * (0.4f + 0.6f * v.r(i + 50));
            DRAW.sprite(PUFF, true, c.x + Mth.cos(th) * d, c.y + 0.5f + v.r(i + 100) * 2.0f, c.z + Mth.sin(th) * d,
                    2.0f + 2.5f * v.r(i + 150), v.r(i + 200) * 6.28f, 0.55f, 0.47f, 0.38f, 0.65f * fade * ss(0.0f, 5.0f, t));
        }
        for (int k = 0; k < 10; k++) {
            float bt = t - k * 10.0f;
            if (bt < 0.0f || bt > 25.0f) continue;
            float th = v.r(k + 300) * Mth.TWO_PI, d = r * v.r(k + 320);
            double bx = c.x + Mth.cos(th) * d, bz = c.z + Mth.sin(th) * d;
            for (int i = 0; i < 5; i++) {
                DRAW.sprite(PUFF, true, bx + (v.r(k * 5 + i + 340) - 0.5f) * 3.0f, c.y + 0.5f + bt * 0.25f * v.r(k * 5 + i + 400), bz,
                        1.5f + bt * 0.08f, v.r(k + i) * 6.28f, 0.5f, 0.43f, 0.35f, 0.7f * (1.0f - bt / 25.0f));
            }
        }
    }

    private static void smoke(Visual v, float t) {
        Vec3 c = v.pos;
        float r = v.radius;
        float grow = ease(t, 30.0f);
        float a = 0.92f * ss(0.0f, 25.0f, t) * fadeOut(t, 360.0f, 420.0f);
        for (int i = 0; i < 56; i++) {
            float th = v.r(i) * Mth.TWO_PI, cph = v.r(i + 60), sph = Mth.sqrt(1.0f - cph * cph);
            float rad = r * (0.45f + 0.55f * v.r(i + 120)) * grow;
            float drift = Mth.sin(t * 0.01f + i) * 1.5f;
            double x = c.x + Mth.cos(th) * sph * rad + drift, y = c.y + 0.5 + (cph * 0.75f + 0.15f) * rad, z = c.z + Mth.sin(th) * sph * rad;
            float grey = 0.6f + 0.1f * v.r(i + 180);
            DRAW.sprite(PUFF, true, x, y, z, r * (0.28f + 0.18f * v.r(i + 240)) * (0.5f + 0.5f * grow), v.r(i + 300) * 6.28f + t * 0.002f,
                    grey, grey, grey * 0.97f, a);
        }
    }

    private static void shrapnel(Visual v, float t) {
        Vec3 burst = v.pos.add(0.0, 2.5, 0.0);
        float r = v.radius;
        if (t < 10.0f) DRAW.sprite(GLOW, false, burst.x, burst.y, burst.z, 6.0f * (1.0f + t * 0.5f), 0.0f, 1.0f, 0.95f, 0.8f, (float) Math.exp(-t / 3.0f));
        if (t < 14.0f) {
            float head = r * Math.min(1.0f, t / 7.0f), tail = Math.max(0.0f, head - 3.5f), a = 1.0f - t / 14.0f;
            for (int i = 0; i < 70; i++) {
                double th = v.r(i) * Math.PI * 2.0, y = (v.r(i + 80) * 2.0 - 1.0) * 0.6;
                double h = Math.sqrt(Math.max(0.0, 1.0 - y * y));
                Vec3 dir = new Vec3(Math.cos(th) * h, y, Math.sin(th) * h);
                DRAW.streak(SPARK, burst.add(dir.scale(tail)), burst.add(dir.scale(head)), 0.12f, 1.0f, 0.85f, 0.5f, a);
            }
        }
        for (int i = 0; i < 8; i++) {
            float th = v.r(i + 200) * Mth.TWO_PI, d = 1.0f + t * 0.06f;
            DRAW.sprite(PUFF, true, burst.x + Mth.cos(th) * d, burst.y + v.r(i + 210) * 1.5f, burst.z + Mth.sin(th) * d,
                    1.5f + t * 0.06f, v.r(i + 220) * 6.28f, 0.5f, 0.5f, 0.5f, 0.5f * (1.0f - t / 50.0f));
        }
    }

    // ---- camera shake, flash, EMP static -----------------------------------------------------------------

    /** Shake amplitude this effect gives a camera at {@code dist} blocks. */
    private static float shake(Visual v, float t, float pa, double dist) {
        float r = v.radius;
        return switch (v.type) {
            case NUKE -> arrival(t, dist, 10.0, 2.6f, 14.0f) * clamp01(1.0 - dist / (10.0 * r))
                    + (t < 140.0f ? 0.25f * clamp01(1.0 - dist / (6.0 * r)) : 0.0f);
            case TITAN -> arrival(t, dist, 12.0, 1.6f, 10.0f) * clamp01(1.0 - dist / 220.0);
            case THERMOBARIC -> pa >= 0 ? 1.2f * (float) Math.exp(-pa / 10.0f) * clamp01(1.0 - dist / 150.0) : 0.0f;
            case BUNKER_BUSTER -> pa >= 0 ? 1.0f * (float) Math.exp(-pa / 8.0f) * clamp01(1.0 - dist / 90.0) : 0.0f;
            case SINGULARITY -> pa >= 0 ? 1.3f * (float) Math.exp(-pa / 8.0f) * clamp01(1.0 - dist / 120.0)
                    : 0.15f * clamp01(1.0 - dist / 30.0);
            case SEISMIC -> t < 110.0f ? 1.4f * (0.6f + 0.4f * Mth.sin(t * 0.5f)) * fadeOut(t, 90.0f, 110.0f) * clamp01(1.0 - dist / (r * 3.0)) : 0.0f;
            case EMP, SHRAPNEL, NAPALM -> t < 20.0f ? 0.5f * (1.0f - t / 20.0f) * clamp01(1.0 - dist / 60.0) : 0.0f;
            default -> 0.0f;
        };
    }

    /** A jolt when a shock front travelling at {@code speed} blocks/tick reaches the camera, decaying with {@code tau}. */
    private static float arrival(float t, double dist, double speed, float amp, float tau) {
        float since = t - (float) (dist / speed);
        return since < 0.0f ? 0.0f : amp * (float) Math.exp(-since / tau);
    }

    private static float clamp01(double x) {
        return (float) Math.max(0.0, Math.min(1.0, x));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (VISUALS.isEmpty() || !SkyClientConfig.SCREEN_SHAKE.get()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = (float) event.getPartialTick();
        long now = mc.level.getGameTime();
        Vec3 cam = event.getCamera().getPosition();
        float amp = 0.0f;
        for (Visual v : VISUALS.values()) {
            float t = v.age(now, pt);
            if (t < 0.0f) continue;
            amp += shake(v, t, v.phase(now, pt), cam.distanceTo(v.pos));
        }
        amp = Math.min(amp, 3.0f) * mc.options.screenEffectScale().get().floatValue(); // accessibility slider
        if (amp < 0.002f) return;
        float x = now + pt;
        event.setYaw(event.getYaw() + amp * 1.5f * wobble(x, 0.0f));
        event.setPitch(event.getPitch() + amp * 1.2f * wobble(x, 1.7f));
        event.setRoll(event.getRoll() + amp * 1.0f * wobble(x, 3.1f));
    }

    /** Smooth pseudo-noise in about [-1, 1]. */
    private static float wobble(float t, float seed) {
        return 0.5f * Mth.sin(t * 1.9f + seed) + 0.3f * Mth.sin(t * 3.7f + seed * 2.3f) + 0.2f * Mth.sin(t * 7.3f + seed * 0.7f);
    }

    /** Flash brightness (0..1) and tint for the camera. */
    private static float flash(Visual v, float t, float pa, double dist, float[] tint) {
        float f;
        switch (v.type) {
            case NUKE -> {
                double p = clamp01(1.0 - dist / 700.0);
                f = (float) (Math.pow(p, 0.6) * Math.exp(-t / (10.0 + 30.0 * p)));  // V8: blinding, slow to clear
                tint[0] = 1.0f; tint[1] = 0.98f; tint[2] = 0.92f;
            }
            case TITAN -> {
                f = clamp01(1.0 - dist / 350.0) * (float) Math.exp(-t / 6.0f);
                tint[0] = 1.0f; tint[1] = 0.9f; tint[2] = 0.75f;
            }
            case THERMOBARIC -> {
                f = pa >= 0 ? clamp01(1.0 - dist / 250.0) * (float) Math.exp(-pa / 5.0f) : 0.0f;
                tint[0] = 1.0f; tint[1] = 0.85f; tint[2] = 0.65f;
            }
            case SINGULARITY -> {
                f = pa >= 0 ? clamp01(1.0 - dist / 180.0) * (float) Math.exp(-pa / 4.0f) : 0.0f;
                tint[0] = 0.9f; tint[1] = 0.8f; tint[2] = 1.0f;
            }
            case EMP -> {
                f = clamp01(1.0 - dist / v.radius) * (float) Math.exp(-t / 6.0f) * 0.7f;
                tint[0] = 0.55f; tint[1] = 0.8f; tint[2] = 1.0f;
            }
            default -> f = 0.0f;
        }
        return f;
    }

    /** Registered above all HUD layers: the bomb flash, and the EMP static over the HUD of an EMP'd vehicle. */
    static void renderOverlay(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        int emp = EmpEffect.ticksLeft(mc.player);
        if (emp > 0 && mc.player.isPassenger()) empStatic(mc, g, width, height, now, emp);
        if (VISUALS.isEmpty()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float best = 0.0f;
        float[] tint = new float[3], bestTint = {1.0f, 1.0f, 1.0f};
        for (Visual v : VISUALS.values()) {
            float t = v.age(now, partialTick);
            if (t < 0.0f) continue;
            float f = flash(v, t, v.phase(now, partialTick), cam.distanceTo(v.pos), tint);
            if (f > best) {
                best = f;
                System.arraycopy(tint, 0, bestTint, 0, 3);
            }
        }
        if (mc.options.hideLightningFlash().get()) best *= 0.2f; // accessibility: "Hide Lightning Flashes"
        if (best < 0.01f) return;
        int a = (int) (Math.min(1.0f, best) * 0.92f * 255.0f);
        int rgb = ((int) (bestTint[0] * 255) << 16) | ((int) (bestTint[1] * 255) << 8) | (int) (bestTint[2] * 255);
        RenderSystem.enableBlend();
        g.fill(0, 0, width, height, (a << 24) | rgb);
        RenderSystem.disableBlend();
    }

    /** Scrambled screen: dark veil, scan lines, flickering noise blocks and a warning. */
    private static void empStatic(Minecraft mc, GuiGraphics g, int width, int height, long now, int ticksLeft) {
        RandomSource rand = RandomSource.create(now * 6151L + (System.nanoTime() >> 26));
        float strength = Math.min(1.0f, ticksLeft / 40.0f);
        RenderSystem.enableBlend();
        g.fill(0, 0, width, height, ((int) (0x50 * strength) << 24) | 0x001020);
        for (int y = (int) (now % 3); y < height; y += 3) g.fill(0, y, width, y + 1, ((int) (0x28 * strength) << 24) | 0x80C0FF);
        int blocks = (int) (260 * strength);
        for (int i = 0; i < blocks; i++) {
            int x = rand.nextInt(Math.max(1, width)), y = rand.nextInt(Math.max(1, height));
            int w = 2 + rand.nextInt(10), h = 1 + rand.nextInt(2);
            int grey = 120 + rand.nextInt(136);
            g.fill(x, y, x + w, y + h, ((60 + rand.nextInt(120)) << 24) | (grey << 16) | (grey << 8) | Math.min(255, grey + 30));
        }
        if (rand.nextInt(4) == 0) {
            int y = rand.nextInt(Math.max(1, height));
            g.fill(0, y, width, y + 2 + rand.nextInt(6), 0x60FFFFFF);
        }
        RenderSystem.disableBlend();
        boolean blink = (now / 6) % 2 == 0;
        int seconds = (ticksLeft + 19) / 20;
        g.drawCenteredString(mc.font, net.minecraft.network.chat.Component.translatableWithFallback("hud.skyforce.emp",
                "EMP: ENGINES AND WEAPONS DOWN (%s s)", seconds), width / 2, height / 2 - 30, blink ? 0xFF60C8FF : 0xFFFF4040);
    }

    private BombVisuals() {}
}
