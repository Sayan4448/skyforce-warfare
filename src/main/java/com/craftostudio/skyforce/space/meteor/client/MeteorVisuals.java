package com.craftostudio.skyforce.space.meteor.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.cinema.client.CinemaRenderTypes;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceRemoteItem;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.cannon.client.FollowSound;
import com.craftostudio.skyforce.space.cannon.client.FxDraw;
import com.craftostudio.skyforce.space.cannon.client.ModelDraw;
import com.craftostudio.skyforce.space.cannon.client.SceneKit;
import com.craftostudio.skyforce.space.cannon.client.SpaceTex;
import com.craftostudio.skyforce.space.cannon.client.SyncClock;
import com.craftostudio.skyforce.space.meteor.MeteorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Client: every planetary strike meteor this client knows of, from its far visual ({@link SpaceVisualMessage#METEOR},
 * sent to every player within 512 blocks), drawn at {@code AFTER_PARTICLES} whatever the entity tracking range:
 * the rock ({@code skyforce:meteor_rock} scaled to 12-24 blocks, tumbling; boxes of blackstone if the model is missing)
 * with its leading faces red-hot, a glowing shock front, a long fire trail and a smoke trail that stays in the sky, then
 * the dust cloud, dust column and ground shockwave ring of the impact (the crater flash and shake are the shared
 * SpaceBlast visual). The entry roar follows the rock. Starts the shooter's cinematic.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class MeteorVisuals {
    /** Aftermath drawn after the impact (ticks): dust, smoke trail fading. */
    static final int AFTER_TICKS = 300;
    /** Smoke puffs of the trail live this long (ticks). */
    private static final float SMOKE_LIFE = 320f;
    private static final int DROP_AFTER = 120;
    private static final int MAX_ROCKS = 16;
    private static final double PARTICLE_RANGE = 220.0;
    private static final ResourceLocation BLACKSTONE = new ResourceLocation("minecraft", "textures/block/blackstone.png");
    /** Sunlight on the rock (world frame), from high up. */
    private static final Vector3f SUN = new Vector3f(0.3f, 0.9f, 0.25f).normalize();

    /** One meteor, client copy. */
    public static final class Rock {
        public final int key;
        public Vec3 target = Vec3.ZERO, start = Vec3.ZERO;
        public float radius;
        public int power;
        public final SyncClock clock = new SyncClock(MeteorEntity.VISUAL_SYNC_TICKS);
        public float impactAge = -1f;
        public Vec3 impactPos = Vec3.ZERO;
        boolean roaring;
        /** Tumble axis (unit, perpendicular-ish to the path). */
        final Vector3f spinAxis;

        Rock(int key) {
            this.key = key;
            float a = SceneKit.hash(key) * Mth.TWO_PI;
            spinAxis = new Vector3f(Mth.cos(a), 0.35f, Mth.sin(a)).normalize();
        }

        public boolean impacted() {
            return impactAge >= 0f;
        }

        public Vec3 position(float age) {
            if (impacted() && age >= impactAge) return impactPos;
            return start.add(target.subtract(start).scale(MeteorEntity.progress(age)));
        }

        public Vec3 direction() {
            Vec3 d = target.subtract(start);
            return d.lengthSqr() < 1.0e-6 ? new Vec3(0.0, -1.0, 0.0) : d.normalize();
        }

        /** Entry heating 0..1 along the path (none while it leaves its orbit). */
        public static float heat(float progress) {
            return smooth(0.02f, 0.3f, progress);
        }

        public float renderAge(float partialTick) {
            return clock.renderAge(partialTick);
        }

        boolean finished() {
            return impacted() && clock.ageF() > impactAge + AFTER_TICKS;
        }
    }

    private static final Map<Integer, Rock> ROCKS = new HashMap<>();
    private static final Collection<Rock> VIEW = Collections.unmodifiableCollection(ROCKS.values());
    private static final FxDraw DRAW = new FxDraw();
    @Nullable private static ClientLevel lastLevel;

    public static Collection<Rock> all() {
        return VIEW;
    }

    public static boolean alive(Rock rock) {
        return ROCKS.get(rock.key) == rock;
    }

    /** Handler of {@link SpaceVisualMessage#METEOR} (client thread). */
    public static void receive(SpaceVisualMessage msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level != lastLevel) {
            ROCKS.clear();
            lastLevel = mc.level;
        }
        if (msg.has(SpaceVisualMessage.FLAG_END)) {
            ROCKS.remove(msg.key());
            return;
        }
        Rock rock = ROCKS.get(msg.key());
        boolean fresh = rock == null;
        if (fresh) {
            if (ROCKS.size() >= MAX_ROCKS) return;
            rock = new Rock(msg.key());
            ROCKS.put(msg.key(), rock);
        }
        Vec3 dir = msg.direction();
        // Network input: a sane path only (the server sends start - target, a few hundred blocks).
        if (!finite(dir) || dir.lengthSqr() > 4096.0 * 4096.0) dir = new Vec3(0.0, MeteorEntity.ALTITUDE, 0.0);
        rock.power = SpaceRemoteItem.clampPower(msg.power());
        rock.radius = Mth.clamp(msg.radius(), 1.0f, SpaceBlast.MAX_RADIUS);
        int age = Mth.clamp(msg.age(), 0, MeteorEntity.IMPACT_AGE + 1);
        if (msg.has(MeteorEntity.FLAG_IMPACT)) {
            if (!rock.impacted()) {
                if (fresh) {
                    rock.target = msg.position();
                    rock.start = rock.target.add(dir);
                }
                rock.clock.sync(age);
                rock.impactAge = rock.clock.ageF();
                rock.impactPos = msg.position();
                rock.clock.release();
            }
            return;
        }
        rock.target = msg.position();
        rock.start = rock.target.add(dir);
        rock.clock.sync(age);
        if (fresh && msg.has(SpaceVisualMessage.FLAG_USER) && msg.has(SpaceVisualMessage.FLAG_CINEMATIC) && msg.age() <= 5
                && SkyClientConfig.cinematicSpace()) {
            LocalPlayer player = mc.player;
            // Defence in depth (the server already decided): never hold the shooter still in his own blast zone.
            if (player != null && !SpaceRemoteItem.withinDanger(player.position(), rock.target, MeteorEntity.dangerRadius(rock.radius))) {
                MeteorCinematic.start(rock);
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
            ROCKS.clear();
            lastLevel = mc.level;
            return;
        }
        if (mc.isPaused() || ROCKS.isEmpty()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Iterator<Rock> it = ROCKS.values().iterator(); it.hasNext(); ) {
            Rock r = it.next();
            if (!r.impacted() && r.clock.sinceSync() > DROP_AFTER) {
                it.remove();
                continue;
            }
            if (r.clock.tick()) {
                sound(mc, r);
                particles(mc.level, r, cam);
            }
            if (r.finished()) it.remove();
        }
    }

    /** Hearing range (blocks) of the entry roar: the fall starts about 580 blocks from the target. */
    static final int ENTRY_SOUND_RANGE = 896;

    private static void sound(Minecraft mc, Rock r) {
        if (r.roaring || r.impacted() || r.clock.ageF() < MeteorEntity.PUSH_TICKS) return;
        r.roaring = true;
        mc.getSoundManager().play(new FollowSound(SkySounds.METEOR_ENTRY.get(), SoundSource.BLOCKS, 1.0f, 0.8f, 40,
                ENTRY_SOUND_RANGE, () -> r.position(r.clock.ageF()), () -> alive(r) && !r.impacted()));
    }

    private static void particles(ClientLevel level, Rock r, Vec3 cam) {
        float age = r.clock.ageF();
        RandomSource rand = level.random;
        float size = MeteorEntity.size(r.power);
        if (r.impacted()) {
            float t = age - r.impactAge;
            Vec3 c = r.impactPos;
            if (cam.distanceToSqr(c) > PARTICLE_RANGE * PARTICLE_RANGE * 4) return;
            float R = r.radius;
            if (t < 100 && rand.nextInt(2) == 0) {
                double a = rand.nextDouble() * Math.PI * 2, d = Math.sqrt(rand.nextDouble()) * R;
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, c.x + Math.cos(a) * d, c.y + 1.0,
                        c.z + Math.sin(a) * d, 0.0, 0.08, 0.0);
            }
            if (t < 30) {
                for (int i = 0; i < 4; i++) {
                    double a = rand.nextDouble() * Math.PI * 2, d = rand.nextDouble() * R * 0.6;
                    level.addAlwaysVisibleParticle(ParticleTypes.LAVA, true, c.x + Math.cos(a) * d, c.y + 0.5, c.z + Math.sin(a) * d, 0, 0, 0);
                }
            }
            if (t < 6) {
                BlockParticleOption stone = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState());
                for (int i = 0; i < 24; i++) {
                    Vec3 d = new Vec3(rand.nextGaussian(), 0.6 + rand.nextDouble(), rand.nextGaussian()).normalize();
                    Vec3 p = c.add(d.scale(R * 0.4));
                    level.addAlwaysVisibleParticle(stone, true, p.x, p.y, p.z, d.x * 1.6, d.y * 1.4, d.z * 1.6);
                }
            }
            return;
        }
        float q = MeteorEntity.progress(age);
        float h = Rock.heat(q);
        if (h < 0.1f) return;
        Vec3 p = r.position(age);
        if (cam.distanceToSqr(p) > PARTICLE_RANGE * PARTICLE_RANGE) return;
        Vec3 back = r.direction().scale(-1.0);
        int n = 2 + (int) (h * 4);
        for (int i = 0; i < n; i++) {
            Vec3 o = new Vec3(rand.nextGaussian(), rand.nextGaussian(), rand.nextGaussian()).scale(size * 0.35);
            Vec3 s = p.add(o).add(back.scale(rand.nextDouble() * size * 1.5));
            level.addAlwaysVisibleParticle(i % 3 == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, true, s.x, s.y, s.z,
                    back.x * 0.3, back.y * 0.3, back.z * 0.3);
            level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, s.x, s.y, s.z, back.x * 0.15, back.y * 0.15, back.z * 0.15);
        }
        if (rand.nextInt(3) == 0) {
            Vec3 s = p.add(back.scale(size * 1.2));
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, s.x, s.y, s.z, 0.0, 0.02, 0.0);
        }
    }

    // ---- rendering -----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ROCKS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        float far = FxDraw.farPlane(event.getProjectionMatrix());
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float daylight = Mth.clamp(mc.level.getSkyDarken(pt), 0.2f, 1.0f);
        Vec3 cam = event.getCamera().getPosition();
        // 1. the rocks (opaque, depth written), so the glow drawn after is hidden behind them where it must be
        boolean drew = false;
        for (Rock r : ROCKS.values()) {
            float age = r.renderAge(pt);
            if (r.impacted() && age >= r.impactAge) continue;
            rock(r, age, pose, buffers, cam, far, daylight);
            drew = true;
        }
        if (drew) buffers.endBatch();
        // 2. fire, glow, smoke and dust
        DRAW.begin(event.getCamera(), daylight);
        for (Rock r : ROCKS.values()) effects(r, r.renderAge(pt));
        // The level pose stack holds the camera rotation at this stage: camera-relative positions with it.
        DRAW.flush(buffers, pose.last().pose(), far);
    }

    /** The rock model at its path position, tumbling, red-hot on the faces that lead. */
    private static void rock(Rock r, float age, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float far, float daylight) {
        Vec3 p = r.position(age);
        float size = MeteorEntity.size(r.power);
        float h = Rock.heat(MeteorEntity.progress(age));
        double dx = p.x - cam.x, dy = p.y - cam.y, dz = p.z - cam.z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        // past the far plane: drawn nearer and smaller along the same line of sight (same pixels)
        double limit = Math.max(32.0, far * 0.85 - size);
        float k = dist > limit ? (float) (limit / dist) : 1.0f;
        // sun and heat direction in the view frame (the pose's normal matrix is the camera rotation here)
        Matrix3f view = pose.last().normal();
        Vector3f sun = view.transform(new Vector3f(SUN));
        Vec3 d = r.direction();
        Vector3f heat = view.transform(new Vector3f((float) d.x, (float) d.y, (float) d.z));
        float[] hot = ramp(h);
        float light = 0.18f + 0.82f * daylight;
        ModelDraw.Shade shade = (nx, ny, nz, out) -> {
            float lit = (0.22f + 0.6f * Math.max(0f, nx * sun.x + ny * sun.y + nz * sun.z)) * light;
            float lead = Math.max(0f, nx * heat.x + ny * heat.y + nz * heat.z);
            float glow = h * (0.25f + 0.95f * lead * lead);
            out[0] = lit * (1f - glow * 0.5f) + hot[0] * glow;
            out[1] = lit * (1f - glow * 0.6f) + hot[1] * glow * 0.85f;
            out[2] = lit * (1f - glow * 0.7f) + hot[2] * glow * 0.6f;
            out[3] = 1f;
        };
        pose.pushPose();
        pose.translate(dx * k, dy * k, dz * k);
        pose.mulPose(Axis.of(r.spinAxis).rotationDegrees(age * 0.9f + r.key % 360));
        BBModel model = ModelDraw.model("meteor_rock");
        if (model != null) {
            ModelDraw.Bounds bb = ModelDraw.bounds(model);
            float s = size / bb.size() * k;
            pose.scale(s, s, s);
            pose.translate(-bb.centerX(), -bb.centerY(), -bb.centerZ());
            ModelDraw.render(model, pose, buffers, dist < 96.0, shade);
        } else {
            float s = size * 0.5f * k;
            pose.scale(s, s, s);
            var vc = buffers.getBuffer(CinemaRenderTypes.cutout(BLACKSTONE));
            PoseStack.Pose last = pose.last();
            ModelDraw.box(vc, last, -0.8f, -0.7f, -0.75f, 0.75f, 0.7f, 0.8f, 2f, shade);
            ModelDraw.box(vc, last, -0.45f, 0.5f, -0.5f, 0.4f, 1.0f, 0.35f, 1f, shade);
            ModelDraw.box(vc, last, 0.55f, -0.4f, -0.3f, 1.0f, 0.3f, 0.45f, 1f, shade);
            ModelDraw.box(vc, last, -1.0f, -0.35f, 0.1f, -0.6f, 0.25f, 0.7f, 1f, shade);
            ModelDraw.box(vc, last, -0.3f, -1.0f, -0.4f, 0.45f, -0.55f, 0.3f, 1f, shade);
        }
        pose.popPose();
    }

    /** Glow colour of the entry: dark red high up, then orange, then yellow-white near the ground. */
    static float[] ramp(float h) {
        if (h < 0.5f) {
            float k = h / 0.5f;
            return new float[]{Mth.lerp(k, 0.6f, 1.0f), Mth.lerp(k, 0.12f, 0.45f), Mth.lerp(k, 0.03f, 0.1f)};
        }
        float k = (h - 0.5f) / 0.5f;
        return new float[]{1.0f, Mth.lerp(k, 0.45f, 0.88f), Mth.lerp(k, 0.1f, 0.6f)};
    }

    private static void effects(Rock r, float age) {
        RenderType glow = BombRenderTypes.glow(BombRenderTypes.GLOW);
        RenderType fire = BombRenderTypes.glow(SpaceTex.meteorFire());
        RenderType smoke = BombRenderTypes.smoke(SpaceTex.rockDust());
        RenderType ring = BombRenderTypes.glow(BombRenderTypes.RING);
        float size = MeteorEntity.size(r.power);
        smokeTrail(r, age, smoke, size);
        if (r.impacted() && age >= r.impactAge) {
            impact(r, age - r.impactAge, smoke, glow, ring);
            return;
        }
        float q = MeteorEntity.progress(age);
        float h = Rock.heat(q);
        Vec3 p = r.position(age);
        if (h <= 0.0f) {
            // still out of the atmosphere: a faint dot of reflected light
            DRAW.sprite(glow, false, p, size * 0.9f, 0.0f, 0.8f, 0.78f, 0.72f, 0.35f);
            return;
        }
        Vec3 dir = r.direction();
        float[] c = ramp(h);
        float flicker = 1.0f + 0.07f * Mth.sin(age * 3.3f) + 0.04f * Mth.sin(age * 8.1f);
        // fire trail behind, tapering
        float len = (50.0f + 14.0f * r.power) * h + size;
        int pieces = 6;
        for (int i = 0; i < pieces; i++) {
            float d0 = len * i / pieces, d1 = len * (i + 1) / pieces;
            Vec3 a = p.subtract(dir.scale(d0)), b = p.subtract(dir.scale(d1));
            float w0 = size * 0.62f * (1.0f - 0.7f * i / pieces), w1 = size * 0.62f * (1.0f - 0.7f * (i + 1) / pieces);
            float al0 = 0.9f * h * (1.0f - i / (float) pieces), al1 = 0.9f * h * (1.0f - (i + 1) / (float) pieces);
            float scroll = -age * 0.12f;
            DRAW.streak(fire, false, b, a, w1 * flicker, w0 * flicker, scroll + d1 / 30.0f, scroll + d0 / 30.0f,
                    c[0], c[1], c[2], al1, al0);
        }
        // shock front: a bow of glowing gas just ahead of the rock, and the core of it
        Vec3 front = p.add(dir.scale(size * 0.45));
        DRAW.streak(fire, false, p.subtract(dir.scale(size * 0.3)), p.add(dir.scale(size * 0.62)), size * 0.78f, size * 0.55f,
                0.0f, 1.0f, c[0], c[1], c[2], 0.75f * h, 0.95f * h);
        DRAW.sprite(glow, false, front, size * (0.55f + 0.5f * h) * flicker, 0.0f, c[0], c[1], c[2], 0.85f * h);
        DRAW.sprite(glow, false, front, size * 0.35f, 0.0f, 1.0f, 0.95f, 0.85f, 0.7f * h * h);
        // the sky lit around it
        DRAW.sprite(glow, false, p, size * 5.0f, 0.0f, 1.0f, 0.5f, 0.2f, 0.12f * h);
        // light on the ground below as it comes close
        float near = Mth.clamp(1.0f - (float) (p.y - r.target.y) / 160.0f, 0.0f, 1.0f);
        if (near > 0.0f) {
            DRAW.flat(glow, false, r.target.add(0.0, 0.3, 0.0), size * (2.0f + 3.0f * near), 0.0f, 1.0f, 0.55f, 0.25f, 0.4f * near * near);
        }
    }

    /** Smoke left in the sky along the path, puffs swelling and fading with the time since the rock passed. */
    private static void smokeTrail(Rock r, float age, RenderType smoke, float size) {
        float now = r.impacted() ? Math.min(age, r.impactAge) : age;
        float q = MeteorEntity.progress(now);
        float q0 = 0.03f;
        if (q <= q0) return;
        Vec3 path = r.target.subtract(r.start);
        double length = path.length();
        if (length < 1.0) return;
        float spacing = Math.max(3.0f, size * 0.6f);
        int count = Math.min(160, (int) ((q - q0) * length / spacing));
        float wind = 0.015f;
        for (int i = 0; i <= count; i++) {
            float qi = q0 + (float) (i * spacing / length);
            if (qi > q) break;
            float tau = age - MeteorEntity.ageAt(qi);
            if (tau < 0.0f || tau > SMOKE_LIFE) continue;
            float hh = Rock.heat(qi);
            if (hh < 0.05f) continue;
            float h1 = hash(r.key * 977 + i * 31), h2 = hash(r.key * 613 + i * 17), h3 = hash(r.key * 211 + i * 7);
            Vec3 at = r.start.add(path.scale(qi)).add((h1 - 0.5) * size * 0.6 + tau * wind * 10.0, (h2 - 0.5) * size * 0.6 + tau * 0.02,
                    (h3 - 0.5) * size * 0.6);
            float s = size * (0.45f + 0.25f * h1) + tau * 0.07f * (1.0f + 0.1f * r.power);
            float fade = (1.0f - tau / SMOKE_LIFE);
            float a = 0.5f * hh * fade * fade * Mth.clamp(tau / 4.0f, 0.0f, 1.0f);
            float g = 0.3f + 0.12f * h2 + 0.15f * Mth.clamp(tau / 120.0f, 0.0f, 1.0f);
            DRAW.sprite(smoke, true, at, s, h3 * 6.28f + tau * 0.004f, g, g * 0.95f, g * 0.9f, a);
        }
    }

    /** Dust cloud spreading over the ground, a dust column, the ground shockwave ring and the glowing crater. */
    private static void impact(Rock r, float t, RenderType smoke, RenderType glow, RenderType ring) {
        Vec3 c = r.impactPos;
        float R = r.radius;
        float in = smooth(0.0f, 4.0f, t);
        float out = 1.0f - smooth(110.0f, AFTER_TICKS, t);
        // shockwave ring over the ground (same timing as the server's shockwave)
        float p = Mth.clamp(t / MeteorEntity.SHOCK_TICKS, 0.0f, 1.0f);
        if (p < 1.0f) {
            float e = 1.0f - (1.0f - p) * (1.0f - p);
            float rad = R * Mth.lerp(e, MeteorEntity.SHOCK_INNER * 0.6f, MeteorEntity.SHOCK_OUTER);
            DRAW.ring(ring, c.add(0.0, 0.6, 0.0), rad - R * 0.3f, rad + R * 0.1f, 64, 8.0f, t * 0.02f, 1.0f, 0.85f, 0.7f, 0.85f * (1.0f - p));
        }
        // red-hot crater floor
        float hot = 1.0f - smooth(10.0f, 140.0f, t);
        if (hot > 0.0f) DRAW.flat(glow, false, c.add(0.0, 0.4, 0.0), R * 1.1f, t * 0.01f, 1.0f, 0.45f, 0.15f, 0.55f * hot);
        if (out <= 0.0f) return;
        // dust ring rolling outward
        float grow = 1.0f - (1.0f - Mth.clamp(t / 70.0f, 0.0f, 1.0f)) * (1.0f - Mth.clamp(t / 70.0f, 0.0f, 1.0f));
        for (int i = 0; i < 28; i++) {
            float ang = i * Mth.TWO_PI / 28 + hash(r.key + i) * 0.4f;
            float rad = R * (0.4f + 2.1f * grow) * (0.85f + 0.3f * hash(r.key * 3 + i));
            Vec3 at = c.add(Mth.cos(ang) * rad, 1.0 + R * 0.08 + t * 0.02 + hash(r.key * 5 + i) * R * 0.15, Mth.sin(ang) * rad);
            float s = R * 0.32f + t * 0.06f;
            float g = 0.46f + 0.08f * hash(r.key * 7 + i);
            DRAW.sprite(smoke, true, at, s, ang + t * 0.003f, g, g * 0.9f, g * 0.78f, 0.6f * in * out);
        }
        // dust column
        float rise = 1.0f - (1.0f - Mth.clamp(t / 80.0f, 0.0f, 1.0f)) * (1.0f - Mth.clamp(t / 80.0f, 0.0f, 1.0f));
        for (int k = 0; k < 14; k++) {
            float f = k / 14.0f;
            float y = R * (0.2f + 1.3f * f) * rise;
            float sway = hash(r.key * 11 + k) - 0.5f;
            Vec3 at = c.add(sway * R * 0.3, y, (hash(r.key * 13 + k) - 0.5f) * R * 0.3);
            float s = R * (0.35f + 0.25f * f) + t * 0.04f;
            float g = 0.38f + 0.1f * f;
            DRAW.sprite(smoke, true, at, s, k * 1.7f + t * 0.002f, g, g * 0.92f, g * 0.85f, 0.55f * in * out * (1.0f - 0.4f * f));
        }
    }

    private static float hash(int n) {
        return SceneKit.hash(n);
    }

    private static float smooth(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ROCKS.clear();
        lastLevel = null;
    }

    private MeteorVisuals() {}
}
