package com.craftostudio.skyforce.space.mothership.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.space.cannon.client.FollowSound;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.craftostudio.skyforce.space.blackhole.client.FxClock;
import com.craftostudio.skyforce.space.blackhole.client.FxDraw;
import com.craftostudio.skyforce.space.blackhole.client.FxTextures;
import com.craftostudio.skyforce.space.mothership.MothershipEntity;
import com.craftostudio.skyforce.space.mothership.MothershipTimeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import immersive_aircraft.resources.bbmodel.BBModel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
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
 * Client: the alien motherships, drawn from {@link SpaceVisualMessage#MOTHERSHIP} on the shared script
 * ({@link MothershipTimeline}, smooth clock), in {@code RenderLevelStageEvent.AFTER_PARTICLES}, so the whole show is seen
 * up to 512 blocks away (the entity itself keeps the fallback no-op renderer):
 * <ol>
 * <li>the ship: the {@code skyforce:mothership} model scaled to 68-100 blocks wide ({@link MothershipModel}; lit parts
 * full bright, rings turning), or a fallback saucer when the model is missing; fog relaxed so it stays visible far away;</li>
 * <li>its core glow and the charge rings turning faster and faster under it;</li>
 * <li>the green beam (texture {@code alien_beam}) with rings running down it, and the glow where it lands;</li>
 * <li>the portal: a dark spinning vortex ({@code portal_vortex}) with a purple / green rim, opening like a tear (a slit,
 * then wide), drawn after the ship so the part still inside (above the disc) is hidden; closing flash.</li>
 * </ol>
 * All of one ship is pulled toward the eye by ONE far-plane factor (hull, core, rings, beam, portal), so the
 * depth-written hull and the effects keep their order at any distance and render distance. The fallback saucer writes
 * no depth: it is split around the portal plane instead (far side, portal, near side).
 * Near particles: portal motes at the rim, sparks falling from the charging core. The user's cinematic starts here.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MothershipVisuals {
    private static final int DROP_AFTER = 200;
    private static final int MAX_SHIPS = 8;
    private static final double PARTICLE_RANGE = 128.0;
    /** Blocks between the hull's lowest point and the core point. */
    private static final double CORE_GAP = 0.6;
    private static final Vector3f X = new Vector3f(1.0f, 0.0f, 0.0f), Z = new Vector3f(0.0f, 0.0f, 1.0f);

    /** One mothership, from its messages. */
    public static final class Ship {
        public final int key;
        public Vec3 portal = Vec3.ZERO, target = Vec3.ZERO;
        public int hover = 60, power = 3, mode = MothershipTimeline.MODE_PRECISE;
        public float radius;
        public final FxClock clock = new FxClock(MothershipEntity.SYNC_TICKS);
        final float[] rnd = new float[64];
        boolean cinematicTried, humStarted;

        Ship(int key) {
            this.key = key;
            RandomSource random = RandomSource.create(key * 104729L + 3L);
            for (int i = 0; i < rnd.length; i++) rnd[i] = random.nextFloat();
        }

        public float width() {
            return MothershipTimeline.width(power);
        }

        public Vec3 hoverPos() {
            return target.add(0.0, hover, 0.0);
        }

        /** Ship centre at time {@code t}. */
        public Vec3 position(float t) {
            return MothershipTimeline.shipPosition(portal, hoverPos(), t, width());
        }

        /**
         * Core point just BELOW the hull at time {@code t} (the model is centred on its box, so its lowest point is
         * {@code bottom} under the centre): the core glow and the beam's top are outside the depth-writing hull, so they
         * show from below.
         */
        public Vec3 core(float t) {
            return position(t).add(0.0, -(MothershipModel.bottom(width()) + CORE_GAP), 0.0);
        }

        /** Heading (yaw, radians, IA convention atan2(x, z)) from the portal toward the hover point. */
        public float yaw() {
            Vec3 d = hoverPos().subtract(portal);
            return d.x * d.x + d.z * d.z < 1.0 ? 0.0f : (float) Math.atan2(d.x, d.z);
        }

        public boolean alive() {
            return SHIPS.get(key) == this;
        }

        /** Where the beam hits at time {@code t} (sweeps across the target in wide mode). */
        public Vec3 hit(float t) {
            return MothershipTimeline.beamPoint(portal, target, mode, MothershipTimeline.sweep(radius), t);
        }
    }

    private static final Map<Integer, Ship> SHIPS = new LinkedHashMap<>();
    private static final FxDraw DRAW = new FxDraw();
    private static ClientLevel lastLevel;

    /** Handler of {@link SpaceVisualMessage#MOTHERSHIP} (client thread). */
    public static void receive(SpaceVisualMessage m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || m.has(SpaceVisualMessage.FLAG_END)) {
            SHIPS.remove(m.key());
            if (SHIPS.isEmpty()) silence(mc);
            return;
        }
        Ship s = SHIPS.get(m.key());
        if (s == null) {
            if (SHIPS.size() >= MAX_SHIPS) return;
            s = new Ship(m.key());
            SHIPS.put(m.key(), s);
        }
        s.portal = m.position();
        Vec3 dir = m.direction();
        s.target = s.portal.add(dir.lengthSqr() > 600.0 * 600.0 ? Vec3.ZERO : dir);
        s.hover = Mth.clamp(m.data(), 16, 160);
        s.power = Mth.clamp(m.power(), 1, 5);
        s.radius = Mth.clamp(m.radius(), SpaceBlast.MIN_RADIUS, SpaceBlast.MAX_RADIUS);
        s.mode = m.has(SpaceVisualMessage.FLAG_A) ? MothershipTimeline.MODE_WIDE : MothershipTimeline.MODE_PRECISE;
        s.clock.sync(m.age());
        if (!s.humStarted && s.clock.age() < MothershipTimeline.ENTER_END) {
            s.humStarted = true;
            Ship ship = s;
            // Looped hum on the ship; stops itself once the ship is back in the wormhole or its visual is gone (V7 fix).
            mc.getSoundManager().play(new FollowSound(SkySounds.MOTHERSHIP_HUM.get(), SoundSource.HOSTILE, 1.0f, 0.8f, 40, 256,
                    () -> ship.position(ship.clock.age()),
                    () -> ship.alive() && ship.clock.age() < MothershipTimeline.ENTER_END).looped());
        }
        if (!s.cinematicTried && m.has(SpaceVisualMessage.FLAG_USER)) {
            s.cinematicTried = true;
            if (m.has(SpaceVisualMessage.FLAG_CINEMATIC) && SkyClientConfig.cinematicSpace()) MothershipCinematic.start(s);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            if (!SHIPS.isEmpty()) silence(mc);
            SHIPS.clear();
            lastLevel = mc.level;
            return;
        }
        if (mc.isPaused()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Iterator<Ship> it = SHIPS.values().iterator(); it.hasNext(); ) {
            Ship s = it.next();
            s.clock.tick();
            float t = s.clock.age();
            if (t > MothershipTimeline.END + 2 || s.clock.sinceSync() > DROP_AFTER) {
                it.remove();
                if (SHIPS.isEmpty()) silence(mc);
                continue;
            }
            if (!s.clock.frozen()) particles(mc.level, s, t, cam);
        }
    }

    /**
     * No mothership left: cut the long streamed one-shots still ringing (beam, hums of an older server), so nothing of
     * the ship is heard once it has gone.
     */
    private static void silence(Minecraft mc) {
        mc.getSoundManager().stop(SkySounds.MOTHERSHIP_HUM.get().getLocation(), SoundSource.HOSTILE);
        mc.getSoundManager().stop(SkySounds.MOTHERSHIP_BEAM.get().getLocation(), SoundSource.HOSTILE);
    }

    private static void particles(ClientLevel level, Ship s, float t, Vec3 cam) {
        RandomSource random = level.random;
        double range2 = PARTICLE_RANGE * PARTICLE_RANGE;
        float open = MothershipTimeline.portalOpen(t);
        if (open > 0.05f && s.portal.distanceToSqr(cam) < range2 * 4.0) {
            float r = MothershipTimeline.portalRadius(s.width()) * open;
            for (int i = 0; i < 3; i++) {
                double a = random.nextDouble() * Math.PI * 2.0;
                level.addParticle(ParticleTypes.REVERSE_PORTAL, s.portal.x + Math.cos(a) * r, s.portal.y - 0.5, s.portal.z + Math.sin(a) * r,
                        0.0, -0.05, 0.0);
            }
        }
        float charge = MothershipTimeline.charge(t);
        Vec3 core = s.core(t);
        if (charge > 0.0f && !MothershipTimeline.beamOn(t) && core.distanceToSqr(cam) < range2 * 2.0) {
            for (int i = 0; i < 1 + (int) (4 * charge); i++) {
                double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * s.width() * 0.18;
                level.addParticle(ParticleTypes.END_ROD, core.x + Math.cos(a) * d, core.y - 1.0, core.z + Math.sin(a) * d,
                        -Math.cos(a) * 0.05, -0.2 - random.nextDouble() * 0.3, -Math.sin(a) * 0.05);
            }
        }
        Vec3 hit = s.hit(t);
        if (MothershipTimeline.beamOn(t) && t >= MothershipTimeline.BEAM_LAND && hit.distanceToSqr(cam) < range2) {
            float r = beamRadius(s);
            for (int i = 0; i < 6; i++) {
                double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * r * 1.5;
                level.addParticle(random.nextBoolean() ? ParticleTypes.GLOW : ParticleTypes.SOUL_FIRE_FLAME,
                        hit.x + Math.cos(a) * d, hit.y + 0.3, hit.z + Math.sin(a) * d,
                        Math.cos(a) * 0.15, 0.2 + random.nextDouble() * 0.4, Math.sin(a) * 0.15);
            }
        }
    }

    static float beamRadius(Ship s) {
        return SkyConfig.scaled(MothershipTimeline.beamRadius(s.power, s.mode));
    }

    // ---- rendering -----------------------------------------------------------------------------

    private static RenderType glow(ResourceLocation texture) {
        return BombRenderTypes.glow(texture);
    }

    private static RenderType smoke(ResourceLocation texture) {
        return BombRenderTypes.smoke(texture);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || SHIPS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        Camera camera = event.getCamera();
        float far = FxDraw.farPlane(event.getProjectionMatrix());
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        DRAW.begin(buffers, event.getPoseStack().last().pose(), camera, far);
        Vec3 cam = camera.getPosition();
        List<Ship> order = new ArrayList<>(SHIPS.values());
        order.sort((a, b) -> Double.compare(b.hoverPos().distanceToSqr(cam), a.hoverPos().distanceToSqr(cam)));
        for (Ship s : order) {
            float t = s.clock.render(pt);
            if (t < 0.0f || t > MothershipTimeline.END) continue;
            draw(mc, event.getPoseStack(), buffers, s, t, far);
        }
        DRAW.end();
    }

    private static void draw(Minecraft mc, PoseStack pose, MultiBufferSource.BufferSource buffers, Ship s, float t, float far) {
        float w = s.width();
        Vec3 pos = s.position(t);
        float size = MothershipTimeline.emergeScale(t);
        float coreOpen = MothershipTimeline.coreOpen(t), charge = MothershipTimeline.charge(t);
        Vec3 core = s.core(t);
        boolean coreOn = coreOpen > 0.0f || charge > 0.0f;
        boolean beamOn = MothershipTimeline.beamOn(t) || t < MothershipTimeline.BEAM_END + 6 && t >= MothershipTimeline.CHARGE_END;
        float open = MothershipTimeline.portalOpen(t);
        boolean portalOn = open > 0.0f || t > MothershipTimeline.ENTER_END && t < MothershipTimeline.CLOSE_END + 10;
        // ONE far-plane pull for the hull and everything drawn on it (core, rings, beam, portal): their depth order holds
        float scale = groupPull(s, pos, w, size, core, coreOn, beamOn, portalOn);
        DRAW.fix(scale);
        boolean portalDrawn = false;

        // 1. the ship
        if (size > 0.0f) {
            BBModel model = MothershipModel.model();
            if (model != null) {
                // depth written: the portal drawn after it hides what is still inside, and the hull below it hides the portal
                ship(mc, pose, buffers, s, model, pos, t, scale, far, w * size);
            } else if (portalOn) {
                // the fallback writes no depth: painter's order around the portal plane (far side, portal, near side),
                // so the part still inside is hidden and the part already out is drawn over the vortex
                boolean camBelow = DRAW.camera().y < s.portal.y;
                fallbackShip(pos, t, w * size, s.portal.y, camBelow ? 1 : -1);
                portal(s, t, open, w);
                portalDrawn = true;
                fallbackShip(pos, t, w * size, s.portal.y, camBelow ? -1 : 1);
            } else {
                fallbackShip(pos, t, w * size, 0.0, 0);
            }
        }
        // 2. core and charge rings (under the hull: the flat glow a little below the core point)
        if (coreOpen > 0.0f) {
            ResourceLocation glowTex = FxTextures.or(FxTextures.ALIEN_GLOW, FxTextures.BOMB_GLOW);
            float pulse = 1.0f + 0.12f * Mth.sin(t * (0.4f + 0.8f * charge));
            DRAW.flat(glow(glowTex), core.add(0.0, -0.2, 0.0), w * 0.22f * coreOpen, t * 0.01f, 0.35f, 1.0f, 0.5f, 0.55f * coreOpen);
            DRAW.sprite(glow(glowTex), core, w * (0.04f + 0.05f * coreOpen + 0.09f * charge) * pulse, t * 0.03f,
                    0.6f, 1.0f, 0.7f, Math.min(1.0f, 0.6f * coreOpen + 0.4f * charge));
            DRAW.sprite(glow(FxTextures.BOMB_GLOW), core, w * 0.03f * pulse * (1.0f + charge), 0.0f, 1.0f, 1.0f, 1.0f, coreOpen);
        }
        if (charge > 0.0f) rings(s, core, t, charge, w);
        // 3. beam
        if (beamOn) beam(s, core, t);
        // 4. portal
        if (portalOn && !portalDrawn) portal(s, t, open, w);
        DRAW.unfix();
    }

    /**
     * The far-plane pull of the whole ship group: from its farthest drawn point (hull, core and rings, beam end, portal
     * planes and rim). The portal's big soft glow sprites are left out (a quad past the limit is then pulled alone: an
     * additive glow, its depth hardly matters).
     */
    private static float groupPull(Ship s, Vec3 pos, float w, float size, Vec3 core, boolean coreOn, boolean beamOn, boolean portalOn) {
        Vec3 cam = DRAW.camera();
        double farthest = 0.0;
        if (size > 0.0f) farthest = pos.distanceTo(cam) + w * size * 0.75; // box corners of a w x 0.35w x w model
        // core glow (flat w*0.22, sprites up to w*0.2) and the rings (centres down to 15 below, radius up to 0.29w + 3)
        if (coreOn) farthest = Math.max(farthest, core.distanceTo(cam) + w * 0.36 + 18.0);
        // the beam's lower end: ground glow (flat r*6, sprite r*4.5), corners included
        if (beamOn) farthest = Math.max(farthest, s.target.distanceTo(cam) + beamRadius(s) * 8.6 + MothershipTimeline.sweep(s.radius) + 2.0);
        // portal planes (up to 1.125 R x 1.05 R, corners included) and rims
        if (portalOn) farthest = Math.max(farthest, s.portal.distanceTo(cam) + MothershipTimeline.portalRadius(w) * 1.6 + 1.0);
        return DRAW.pull(farthest);
    }

    /** The bbmodel, scaled and placed (far-plane pull applied), with relaxed fog so a far ship stays visible. */
    private static void ship(Minecraft mc, PoseStack pose, MultiBufferSource.BufferSource buffers, Ship s, BBModel model,
                             Vec3 pos, float t, float scale, float far, float width) {
        Vec3 cam = DRAW.camera();
        BlockPos at = BlockPos.containing(pos);
        int light = mc.level == null || pos.y >= mc.level.getMaxBuildHeight() || pos.y < mc.level.getMinBuildHeight()
                ? LightTexture.pack(0, 15) : LevelRenderer.getLightColor(mc.level, at);
        float glide = t > MothershipTimeline.EMERGE_END && t < MothershipTimeline.GLIDE_END
                ? Mth.sin((t - MothershipTimeline.EMERGE_END) / (MothershipTimeline.GLIDE_END - MothershipTimeline.EMERGE_END) * Mth.PI) : 0.0f;
        float fogStart = RenderSystem.getShaderFogStart(), fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(Math.max(fogStart, far * 0.7f));
        RenderSystem.setShaderFogEnd(Math.max(fogEnd, far * 1.6f));
        pose.pushPose();
        pose.translate((pos.x - cam.x) * scale, (pos.y - cam.y) * scale, (pos.z - cam.z) * scale);
        pose.scale(scale, scale, scale);
        pose.mulPose(Axis.YP.rotation(s.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees(4.0f * glide)); // nose a little down while gliding
        pose.mulPose(Axis.ZP.rotationDegrees(1.2f * Mth.sin(t * 0.05f)));
        MothershipModel.renderWorld(model, pose, buffers, light, width, t, pos.distanceTo(cam) < 256.0);
        buffers.endLastBatch(); // drawn now, with the relaxed fog
        pose.popPose();
        RenderSystem.setShaderFogStart(fogStart);
        RenderSystem.setShaderFogEnd(fogEnd);
    }

    /**
     * No model: a dark lens-shaped saucer of stacked discs with blinking rim lights. {@code side}: 0 = every part, 1 =
     * only the parts at or above {@code splitY}, -1 = only those below it (painter's order around the portal plane).
     */
    private static void fallbackShip(Vec3 pos, float t, float w, double splitY, int side) {
        RenderType disc = smoke(FxTextures.BOMB_DISC);
        double[] dy = {-w * 0.06, 0.0, w * 0.05, w * 0.1};
        float[] half = {w * 0.36f, w * 0.5f, w * 0.4f, w * 0.2f};
        float[][] rgb = {{0.16f, 0.17f, 0.2f}, {0.22f, 0.24f, 0.28f}, {0.3f, 0.32f, 0.36f}, {0.35f, 0.38f, 0.42f}};
        for (int i = 0; i < dy.length; i++) {
            if (!keep(pos.y + dy[i], splitY, side)) continue;
            DRAW.flat(disc, pos.add(0.0, dy[i], 0.0), half[i], 0.0f, rgb[i][0], rgb[i][1], rgb[i][2], 1.0f);
        }
        RenderType light = glow(FxTextures.BOMB_GLOW);
        if (keep(pos.y + w * 0.13, splitY, side)) DRAW.sprite(light, pos.add(0.0, w * 0.13, 0.0), w * 0.12f, 0.0f, 0.4f, 1.0f, 0.6f, 0.5f);
        if (!keep(pos.y, splitY, side)) return;
        for (int i = 0; i < 24; i++) {
            float a = Mth.TWO_PI * i / 24 + t * 0.01f;
            float on = 0.5f + 0.5f * Mth.sin(t * 0.25f + i * 0.9f);
            Vec3 p = pos.add(Mth.cos(a) * w * 0.49, 0.0, Mth.sin(a) * w * 0.49);
            boolean green = (i & 1) == 0;
            DRAW.sprite(light, p, w * 0.025f, 0.0f, green ? 0.3f : 0.8f, green ? 1.0f : 0.35f, green ? 0.5f : 1.0f, 0.4f + 0.6f * on);
        }
    }

    private static boolean keep(double y, double splitY, int side) {
        return side == 0 || (side > 0) == (y >= splitY);
    }

    /** Light rings turning under the core, tighter and faster as it charges, with beads running round them. */
    private static void rings(Ship s, Vec3 core, float t, float charge, float w) {
        RenderType band = glow(FxTextures.BOMB_RING);
        RenderType bead = glow(FxTextures.BOMB_GLOW);
        float fade = MothershipTimeline.beamOn(t) ? 0.6f : 1.0f;
        for (int i = 0; i < 4; i++) {
            float dir = (i & 1) == 0 ? 1.0f : -1.0f;
            float spin = dir * t * (0.03f + 0.22f * charge * charge);
            float r = w * (0.1f + 0.06f * i) * (1.0f - 0.35f * charge) + 2.0f;
            Vec3 c = core.add(0.0, -1.5 - i * (2.0 + 2.5 * charge), 0.0);
            float green = 0.7f + 0.3f * Mth.sin(t * 0.2f + i);
            DRAW.flatRing(band, c, r * 0.86f, r, 56, 6.0f, spin, 0.3f, 1.0f, 0.45f + 0.3f * green * 0.5f, Math.min(1.0f, charge * 1.4f) * fade);
            int beads = 6;
            for (int k = 0; k < beads; k++) {
                float a = spin * 3.0f + Mth.TWO_PI * k / beads;
                DRAW.sprite(bead, c.add(Mth.cos(a) * r * 0.93, 0.0, Mth.sin(a) * r * 0.93), 0.9f + w * 0.006f, 0.0f,
                        0.7f, 1.0f, 0.8f, charge * fade);
            }
        }
    }

    /** The green beam from the core to the target: three ribbons, rings running down it, the glow where it lands. */
    private static void beam(Ship s, Vec3 core, float t) {
        float reach = MothershipTimeline.beamReach(t);
        float off = t >= MothershipTimeline.BEAM_END ? 1.0f - Mth.clamp((t - MothershipTimeline.BEAM_END) / 6.0f, 0.0f, 1.0f) : 1.0f;
        if (reach <= 0.0f || off <= 0.0f) return;
        float r = beamRadius(s);
        Vec3 hit = s.hit(t);
        Vec3 end = core.lerp(hit, reach);
        float len = (float) core.distanceTo(end);
        boolean real = FxTextures.has(FxTextures.ALIEN_BEAM);
        RenderType ribbon = glow(real ? FxTextures.ALIEN_BEAM : FxTextures.BEAM);
        float flicker = 0.9f + 0.1f * Mth.sin(t * 3.7f);
        float vRep = Math.max(1.0f, len / 12.0f);
        DRAW.ribbon(ribbon, core, end, r * 2.6f * flicker, vRep * 0.5f, -t * 0.25f, 0.2f, 0.9f, 0.35f, 0.28f * off);
        DRAW.ribbon(ribbon, core, end, r * 1.1f, vRep, -t * 0.5f, 0.35f, 1.0f, 0.5f, 0.75f * off);
        DRAW.ribbon(ribbon, core, end, r * 0.4f * flicker, vRep, -t * 0.9f, 0.9f, 1.0f, 0.92f, off);
        RenderType band = glow(FxTextures.BOMB_RING);
        int rings = Math.max(2, (int) (len / 10.0f));
        for (int i = 0; i < rings; i++) {
            float p = Mth.frac(t * 0.06f + i / (float) rings);
            Vec3 c = core.lerp(end, p);
            float rr = r * (1.5f + 0.4f * Mth.sin(t * 0.5f + i));
            DRAW.flatRing(band, c, rr * 0.75f, rr, 32, 4.0f, t * 0.1f, 0.4f, 1.0f, 0.55f, 0.6f * off * Mth.sin(p * Mth.PI));
        }
        if (reach >= 1.0f) {
            RenderType g = glow(FxTextures.BOMB_GLOW);
            float pulse = 1.0f + 0.15f * Mth.sin(t * 1.9f);
            DRAW.sprite(g, hit.add(0.0, 1.0, 0.0), r * 4.5f * pulse, 0.0f, 0.5f, 1.0f, 0.6f, 0.8f * off);
            DRAW.flat(g, hit.add(0.0, 0.4, 0.0), r * 6.0f, 0.0f, 0.35f, 1.0f, 0.45f, 0.6f * off);
            DRAW.sprite(g, core, r * 3.0f * pulse, 0.0f, 0.8f, 1.0f, 0.85f, 0.8f * off);
        }
    }

    /** The portal disc (facing down), tearing open: a slit first, then wide; spinning vortex, purple / green rim. */
    private static void portal(Ship s, float t, float open, float w) {
        float R = MothershipTimeline.portalRadius(w);
        float sx = R * backOut(Mth.clamp(open * 1.6f, 0.0f, 1.0f));
        float sy = R * MothershipTimeline.smooth(open * 1.6f - 0.6f);
        float yaw = s.yaw();
        Vector3f ax = new Vector3f(Mth.cos(yaw), 0.0f, -Mth.sin(yaw)); // across the heading
        Vector3f ay = new Vector3f(Mth.sin(yaw), 0.0f, Mth.cos(yaw));  // along it
        Vec3 c = s.portal;
        if (sx > 0.05f && sy > 0.05f) {
            ResourceLocation vortexTex = FxTextures.or(FxTextures.PORTAL_VORTEX, FxTextures.BOMB_SWIRL);
            // an opaque dark disc first: the part of the ship still inside (above the disc) stays hidden
            DRAW.plane(smoke(FxTextures.BOMB_DISC), c, ax, ay, sx * 0.98f, sy * 0.98f, 0.0f, 0.05f, 0.01f, 0.08f, 0.98f);
            DRAW.plane(smoke(vortexTex), c.add(0.0, -0.1, 0.0), ax, ay, sx, sy, t * 0.05f, 0.07f, 0.02f, 0.11f, 0.97f);
            DRAW.plane(smoke(FxTextures.BOMB_DISC), c, ax, ay, sx * 0.55f, sy * 0.55f, 0.0f, 0.0f, 0.0f, 0.0f, 0.9f);
            DRAW.plane(glow(vortexTex), c.add(0.0, -0.2, 0.0), ax, ay, sx * 1.05f, sy * 1.05f, -t * 0.07f, 0.55f, 0.2f, 1.0f, 0.5f);
            DRAW.plane(glow(vortexTex), c.add(0.0, -0.4, 0.0), ax, ay, sx * 0.85f, sy * 0.85f, t * 0.11f, 0.25f, 1.0f, 0.45f, 0.32f);
            // rim (an ellipse while it tears open), pulsing purple / green
            float pulse = 0.5f + 0.5f * Mth.sin(t * 0.3f);
            Vector3f ex = new Vector3f(ax).mul(sx / R), ey = new Vector3f(ay).mul(sy / R);
            RenderType band = glow(FxTextures.BOMB_RING);
            float jitter = 0.02f * R * Mth.sin(t * 1.7f);
            DRAW.annulus(band, c.add(0.0, -0.6, 0.0), ex, ey, R * 0.9f + jitter, R * 1.08f + jitter, 72, 0.0f, Mth.TWO_PI, 8.0f, t * 0.04f,
                    0.75f, 0.3f, 1.0f, 0.85f * (0.6f + 0.4f * pulse));
            DRAW.annulus(band, c.add(0.0, -0.8, 0.0), ex, ey, R * 1.02f - jitter, R * 1.16f - jitter, 72, 0.0f, Mth.TWO_PI, 8.0f, -t * 0.05f,
                    0.3f, 1.0f, 0.5f, 0.6f * (1.0f - 0.5f * pulse));
            DRAW.sprite(glow(FxTextures.BOMB_GLOW), c, R * 1.7f, 0.0f, 0.5f, 0.25f, 0.9f, 0.22f * open);
        }
        // closing flash
        float since = t - MothershipTimeline.CLOSE_END;
        if (since > -3.0f && since < 10.0f) {
            float f = since < 0.0f ? (since + 3.0f) / 3.0f : (float) Math.exp(-since / 3.0);
            DRAW.sprite(glow(FxTextures.BOMB_GLOW), c, R * (0.4f + 0.8f * Math.max(0.0f, since) / 10.0f), 0.0f, 0.85f, 0.7f, 1.0f, f);
        }
    }

    // ---- camera rumble while the beam burns --------------------------------------------------------

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (SHIPS.isEmpty() || !SkyClientConfig.screenShake()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = (float) event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        float amp = 0.0f;
        for (Ship s : SHIPS.values()) {
            float t = s.clock.render(pt);
            if (!MothershipTimeline.beamOn(t)) continue;
            double dist = cam.distanceTo(s.target);
            double range = Math.max(64.0, s.radius * 5.0);
            if (dist < range) amp += 0.5f * (float) (1.0 - dist / range);
        }
        amp = Math.min(amp, 1.0f) * mc.options.screenEffectScale().get().floatValue();
        if (amp < 0.002f) return;
        float w = (mc.player != null ? mc.player.tickCount : 0) + pt;
        event.setYaw(event.getYaw() + amp * 0.7f * Mth.sin(w * 2.9f));
        event.setPitch(event.getPitch() + amp * 0.5f * Mth.sin(w * 3.7f + 0.7f));
    }

    static float backOut(float x) {
        float c1 = 1.4f, c3 = c1 + 1.0f;
        float u = x - 1.0f;
        return 1.0f + c3 * u * u * u + c1 * u * u;
    }

    /** The ship with this key, or null. */
    static Ship get(int key) {
        return SHIPS.get(key);
    }

    private MothershipVisuals() {}
}
