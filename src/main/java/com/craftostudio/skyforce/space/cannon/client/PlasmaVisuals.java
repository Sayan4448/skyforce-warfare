package com.craftostudio.skyforce.space.cannon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.cannon.PlasmaBallEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Client: every Jupiter cannon plasma ball this client knows of, from its far visual
 * ({@link SpaceVisualMessage#PLASMA_BALL}, sent to every player within 512 blocks), drawn at
 * {@code AFTER_PARTICLES} whatever the entity tracking range: the charging star high in the sky, then the blue-white
 * plasma sphere (white core, two counter-rotating plasma layers, Fresnel rim, flickering halo) falling along its path
 * with a long tapering trail and sparks, then a blue shock shell and arcs at the impact (the crater flash, ground rings
 * and shake are the shared SpaceBlast visual). A sound follows the ball. Starts the shooter's cinematic.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PlasmaVisuals {
    /** Aftermath drawn after the impact (ticks), then the visual is dropped. */
    static final int AFTER_TICKS = 50;
    /** No message for this long (and no impact): dropped. */
    private static final int DROP_AFTER = 120;
    private static final int MAX_BALLS = 32;
    private static final double PARTICLE_RANGE = 160.0;

    /** One ball, client copy. */
    public static final class Ball {
        public final int key;
        public Vec3 target = Vec3.ZERO, start = Vec3.ZERO;
        public float radius;
        public int power;
        public final SyncClock clock = new SyncClock(PlasmaBallEntity.VISUAL_SYNC_TICKS);
        /** Age of the impact (-1 = none yet), and where. */
        public float impactAge = -1f;
        public Vec3 impactPos = Vec3.ZERO;
        boolean flying, charging;

        Ball(int key) {
            this.key = key;
        }

        public boolean impacted() {
            return impactAge >= 0f;
        }

        /** Ball centre at a render age (on the path; at the impact point after it). */
        public Vec3 position(float age) {
            if (impacted() && age >= impactAge) return impactPos;
            return start.add(target.subtract(start).scale(PlasmaBallEntity.progress(age)));
        }

        /** Unit direction of travel. */
        public Vec3 direction() {
            Vec3 d = target.subtract(start);
            return d.lengthSqr() < 1.0e-6 ? new Vec3(0.0, -1.0, 0.0) : d.normalize();
        }

        public float renderAge(float partialTick) {
            return clock.renderAge(partialTick);
        }

        boolean finished() {
            return impacted() && clock.ageF() > impactAge + AFTER_TICKS;
        }
    }

    private static final Map<Integer, Ball> BALLS = new HashMap<>();
    private static final Collection<Ball> VIEW = Collections.unmodifiableCollection(BALLS.values());
    private static final FxDraw DRAW = new FxDraw();
    @Nullable private static ClientLevel lastLevel;

    public static Collection<Ball> all() {
        return VIEW;
    }

    public static boolean alive(Ball ball) {
        return BALLS.get(ball.key) == ball;
    }

    /** Handler of {@link SpaceVisualMessage#PLASMA_BALL} (client thread). */
    public static void receive(SpaceVisualMessage msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level != lastLevel) {
            BALLS.clear();
            lastLevel = mc.level;
        }
        if (msg.has(SpaceVisualMessage.FLAG_END)) {
            BALLS.remove(msg.key());
            return;
        }
        Ball ball = BALLS.get(msg.key());
        boolean fresh = ball == null;
        if (fresh) {
            if (BALLS.size() >= MAX_BALLS) return;
            ball = new Ball(msg.key());
            BALLS.put(msg.key(), ball);
        }
        int power = SpaceRemoteItem.clampPower(msg.power());
        Vec3 dir = msg.direction();
        // Network input: a sane path only (the server sends start - target, at most a few hundred blocks).
        if (!finite(dir) || dir.lengthSqr() > 4096.0 * 4096.0) dir = new Vec3(0.0, PlasmaBallEntity.ALTITUDE, 0.0);
        ball.power = power;
        ball.radius = Mth.clamp(msg.radius(), 1.0f, SpaceBlast.MAX_RADIUS);
        if (msg.has(PlasmaBallEntity.FLAG_IMPACT)) {
            if (!ball.impacted()) {
                if (fresh) {
                    ball.target = msg.position();
                    ball.start = ball.target.add(dir);
                }
                ball.clock.sync(Mth.clamp(msg.age(), 0, PlasmaBallEntity.IMPACT_AGE + 1));
                ball.impactAge = ball.clock.ageF();
                ball.impactPos = msg.position();
                ball.clock.release();
            }
            return;
        }
        ball.target = msg.position();
        ball.start = ball.target.add(dir);
        ball.clock.sync(Mth.clamp(msg.age(), 0, PlasmaBallEntity.IMPACT_AGE + 1));
        if (fresh && msg.has(SpaceVisualMessage.FLAG_USER) && msg.has(SpaceVisualMessage.FLAG_CINEMATIC) && msg.age() <= 5
                && SkyClientConfig.cinematicSpace()) {
            LocalPlayer player = mc.player;
            // Defence in depth (the server already decided): never hold the shooter still in his own blast zone.
            if (player != null && !SpaceRemoteItem.withinDanger(player.position(), ball.target, PlasmaBallEntity.dangerRadius(ball.radius))) {
                CannonCinematic.start(ball);
            }
        }
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    // ---- ticking -------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            BALLS.clear();
            lastLevel = mc.level;
            return;
        }
        if (mc.isPaused() || BALLS.isEmpty()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Iterator<Ball> it = BALLS.values().iterator(); it.hasNext(); ) {
            Ball b = it.next();
            if (!b.impacted() && b.clock.sinceSync() > DROP_AFTER) {
                it.remove();
                continue;
            }
            if (b.clock.tick()) {
                sounds(mc, b);
                particles(mc.level, b, cam);
            }
            if (b.finished()) it.remove();
        }
    }

    /** Hearing ranges (blocks) of the follow sounds: the star / ball start about 275 blocks from the target. */
    static final int CHARGE_SOUND_RANGE = 576, FIRE_SOUND_RANGE = 640;

    private static void sounds(Minecraft mc, Ball b) {
        float age = b.clock.ageF();
        if (!b.charging && !b.impacted() && age < PlasmaBallEntity.CHARGE_TICKS - 10) {
            b.charging = true;
            mc.getSoundManager().play(new FollowSound(SkySounds.ORBITAL_CHARGE.get(), SoundSource.BLOCKS, 0.8f, 1.35f, 10,
                    CHARGE_SOUND_RANGE, () -> b.position(b.clock.ageF()),
                    () -> alive(b) && !b.impacted() && b.clock.ageF() < PlasmaBallEntity.CHARGE_TICKS + 4));
        }
        if (!b.flying && !b.impacted() && age >= PlasmaBallEntity.CHARGE_TICKS - 1) {
            b.flying = true;
            mc.getSoundManager().play(new FollowSound(SkySounds.JUPITER_CANNON_FIRE.get(), SoundSource.BLOCKS, 1.0f, 0.95f, 4,
                    FIRE_SOUND_RANGE, () -> b.position(b.clock.ageF()), () -> alive(b) && !b.impacted()));
        }
    }

    private static void particles(ClientLevel level, Ball b, Vec3 cam) {
        float age = b.clock.ageF();
        RandomSource rand = level.random;
        float r = PlasmaBallEntity.ballRadius(b.power);
        if (b.impacted()) {
            float t = age - b.impactAge;
            if (t < 16 && cam.distanceToSqr(b.impactPos) < PARTICLE_RANGE * PARTICLE_RANGE * 4) {
                for (int i = 0; i < 6; i++) {
                    Vec3 d = new Vec3(rand.nextGaussian(), Math.abs(rand.nextGaussian()), rand.nextGaussian()).normalize();
                    Vec3 p = b.impactPos.add(d.scale(b.radius * (0.3 + rand.nextDouble() * 0.7)));
                    level.addAlwaysVisibleParticle(ParticleTypes.ELECTRIC_SPARK, true, p.x, p.y, p.z, d.x * 0.6, d.y * 0.6, d.z * 0.6);
                }
            }
            return;
        }
        if (age < PlasmaBallEntity.CHARGE_TICKS) return;
        Vec3 p = b.position(age);
        if (cam.distanceToSqr(p) > PARTICLE_RANGE * PARTICLE_RANGE) return;
        Vec3 back = b.direction().scale(-1.0);
        for (int i = 0; i < 4; i++) {
            Vec3 o = new Vec3(rand.nextGaussian(), rand.nextGaussian(), rand.nextGaussian()).scale(r * 0.5);
            Vec3 q = p.add(o).add(back.scale(rand.nextDouble() * r * 3.0));
            level.addAlwaysVisibleParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.ELECTRIC_SPARK, true,
                    q.x, q.y, q.z, back.x * 0.2 + o.x * 0.05, back.y * 0.2 + o.y * 0.05, back.z * 0.2 + o.z * 0.05);
        }
    }

    // ---- rendering -----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BALLS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        DRAW.begin(event.getCamera(), 1.0f);
        for (Ball b : BALLS.values()) draw(b, b.renderAge(pt));
        // The level pose stack holds the camera rotation at this stage: camera-relative positions with it.
        DRAW.flush(mc.renderBuffers().bufferSource(), event.getPoseStack().last().pose(), FxDraw.farPlane(event.getProjectionMatrix()));
    }

    private static void draw(Ball b, float age) {
        RenderType glow = BombRenderTypes.glow(BombRenderTypes.GLOW);
        RenderType plasma = BombRenderTypes.glow(SpaceTex.plasma());
        RenderType trail = BombRenderTypes.glow(SpaceTex.plasmaTrail());
        RenderType ring = BombRenderTypes.glow(BombRenderTypes.RING);
        RenderType spark = BombRenderTypes.glow(BombRenderTypes.SPARK);
        float r = PlasmaBallEntity.ballRadius(b.power);
        float flicker = 1.0f + 0.05f * Mth.sin(age * 2.7f) + 0.03f * Mth.sin(age * 7.3f + 1.0f);

        if (b.impacted() && age >= b.impactAge) {
            aftermath(b, age - b.impactAge, glow, ring, spark);
            return;
        }
        if (age < PlasmaBallEntity.CHARGE_TICKS) {
            // a star brightening high in the sky while the station charges, sparks converging on it
            float k = Mth.clamp(age / PlasmaBallEntity.CHARGE_TICKS, 0.0f, 1.0f);
            float pulse = 1.0f + 0.25f * Mth.sin(age * (0.4f + 0.6f * k));
            Vec3 s = b.start;
            DRAW.sprite(glow, false, s, r * (0.5f + 2.5f * k) * pulse, 0.0f, 0.45f, 0.7f, 1.0f, 0.25f + 0.5f * k);
            DRAW.sprite(plasma, false, s, r * (0.2f + 0.9f * k) * pulse, age * 0.2f, 0.85f, 0.95f, 1.0f, 0.4f + 0.6f * k);
            for (int i = 0; i < 10; i++) {
                float ph = (age * (0.03f + 0.02f * k) + i / 10.0f) % 1.0f;
                float ang = i * 2.4f + age * 0.07f;
                double d = r * 6.0 * (1.0f - ph);
                Vec3 q = s.add(Math.cos(ang) * d, Math.sin(ang * 1.3f) * d * 0.6, Math.sin(ang) * d);
                DRAW.sprite(glow, false, q, r * 0.25f, 0.0f, 0.6f, 0.85f, 1.0f, Mth.sin(ph * Mth.PI) * k);
            }
            return;
        }
        Vec3 p = b.position(age);
        Vec3 dir = b.direction();
        float travelled = (float) (b.target.subtract(b.start).length() * PlasmaBallEntity.progress(age));
        // trail: a long tapering ribbon behind the ball, brighter near it, textures scrolling backward
        float len = Math.min(travelled, 70.0f + 22.0f * b.power);
        int pieces = 8;
        for (int i = 0; i < pieces; i++) {
            float d0 = len * i / pieces, d1 = len * (i + 1) / pieces;
            Vec3 a = p.subtract(dir.scale(d0)), c = p.subtract(dir.scale(d1));
            float w0 = r * 1.1f * (1.0f - 0.8f * i / pieces), w1 = r * 1.1f * (1.0f - 0.8f * (i + 1) / pieces);
            float al0 = 0.85f * (1.0f - i / (float) pieces), al1 = 0.85f * (1.0f - (i + 1) / (float) pieces);
            float scroll = -age * 0.15f;
            DRAW.streak(trail, false, c, a, w1, w0, scroll + d1 / 24.0f, scroll + d0 / 24.0f, 0.45f, 0.75f, 1.0f, al1, al0);
            DRAW.streak(glow, false, c, a, w1 * 0.35f, w0 * 0.35f, 0.0f, 1.0f, 0.9f, 0.97f, 1.0f, al1 * 0.6f, al0 * 0.6f);
        }
        // the sphere: halo, two plasma layers turning both ways, Fresnel rim, white core
        DRAW.sprite(glow, false, p, r * 3.4f * flicker, 0.0f, 0.3f, 0.55f, 1.0f, 0.32f);
        DRAW.sprite(plasma, false, p, r * 1.3f * flicker, age * 0.11f, 0.55f, 0.8f, 1.0f, 0.95f);
        DRAW.sprite(plasma, false, p, r * 1.08f, -age * 0.17f + 1.3f, 0.75f, 0.9f, 1.0f, 0.75f);
        // Fresnel rim: a shell sphere that only glows at its silhouette (the ring texture is a band, not a rim)
        DRAW.sphere(BombRenderTypes.glow(BombRenderTypes.SHELL), p, r * 1.12f, 8, 16, age * 0.04f, 1.0f,
                0.6f, 0.85f, 1.0f, 0.9f);
        DRAW.sprite(glow, false, p, r * 0.6f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f);
        // lightning crawling over it
        for (int i = 0; i < 3; i++) {
            float a1 = age * 0.9f + i * 2.1f;
            Vec3 o1 = new Vec3(Math.cos(a1), Math.sin(a1 * 1.7f), Math.sin(a1)).scale(r * 1.05f);
            Vec3 o2 = new Vec3(Math.cos(a1 + 1.1f), Math.sin(a1 * 1.7f + 0.9f), Math.sin(a1 + 1.1f)).scale(r * 1.3f);
            DRAW.streak(spark, false, p.add(o1), p.add(o2), r * 0.08f, r * 0.04f, 0.0f, 1.0f, 0.8f, 0.95f, 1.0f, 0.8f, 0.3f);
        }
        // light cast on the ground below as it comes close
        float near = Mth.clamp(1.0f - (float) (p.y - b.target.y) / 120.0f, 0.0f, 1.0f);
        if (near > 0.0f) {
            DRAW.flat(glow, false, b.target.add(0.0, 0.3, 0.0), r * (3.0f + 4.0f * near), age * 0.05f, 0.4f, 0.65f, 1.0f, 0.35f * near * near);
        }
    }

    /** Blue shock shell, flash and arcs after the impact ({@code t} ticks since it). */
    private static void aftermath(Ball b, float t, RenderType glow, RenderType ring, RenderType spark) {
        Vec3 c = b.impactPos;
        float R = b.radius;
        float grow = 1.0f - (1.0f - Mth.clamp(t / 12.0f, 0.0f, 1.0f)) * (1.0f - Mth.clamp(t / 12.0f, 0.0f, 1.0f));
        float fade = 1.0f - Mth.clamp((t - 6.0f) / 30.0f, 0.0f, 1.0f);
        if (fade > 0.0f) {
            DRAW.sphere(BombRenderTypes.glow(BombRenderTypes.SHELL), c, R * (0.3f + 1.1f * grow), 10, 20, t * 0.03f, 1.0f,
                    0.45f, 0.75f, 1.0f, 0.75f * fade);
            DRAW.sprite(glow, false, c.add(0.0, R * 0.2, 0.0), R * (0.8f + 1.6f * grow), 0.0f, 0.5f, 0.8f, 1.0f, 0.6f * fade * fade);
            DRAW.ring(ring, c.add(0.0, 0.5, 0.0), R * (0.2f + 1.9f * grow), R * (0.5f + 2.3f * grow), 48, 6.0f, t * 0.02f,
                    0.55f, 0.85f, 1.0f, 0.7f * fade);
        }
        if (t < 22.0f) {
            RandomSource rand = RandomSource.create(b.key * 31L + (long) t);
            for (int i = 0; i < 6; i++) {
                Vec3 d = new Vec3(rand.nextGaussian(), Math.abs(rand.nextGaussian()) + 0.2, rand.nextGaussian()).normalize();
                Vec3 from = c.add(d.scale(R * 0.2));
                Vec3 to = c.add(d.scale(R * (0.6 + rand.nextDouble() * 0.8)));
                DRAW.streak(spark, false, from, to, 0.5f, 0.2f, 0.0f, 1.0f, 0.75f, 0.9f, 1.0f, 0.9f * (1.0f - t / 22.0f), 0.2f);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        BALLS.clear();
        lastLevel = null;
    }

    private PlasmaVisuals() {}
}
