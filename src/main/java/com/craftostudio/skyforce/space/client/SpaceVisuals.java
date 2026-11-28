package com.craftostudio.skyforce.space.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.bombs.client.BombRenderTypes;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.craftostudio.skyforce.space.SpaceBlast;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Client side of {@link SpaceVisualMessage}: hands each message to the handler registered for its kind (modules call
 * {@link #register} from their client setup, e.g. in FMLClientSetupEvent), and draws the shared {@link SpaceVisualMessage#BLAST}
 * visual of {@link SpaceBlast}: a flash, a ground shock ring, a lingering glow and a camera shake (client config
 * screenShake, accessibility slider "Screen Effects").
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class SpaceVisuals {
    /** Receives the far visual messages of one kind, on the client thread. */
    @FunctionalInterface
    public interface Handler {
        void receive(SpaceVisualMessage message);
    }

    private static final Handler[] HANDLERS = new Handler[SpaceVisualMessage.MAX_KIND + 1];

    static {
        HANDLERS[SpaceVisualMessage.BLAST] = SpaceVisuals::receiveBlast;
    }

    /** Registers the client handler of a visual kind (one per kind; the BLAST kind is taken). */
    public static synchronized void register(int kind, Handler handler) {
        if (kind <= SpaceVisualMessage.BLAST || kind > SpaceVisualMessage.MAX_KIND) {
            throw new IllegalArgumentException("Space visual kind " + kind + " is reserved or out of range");
        }
        HANDLERS[kind] = handler;
    }

    /** Called by {@link SpaceVisualMessage#receive} on the client. */
    public static void receive(SpaceVisualMessage message) {
        Handler handler = HANDLERS[message.kind()];
        if (message.has(SpaceVisualMessage.FLAG_CINEMATIC)) {
            com.craftostudio.skyforce.SkyForce.LOGGER.info("Space cinematic requested: kind {} age {}", message.kind(), message.age());
        }
        if (handler != null) handler.receive(message);
    }

    // ---- shared blast visual -----------------------------------------------------------------------

    private static final class Blast {
        Vec3 pos = Vec3.ZERO;
        float radius;
        int power, style;
        long start;
        float duration;
    }

    private static final Map<Integer, Blast> BLASTS = new HashMap<>();
    private static final int MAX_BLASTS = 64;
    /** Shock front speed (blocks per tick) for the shake delay. */
    private static final float SHOCK_SPEED = 12.0f;
    private static ClientLevel lastLevel;

    private static void receiveBlast(SpaceVisualMessage message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || message.has(SpaceVisualMessage.FLAG_END)) {
            BLASTS.remove(message.key());
            return;
        }
        if (BLASTS.size() >= MAX_BLASTS && !BLASTS.containsKey(message.key())) return;
        Blast b = BLASTS.computeIfAbsent(message.key(), k -> new Blast());
        b.pos = message.position();
        b.radius = Mth.clamp(message.radius(), 1.0f, SpaceBlast.MAX_RADIUS);
        b.power = message.power();
        b.style = message.data();
        b.start = mc.level.getGameTime() - Math.max(0, message.age());
        b.duration = 40.0f + b.radius * 1.5f;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            BLASTS.clear();
            lastLevel = mc.level;
            return;
        }
        long now = mc.level.getGameTime();
        for (Iterator<Blast> it = BLASTS.values().iterator(); it.hasNext(); ) {
            Blast b = it.next();
            if (now - b.start > b.duration + 2 || now < b.start - 40) it.remove();
        }
    }

    /** RGB of a style: core, then rim. */
    private static float[] colour(int style) {
        return switch (style) {
            case SpaceBlast.STYLE_PLASMA -> new float[]{0.55f, 0.8f, 1.0f};
            case SpaceBlast.STYLE_ALIEN -> new float[]{0.45f, 1.0f, 0.4f};
            case SpaceBlast.STYLE_VOID -> new float[]{0.7f, 0.4f, 1.0f};
            case SpaceBlast.STYLE_ROCK -> new float[]{1.0f, 0.65f, 0.35f};
            default -> new float[]{1.0f, 0.62f, 0.25f};
        };
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BLASTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        Vector3f left = new Vector3f(camera.getLeftVector()), up = new Vector3f(camera.getUpVector());
        // The level pose stack already holds the camera rotation at this stage: draw camera-relative positions with it.
        Matrix4f pose = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType glow = BombRenderTypes.glow(BombRenderTypes.GLOW);
        RenderType ring = BombRenderTypes.glow(BombRenderTypes.RING);
        long now = mc.level.getGameTime();
        float pt = event.getPartialTick();

        VertexConsumer vc = buffers.getBuffer(glow);
        for (Blast b : BLASTS.values()) {
            float t = now - b.start + pt;
            if (t < 0.0f || t > b.duration) continue;
            float[] c = colour(b.style);
            float x = (float) (b.pos.x - cam.x), y = (float) (b.pos.y - cam.y), z = (float) (b.pos.z - cam.z);
            // flash: a white-hot billboard that swells in 4 ticks and fades by tick 14
            float flash = (1.0f - smooth(2.0f, 14.0f, t)) * smooth(0.0f, 1.5f, t + 1.0f);
            if (flash > 0.01f) {
                float s = b.radius * (0.6f + 1.2f * ease(t, 4.0f));
                billboard(vc, pose, x, y + b.radius * 0.3f, z, s, left, up, 1.0f, 0.97f, 0.9f, flash);
                billboard(vc, pose, x, y + b.radius * 0.3f, z, s * 1.8f, left, up, c[0], c[1], c[2], flash * 0.6f);
            }
            // lingering glow over the crater
            float linger = smooth(0.0f, 6.0f, t) * (1.0f - smooth(b.duration * 0.4f, b.duration, t));
            if (linger > 0.01f) {
                billboard(vc, pose, x, y + b.radius * 0.2f, z, b.radius * 1.4f, left, up, c[0], c[1], c[2], linger * 0.35f);
            }
        }
        buffers.endBatch(glow);

        vc = buffers.getBuffer(ring);
        for (Blast b : BLASTS.values()) {
            float t = now - b.start + pt;
            if (t < 0.0f || t > b.duration) continue;
            float[] c = colour(b.style);
            float x = (float) (b.pos.x - cam.x), y = (float) (b.pos.y - cam.y) + 0.4f, z = (float) (b.pos.z - cam.z);
            // ground shock rings: one per power level, staggered, out to ~2.2 x radius
            for (int i = 0; i < Math.max(1, b.power); i++) {
                float ti = t - i * 3.0f;
                if (ti <= 0.0f) continue;
                float span = 26.0f + b.radius * 0.3f;
                float p = Mth.clamp(ti / span, 0.0f, 1.0f);
                float r = b.radius * (0.3f + 2.2f * (1.0f - (1.0f - p) * (1.0f - p)));
                float a = (1.0f - p) * (1.0f - p) * (i == 0 ? 0.9f : 0.55f);
                if (a > 0.01f) flat(vc, pose, x, y + i * 0.15f, z, r, c[0], c[1], c[2], a);
            }
        }
        buffers.endBatch(ring);
    }

    private static void billboard(VertexConsumer vc, Matrix4f pose, float x, float y, float z, float size,
                                  Vector3f left, Vector3f up, float r, float g, float b, float a) {
        float lx = left.x * size, ly = left.y * size, lz = left.z * size;
        float ux = up.x * size, uy = up.y * size, uz = up.z * size;
        vertex(vc, pose, x + lx + ux, y + ly + uy, z + lz + uz, r, g, b, a, 0.0f, 0.0f);
        vertex(vc, pose, x + lx - ux, y + ly - uy, z + lz - uz, r, g, b, a, 0.0f, 1.0f);
        vertex(vc, pose, x - lx - ux, y - ly - uy, z - lz - uz, r, g, b, a, 1.0f, 1.0f);
        vertex(vc, pose, x - lx + ux, y - ly + uy, z - lz + uz, r, g, b, a, 1.0f, 0.0f);
    }

    /** A horizontal quad of half-size {@code size} (the ring texture draws the annulus). */
    private static void flat(VertexConsumer vc, Matrix4f pose, float x, float y, float z, float size,
                             float r, float g, float b, float a) {
        vertex(vc, pose, x - size, y, z - size, r, g, b, a, 0.0f, 0.0f);
        vertex(vc, pose, x - size, y, z + size, r, g, b, a, 0.0f, 1.0f);
        vertex(vc, pose, x + size, y, z + size, r, g, b, a, 1.0f, 1.0f);
        vertex(vc, pose, x + size, y, z - size, r, g, b, a, 1.0f, 0.0f);
    }

    private static void vertex(VertexConsumer vc, Matrix4f pose, float x, float y, float z,
                               float r, float g, float b, float a, float u, float v) {
        vc.vertex(pose, x, y, z).color(r, g, b, Mth.clamp(a, 0.0f, 1.0f)).uv(u, v).endVertex();
    }

    // ---- camera shake --------------------------------------------------------------------------

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (BLASTS.isEmpty() || !SkyClientConfig.screenShake()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = (float) event.getPartialTick();
        long now = mc.level.getGameTime();
        Vec3 cam = event.getCamera().getPosition();
        float amp = 0.0f;
        for (Blast b : BLASTS.values()) {
            double dist = cam.distanceTo(b.pos);
            double range = Math.max(48.0, b.radius * 8.0);
            if (dist > range) continue;
            float t = now - b.start + pt - (float) (dist / SHOCK_SPEED); // the shock reaches the camera later
            if (t < 0.0f) continue;
            float strength = Math.min(2.5f, 0.4f + b.radius / 16.0f) * (float) (1.0 - dist / range);
            amp += strength * (float) Math.exp(-t / 12.0);
        }
        amp = Math.min(amp, 2.5f) * mc.options.screenEffectScale().get().floatValue();
        if (amp < 0.002f) return;
        float t = (mc.player != null ? mc.player.tickCount : 0) + pt;
        event.setYaw(event.getYaw() + amp * 1.5f * wobble(t, 0.4f));
        event.setPitch(event.getPitch() + amp * 1.2f * wobble(t, 2.1f));
        event.setRoll(event.getRoll() + amp * 0.9f * wobble(t, 3.7f));
    }

    private static float wobble(float t, float seed) {
        return 0.5f * Mth.sin(t * 2.1f + seed) + 0.3f * Mth.sin(t * 3.9f + seed * 2.3f) + 0.2f * Mth.sin(t * 7.1f + seed * 0.7f);
    }

    private static float smooth(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static float ease(float t, float ticks) {
        float x = Mth.clamp(t / ticks, 0.0f, 1.0f);
        return 1.0f - (1.0f - x) * (1.0f - x);
    }

    private SpaceVisuals() {}
}
