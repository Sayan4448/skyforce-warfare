package com.craftostudio.skyforce.space.blackhole.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.fx.client.LensFx;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.blackhole.BlackHoleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client: the black holes, drawn from {@link SpaceVisualMessage#BLACK_HOLE} (so they are seen up to 512 blocks away,
 * beyond entity tracking) in {@code RenderLevelStageEvent.AFTER_PARTICLES}. Generic black hole look (no film):
 * <ol>
 * <li>a faint lensing halo (texture {@code lensing_ring}) and outer glow;</li>
 * <li>the accretion disk, tilted toward the viewer, its back half first: three bands turning at different speeds
 * (inner faster), with a fake Doppler beaming (the side coming toward the viewer brighter and bluer);</li>
 * <li>the black core (event horizon);</li>
 * <li>the disk's front half, the lensed image of its far side arching over and under the core, the photon ring;</li>
 * <li>infalling motes; electric arcs while unstable; the collapse (core shrinks), implosion flash and shock ring.</li>
 * </ol>
 * Also near particles (portal motes converging on the core) and a light camera tremor near an unstable hole. The
 * user's cinematic starts from here ({@link BlackHoleCinematic}).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BlackHoleVisuals {
    /** No message for this long (client ticks): drop it. */
    private static final int DROP_AFTER = 200;
    private static final int MAX_HOLES = 16;
    private static final double PARTICLE_RANGE = 96.0;

    /** One black hole, from its messages. */
    public static final class Hole {
        public final int key;
        public Vec3 core = Vec3.ZERO, target = Vec3.ZERO;
        public float radius;
        public int power, collapseAt;
        public final FxClock clock = new FxClock(BlackHoleEntity.SYNC_TICKS);
        final float[] rnd = new float[128];
        boolean cinematicTried;

        Hole(int key) {
            this.key = key;
            RandomSource random = RandomSource.create(key * 7919L + 17L);
            for (int i = 0; i < rnd.length; i++) rnd[i] = random.nextFloat();
        }

        float r(int i) {
            return rnd[i & 127];
        }

        /** Full core radius. */
        public float coreMax() {
            return BlackHoleEntity.coreRadius(radius);
        }

        /** Implosion time (core gone). */
        public float implodeAt() {
            return collapseAt + BlackHoleEntity.SHRINK_TICKS;
        }

        /** Visual end. */
        public float endAt() {
            return implodeAt() + BlackHoleEntity.AFTER_TICKS;
        }

        /** Core radius at time {@code t}. */
        public float coreRadius(float t) {
            float max = coreMax();
            if (t < collapseAt) {
                float open = backOut(Mth.clamp(t / BlackHoleEntity.OPEN_TICKS, 0.0f, 1.0f));
                float grow = smooth(BlackHoleEntity.OPEN_TICKS, collapseAt, t);
                return max * (0.6f * open + 0.4f * grow);
            }
            float k = Mth.clamp((t - collapseAt) / BlackHoleEntity.SHRINK_TICKS, 0.0f, 1.0f);
            return max * (1.0f - k * k);
        }

        /** 0..1 over the last seconds before the collapse. */
        public float unstable(float t) {
            return t < implodeAt() ? smooth(collapseAt - BlackHoleEntity.UNSTABLE_TICKS, collapseAt, t) : 0.0f;
        }

        public boolean alive() {
            return HOLES.get(key) == this;
        }
    }

    private static final Map<Integer, Hole> HOLES = new LinkedHashMap<>();
    private static final FxDraw DRAW = new FxDraw();
    private static ClientLevel lastLevel;

    /** Handler of {@link SpaceVisualMessage#BLACK_HOLE} (client thread). */
    public static void receive(SpaceVisualMessage m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || m.has(SpaceVisualMessage.FLAG_END)) {
            HOLES.remove(m.key());
            if (HOLES.isEmpty()) silence(mc);
            return;
        }
        Hole h = HOLES.get(m.key());
        if (h == null) {
            if (HOLES.size() >= MAX_HOLES) return;
            h = new Hole(m.key());
            HOLES.put(m.key(), h);
        }
        h.core = m.position();
        Vec3 dir = m.direction();
        h.target = h.core.add(dir.lengthSqr() > 1.0e4 ? Vec3.ZERO : dir);
        h.radius = Mth.clamp(m.radius(), SpaceBlast.MIN_RADIUS, SpaceBlast.MAX_RADIUS);
        h.power = Mth.clamp(m.power(), 1, 5);
        h.collapseAt = Mth.clamp(m.data(), BlackHoleEntity.OPEN_TICKS, 2000);
        h.clock.sync(m.age());
        if (!h.cinematicTried && m.has(SpaceVisualMessage.FLAG_USER)) {
            h.cinematicTried = true;
            if (m.has(SpaceVisualMessage.FLAG_CINEMATIC) && SkyClientConfig.cinematicSpace()) BlackHoleCinematic.start(h);
        }
    }

    /** No black hole left: cut the streamed singularity hum the server replays, so it does not outlive the hole (V7). */
    private static void silence(Minecraft mc) {
        mc.getSoundManager().stop(SkySounds.SINGULARITY_HUM.get().getLocation(), SoundSource.HOSTILE);
    }

    /** The hole with this key, or null. */
    static Hole get(int key) {
        return HOLES.get(key);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            if (!HOLES.isEmpty()) silence(mc);
            HOLES.clear();
            lastLevel = mc.level;
            return;
        }
        if (mc.isPaused()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Iterator<Hole> it = HOLES.values().iterator(); it.hasNext(); ) {
            Hole h = it.next();
            h.clock.tick();
            float t = h.clock.age();
            if (t > h.endAt() + 2 || h.clock.sinceSync() > DROP_AFTER) {
                it.remove();
                if (HOLES.isEmpty()) silence(mc);
                continue;
            }
            if (!h.clock.frozen() && h.core.distanceToSqr(cam) < PARTICLE_RANGE * PARTICLE_RANGE) particles(mc.level, h, t);
        }
    }

    /** Portal motes converging on the core (vanilla portal particles fly from pos + velocity back to pos). */
    private static void particles(ClientLevel level, Hole h, float t) {
        RandomSource random = level.random;
        float s = h.coreRadius(t);
        if (s <= 0.05f || t > h.collapseAt) return;
        float pull = BlackHoleEntity.pullRadiusAt(h.radius, t, h.collapseAt);
        int n = 2 + h.power + (int) (6 * h.unstable(t));
        for (int i = 0; i < n; i++) {
            double a = random.nextDouble() * Math.PI * 2.0, d = s * 1.5 + random.nextDouble() * pull * 0.6;
            double y = (random.nextDouble() - 0.5) * d * 0.4;
            level.addParticle(ParticleTypes.PORTAL, h.core.x, h.core.y, h.core.z, Math.cos(a) * d, y, Math.sin(a) * d);
        }
        if (random.nextFloat() < 0.4f) {
            double a = random.nextDouble() * Math.PI * 2.0, d = s * (1.6 + random.nextDouble() * 2.0);
            level.addParticle(ParticleTypes.REVERSE_PORTAL, h.core.x + Math.cos(a) * d, h.core.y, h.core.z + Math.sin(a) * d, 0.0, 0.0, 0.0);
        }
    }

    // ---- rendering -----------------------------------------------------------------------------

    private static RenderType glow(net.minecraft.resources.ResourceLocation texture) {
        return BombRenderTypes.glow(texture);
    }

    private static RenderType smoke(net.minecraft.resources.ResourceLocation texture) {
        return BombRenderTypes.smoke(texture);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (HOLES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            // V9: real bending of the scene around each core, applied by LensFx before the hole itself is drawn
            for (Hole h : HOLES.values()) {
                float t = h.clock.render(pt);
                if (t < 0.0f || t > h.implodeAt()) continue;
                LensFx.add(h.core, h.coreRadius(t), 0.6f * Mth.clamp(t / 10.0f, 0.0f, 1.0f));
            }
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Camera camera = event.getCamera();
        DRAW.begin(mc.renderBuffers().bufferSource(), event.getPoseStack().last().pose(), camera, FxDraw.farPlane(event.getProjectionMatrix()));
        // far ones first: a near hole is layered over a far one
        List<Hole> order = new ArrayList<>(HOLES.values());
        Vec3 cam = camera.getPosition();
        order.sort((a, b) -> Double.compare(b.core.distanceToSqr(cam), a.core.distanceToSqr(cam)));
        for (Hole h : order) {
            float t = h.clock.render(pt);
            if (t < 0.0f || t > h.endAt()) continue;
            draw(h, t);
        }
        DRAW.end();
    }

    private static void draw(Hole h, float t) {
        float s = h.coreRadius(t);
        float max = h.coreMax();
        float unstable = h.unstable(t);
        Vec3 c = h.core;
        if (unstable > 0.0f) { // the core trembles before it goes
            float j = 0.12f * max * unstable;
            c = c.add(j * Mth.sin(t * 2.7f), j * Mth.sin(t * 3.3f + 1.0f), j * Mth.sin(t * 2.1f + 2.0f));
        }
        Vec3 cam = DRAW.camera();
        Vec3 toCam = cam.subtract(c);
        double dist = toCam.length();
        Vector3f view = dist < 1.0e-3 ? new Vector3f(0.0f, 0.0f, 1.0f) : new Vector3f((float) (toCam.x / dist), (float) (toCam.y / dist), (float) (toCam.z / dist));

        if (s > 0.02f) {
            // disk basis: normal = up tilted ~20 degrees toward the viewer, e1 horizontal across the view
            Vector3f hView = new Vector3f(view.x, 0.0f, view.z);
            if (hView.lengthSquared() < 1.0e-4f) hView.set(0.0f, 0.0f, 1.0f);
            hView.normalize();
            Vector3f n = new Vector3f(0.0f, 1.0f, 0.0f).add(hView.x * 0.36f, 0.0f, hView.z * 0.36f).normalize();
            Vector3f e1 = new Vector3f(hView.z, 0.0f, -hView.x).normalize();
            Vector3f e2 = new Vector3f(n).cross(e1).normalize();
            float bright = 0.75f + 0.35f * unstable + 0.1f * Mth.sin(t * 0.37f + h.r(3) * 6.0f);
            float fadeIn = Mth.clamp(t / 10.0f, 0.0f, 1.0f);

            // 1. halo and outer glow
            if (FxTextures.has(FxTextures.LENSING_RING)) {
                DRAW.sprite(smoke(FxTextures.LENSING_RING), c, s * 6.0f, t * 0.004f, 1.0f, 1.0f, 1.0f, 0.55f * fadeIn);
            } else {
                DRAW.facingAnnulus(glow(FxTextures.BOMB_RING), c, s * 2.2f, s * 5.5f, 48, 0.0f, Mth.TWO_PI, 4.0f, t * 0.01f,
                        0.55f, 0.45f, 0.95f, 0.16f * fadeIn);
            }
            DRAW.sprite(glow(FxTextures.BOMB_GLOW), c, s * 8.0f, 0.0f, 0.55f, 0.3f, 0.85f, 0.18f * fadeIn * bright);

            // 2. disk, back half
            disk(h, c, n, e1, e2, view, s, t, true, bright * fadeIn);
            // 3. the event horizon
            DRAW.sprite(smoke(FxTextures.BOMB_DISC), c, s, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f);
            // 4. lensed images of the far disk (over and under the shadow), disk front half, photon ring
            lensed(h, c, e1, e2, view, s, t, true, bright * fadeIn);
            lensed(h, c, e1, e2, view, s, t, false, bright * fadeIn);
            disk(h, c, n, e1, e2, view, s, t, false, bright * fadeIn);
            RenderType band = glow(FxTextures.BOMB_RING);
            DRAW.facingAnnulus(band, c, s * 0.98f, s * 1.1f, 64, 0.0f, Mth.TWO_PI, 3.0f, t * 0.05f, 1.0f, 0.93f, 0.8f, 0.95f * fadeIn);
            DRAW.facingAnnulus(band, c, s * 1.13f, s * 1.18f, 64, 0.0f, Mth.TWO_PI, 3.0f, -t * 0.03f, 0.95f, 0.85f, 1.0f, 0.4f * fadeIn);

            // 5. infalling motes on the disk plane (radius shrinks, speed ~ r^-1.5)
            RenderType mote = glow(FxTextures.BOMB_GLOW);
            for (int i = 0; i < 28; i++) {
                float p = Mth.frac(t * (0.006f + 0.004f * h.r(i)) + h.r(i + 40));
                float rr = s * (1.3f + 4.5f * (1.0f - p) * (1.0f - p));
                float ang = h.r(i + 80) * Mth.TWO_PI + 2.0f * (float) Math.pow(rr / s, -1.5) * t * 0.08f;
                float ca = Mth.cos(ang), sa = Mth.sin(ang);
                Vec3 mp = c.add((e1.x * ca + e2.x * sa) * rr, (e1.y * ca + e2.y * sa) * rr, (e1.z * ca + e2.z * sa) * rr);
                DRAW.sprite(mote, mp, s * 0.12f, 0.0f, 1.0f, 0.8f, 0.6f, 0.7f * Mth.sin(p * Mth.PI) * fadeIn);
            }
            // 6. electric arcs while unstable
            if (unstable > 0.01f) arcs(h, c, s, t, unstable);
        }
        // 7. collapse: implosion flash and a shock ring at the core's height
        float since = t - h.implodeAt();
        if (t > h.collapseAt && since < BlackHoleEntity.AFTER_TICKS) {
            float pre = Mth.clamp((t - h.collapseAt) / BlackHoleEntity.SHRINK_TICKS, 0.0f, 1.0f);
            if (since < 0.0f) {
                DRAW.sprite(glow(FxTextures.BOMB_GLOW), c, max * (3.0f - 2.0f * pre), 0.0f, 0.7f, 0.5f, 1.0f, 0.5f + 0.5f * pre);
            } else {
                float flash = (float) Math.exp(-since / 6.0);
                float grow = 1.0f - (float) Math.exp(-since / 2.5);
                DRAW.sprite(glow(FxTextures.BOMB_GLOW), c, max * (2.0f + 16.0f * grow), 0.0f, 1.0f, 0.97f, 1.0f, flash);
                DRAW.sprite(glow(FxTextures.BOMB_GLOW), c, max * (5.0f + 28.0f * grow), 0.0f, 0.6f, 0.35f, 1.0f, 0.6f * flash);
                float ringR = h.radius * 1.3f * (1.0f - (float) Math.exp(-since / 7.0));
                float ringA = (float) Math.exp(-since / 12.0);
                DRAW.flatRing(glow(FxTextures.BOMB_RING), c, ringR * 0.7f, ringR, 64, 6.0f, 0.0f, 0.75f, 0.55f, 1.0f, ringA);
            }
        }
    }

    /**
     * Half of the accretion disk (back = the half farther than the core, drawn before it): 3 bands from 1.5 to 4.3 core
     * radii, planar texture turning at a speed ~ r^-1.5, vertex colours hot inside, red outside, fake Doppler beaming.
     */
    private static void disk(Hole h, Vec3 c, Vector3f n, Vector3f e1, Vector3f e2, Vector3f view, float s, float t,
                             boolean back, float bright) {
        // V9 thick disk: the same rings stacked just above and below the mid plane, dimmer
        float lift = s * 0.14f;
        layer(h, c, e1, e2, view, s, t, back, bright);
        layer(h, c.add(n.x * lift, n.y * lift, n.z * lift), e1, e2, view, s, t, back, bright * 0.4f);
        layer(h, c.add(-n.x * lift, -n.y * lift, -n.z * lift), e1, e2, view, s, t, back, bright * 0.4f);
    }

    private static void layer(Hole h, Vec3 c, Vector3f e1, Vector3f e2, Vector3f view, float s, float t,
                              boolean back, float bright) {
        boolean real = FxTextures.has(FxTextures.ACCRETION_DISK);
        RenderType type = glow(real ? FxTextures.ACCRETION_DISK : FxTextures.BOMB_SWIRL);
        float rin = s * 1.5f, rout = s * 4.3f;
        int bands = 5, segs = 48; // V9: 5 rings, each turning at its own speed (~ r^-1.5)
        for (int b = 0; b < bands; b++) {
            float r0 = Mth.lerp(b / (float) bands, rin, rout), r1 = Mth.lerp((b + 1) / (float) bands, rin, rout);
            float rm = (r0 + r1) * 0.5f;
            float theta = t * 0.16f * (float) Math.pow(rm / rin, -1.5) + h.r(b + 10) * 6.0f;
            for (int k = 0; k < segs; k++) {
                float a0 = Mth.TWO_PI * k / segs, a1 = Mth.TWO_PI * (k + 1) / segs, am = (a0 + a1) * 0.5f;
                float mx = e1.x * Mth.cos(am) + e2.x * Mth.sin(am), my = e1.y * Mth.cos(am) + e2.y * Mth.sin(am),
                        mz = e1.z * Mth.cos(am) + e2.z * Mth.sin(am);
                boolean far = mx * view.x + my * view.y + mz * view.z < 0.0f;
                if (far != back) continue;
                // tangent of the orbit (increasing angle) toward the viewer = approaching: brighter, bluer
                float tx = -e1.x * Mth.sin(am) + e2.x * Mth.cos(am), ty = -e1.y * Mth.sin(am) + e2.y * Mth.cos(am),
                        tz = -e1.z * Mth.sin(am) + e2.z * Mth.cos(am);
                float doppler = tx * view.x + ty * view.y + tz * view.z;
                float beam = 1.0f + 0.55f * doppler;
                float heat = 1.0f - (b / (float) (bands - 1));
                float red, green, blue;
                if (real) {
                    red = 1.0f - 0.15f * Math.max(0.0f, doppler);
                    green = 1.0f;
                    blue = 1.0f + 0.25f * Math.max(0.0f, doppler) - 0.2f * Math.max(0.0f, -doppler);
                } else {
                    red = 1.0f;
                    green = 0.45f + 0.45f * heat;
                    blue = 0.15f + 0.5f * heat * heat + 0.3f * Math.max(0.0f, doppler);
                }
                float alpha = bright * beam * (b == bands - 1 ? 0.55f : 0.9f);
                quad(type, c, e1, e2, a0, a1, r0, r1, rout, theta, red * beam, green * beam, blue * beam, alpha);
            }
        }
    }

    /**
     * Gravitational lensing of the disk's far side, as the physics predicts it: its light bends around the hole, so its
     * image wraps OVER the shadow (primary image, bright and thick) and UNDER it (secondary image, thin and dim). Both
     * join the real disk at its left and right ends and hug the shadow at the top / bottom, just outside the photon ring.
     * Camera-facing band (angle 0 = screen left, PI/2 = up), same planar texture as the disk, brighter on the side where
     * the gas comes toward the viewer (Doppler beaming).
     */
    private static void lensed(Hole h, Vec3 c, Vector3f e1, Vector3f e2, Vector3f view, float s, float t, boolean over, float bright) {
        boolean real = FxTextures.has(FxTextures.ACCRETION_DISK);
        RenderType type = glow(real ? FxTextures.ACCRETION_DISK : FxTextures.BOMB_SWIRL);
        Vector3f left = DRAW.left(), up = DRAW.up();
        float rin = s * 1.5f, rout = s * 4.3f;
        float hug0 = s * (over ? 1.1f : 1.05f), hug1 = s * (over ? 1.9f : 1.35f); // band at the top / bottom
        float side1 = rout * (over ? 0.8f : 0.5f);                                // outer edge where it meets the disk
        // Doppler at screen angle a: the disk point there sits at cos(a) * (left . e1) along e1, orbiting along e2
        float approach = (e2.x * view.x + e2.y * view.y + e2.z * view.z) * (left.x * e1.x + left.y * e1.y + left.z * e1.z);
        float theta = t * 0.16f + h.r(10) * 6.0f;
        float base = over ? 0.0f : Mth.PI;
        int segs = 40;
        for (int k = 0; k < segs; k++) {
            float a0 = base + Mth.PI * k / segs, a1 = base + Mth.PI * (k + 1) / segs, am = (a0 + a1) * 0.5f;
            float w0 = Math.abs(Mth.sin(a0)), w1 = Math.abs(Mth.sin(a1)), wm = Math.abs(Mth.sin(am));
            float in0 = Mth.lerp(w0, rin, hug0), in1 = Mth.lerp(w1, rin, hug0);
            float out0 = Mth.lerp(w0, side1, hug1), out1 = Mth.lerp(w1, side1, hug1);
            float doppler = Mth.cos(am) * approach;
            float beam = 1.0f + 0.55f * doppler;
            float red, green, blue;
            if (real) {
                red = 1.0f - 0.15f * Math.max(0.0f, doppler);
                green = 1.0f;
                blue = 1.0f + 0.25f * Math.max(0.0f, doppler) - 0.2f * Math.max(0.0f, -doppler);
            } else {
                red = 1.0f;
                green = 0.72f;
                blue = 0.35f + 0.3f * Math.max(0.0f, doppler);
            }
            // fades where it meets the real disk (no doubled glow at the junction); the secondary image is dimmer
            float alpha = bright * beam * Math.min(1.0f, 0.2f + 1.6f * wm) * (over ? 0.85f : 0.5f);
            float kIn = 0.5f * rin / rout, kOut = 0.5f;
            float c0 = Mth.cos(a0 - theta), s0 = Mth.sin(a0 - theta), c1 = Mth.cos(a1 - theta), s1 = Mth.sin(a1 - theta);
            DRAW.quad(type, facing(c, left, up, a0, in0), facing(c, left, up, a1, in1), facing(c, left, up, a1, out1),
                    facing(c, left, up, a0, out0),
                    0.5f + kIn * c0, 0.5f + kIn * s0, 0.5f + kIn * c1, 0.5f + kIn * s1,
                    0.5f + kOut * c1, 0.5f + kOut * s1, 0.5f + kOut * c0, 0.5f + kOut * s0,
                    red * beam, green * beam, blue * beam, alpha);
        }
    }

    private static Vec3 facing(Vec3 c, Vector3f left, Vector3f up, float a, float r) {
        float ca = Mth.cos(a) * r, sa = Mth.sin(a) * r;
        return c.add(left.x * ca + up.x * sa, left.y * ca + up.y * sa, left.z * ca + up.z * sa);
    }

    /** One disk quad with planar UV (whole texture over the disk), turned by {@code theta}. */
    private static void quad(RenderType type, Vec3 c, Vector3f e1, Vector3f e2, float a0, float a1, float r0, float r1,
                             float rout, float theta, float r, float g, float b, float a) {
        // a band piece as a thin 4-corner plane: corners (a0,r0) (a1,r0) (a1,r1) (a0,r1)
        // planar UV of each corner; the texture turns with the orbit (features move toward increasing angle)
        float k0 = 0.5f * r0 / rout, k1 = 0.5f * r1 / rout;
        float c0 = Mth.cos(a0 - theta), s0 = Mth.sin(a0 - theta), c1 = Mth.cos(a1 - theta), s1 = Mth.sin(a1 - theta);
        DRAW.quad(type, point(c, e1, e2, a0, r0), point(c, e1, e2, a1, r0), point(c, e1, e2, a1, r1), point(c, e1, e2, a0, r1),
                0.5f + k0 * c0, 0.5f + k0 * s0, 0.5f + k0 * c1, 0.5f + k0 * s1,
                0.5f + k1 * c1, 0.5f + k1 * s1, 0.5f + k1 * c0, 0.5f + k1 * s0, r, g, b, a);
    }

    private static Vec3 point(Vec3 c, Vector3f e1, Vector3f e2, float a, float r) {
        float ca = Mth.cos(a) * r, sa = Mth.sin(a) * r;
        return c.add(e1.x * ca + e2.x * sa, e1.y * ca + e2.y * sa, e1.z * ca + e2.z * sa);
    }

    /** Jagged electric arcs from the photon ring outward, re-rolled every 2 ticks. */
    private static void arcs(Hole h, Vec3 c, float s, float t, float unstable) {
        RenderType spark = glow(FxTextures.BOMB_SPARK);
        RandomSource random = RandomSource.create(h.key * 31L + (long) (t / 2.0f));
        int bolts = 1 + (int) (4 * unstable);
        for (int i = 0; i < bolts; i++) {
            Vec3 dir = new Vec3(random.nextDouble() - 0.5, (random.nextDouble() - 0.5) * 0.8, random.nextDouble() - 0.5);
            if (dir.lengthSqr() < 1.0e-4) continue;
            dir = dir.normalize();
            Vec3 p = c.add(dir.scale(s * 1.1));
            double len = s * (1.5 + 2.5 * random.nextDouble());
            for (int k = 0; k < 5; k++) {
                Vec3 jitter = new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.5, random.nextDouble() - 0.5).scale(len * 0.35);
                Vec3 q = p.add(dir.scale(len / 5.0)).add(jitter);
                DRAW.ribbon(spark, p, q, s * 0.06f, 1.0f, 0.0f, 0.8f, 0.7f, 1.0f, 0.9f * unstable);
                p = q;
            }
        }
    }

    // ---- camera tremor near an unstable or imploding hole -----------------------------------------

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (HOLES.isEmpty() || !SkyClientConfig.screenShake()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = (float) event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        float amp = 0.0f;
        for (Hole h : HOLES.values()) {
            float t = h.clock.render(pt);
            double dist = cam.distanceTo(h.core);
            double range = Math.max(32.0, h.radius * 3.0);
            if (dist > range) continue;
            float k = (float) (1.0 - dist / range);
            amp += 0.6f * h.unstable(t) * k;
            if (t > h.collapseAt && t < h.endAt()) amp += 0.4f * (1.0f - (t - h.collapseAt) / (h.endAt() - h.collapseAt)) * k;
        }
        amp = Math.min(amp, 1.2f) * mc.options.screenEffectScale().get().floatValue();
        if (amp < 0.002f) return;
        float w = (mc.player != null ? mc.player.tickCount : 0) + pt;
        event.setYaw(event.getYaw() + amp * 0.8f * Mth.sin(w * 2.3f));
        event.setPitch(event.getPitch() + amp * 0.6f * Mth.sin(w * 3.1f + 1.3f));
    }

    // ---- easing ----------------------------------------------------------------------------------

    static float smooth(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    /** Ease out with a small overshoot (opening "pop"). */
    static float backOut(float x) {
        float c1 = 1.4f, c3 = c1 + 1.0f;
        float u = x - 1.0f;
        return 1.0f + c3 * u * u * u + c1 * u * u;
    }

    private BlackHoleVisuals() {}
}
