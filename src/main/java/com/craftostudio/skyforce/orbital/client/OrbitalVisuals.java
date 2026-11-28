package com.craftostudio.skyforce.orbital.client;

import com.craftostudio.skyforce.orbital.OrbitalStrikeEntity;
import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.orbital.OrbitalTimeline;
import com.craftostudio.skyforce.orbital.OrbitalVisualMessage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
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
 * Every orbital strike this client knows of, from {@link OrbitalVisualMessage} (sent to all players within 512 blocks):
 * drawn, animated and given particles here, so the strike shows at any distance, even where its entity is not tracked.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class OrbitalVisuals {
    private static final Map<Integer, OrbitalVisual> VISUALS = new HashMap<>();
    private static final Collection<OrbitalVisual> VIEW = Collections.unmodifiableCollection(VISUALS.values());
    private static final OrbitalEffectRenderer RENDERER = new OrbitalEffectRenderer();
    /** Far strikes get fewer particles (they are a few pixels wide there). */
    private static final double FAR_PARTICLES = 192.0;
    @Nullable private static ClientLevel lastLevel;

    public static Collection<OrbitalVisual> all() {
        return VIEW;
    }

    /** Main thread (IA's network handler enqueues it). */
    public static void receive(int id, double x, double y, double z, float radius, int power, int age, int flags) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (mc.level != lastLevel) {
            VISUALS.clear();
            lastLevel = mc.level;
        }
        if ((flags & OrbitalVisualMessage.END) != 0) {
            VISUALS.remove(id);
            return;
        }
        OrbitalTimeline timeline = OrbitalTimeline.of(power);
        // Network input: keep the age inside the timeline so the particle catch-up loop stays bounded (no int overflow).
        if (age >= timeline.fadeEnd) {
            VISUALS.remove(id);
            return;
        }
        age = Math.max(0, age);
        OrbitalVisual v = VISUALS.get(id);
        boolean fresh = v == null;
        if (fresh) {
            v = new OrbitalVisual(id);
            VISUALS.put(id, v);
        }
        v.sync(age); // the local clock follows the server pace (no rewind when the server TPS drops)
        v.x = x;
        v.y = y;
        v.z = z;
        v.radius = Math.max(1f, Math.min((float) OrbitalStrikeEntity.MAX_RADIUS, radius)); // V5: explosionScale can pass 64
        v.timeline = timeline;
        if (fresh && (flags & OrbitalVisualMessage.SHOOTER) != 0 && age <= 4) OrbitalCinematic.start(v);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            VISUALS.clear();
            lastLevel = mc.level;
            return;
        }
        if (mc.isPaused() || VISUALS.isEmpty()) return;
        float density = switch (mc.options.particles().get()) {
            case ALL -> 1f;
            case DECREASED -> 0.45f;
            default -> 0.15f;
        };
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (Iterator<OrbitalVisual> it = VISUALS.values().iterator(); it.hasNext(); ) {
            OrbitalVisual v = it.next();
            if (++v.sinceSync > OrbitalVisual.DROP_AFTER) {
                it.remove();
                continue;
            }
            if (v.frozen()) continue;
            boolean far = cam.distanceToSqr(v.x, v.y, v.z) > FAR_PARTICLES * FAR_PARTICLES;
            // Each whole age once: a slow clock (low server TPS) repeats none, a catching-up one skips none (one-shot bursts).
            int now = v.age();
            for (int a = Math.max(v.particleAge + 1, now - 2); a <= now; a++) {
                OrbitalParticles.tick(mc.level, v, a, far ? density * 0.35f : density);
            }
            v.particleAge = Math.max(v.particleAge, now);
            v.advance();
            if (v.finished()) it.remove();
        }
    }

    /** After the weather: glowing energy over everything (the render types write to the weather target under Fabulous). */
    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || VISUALS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = event.getCamera().getPosition();
        // At AFTER_WEATHER vanilla has already multiplied the camera rotation into RenderSystem's model-view matrix
        // (pushed for the clouds, still applied here); the event's pose holds it too. Using it would rotate twice and
        // throw every vertex off screen, so build from identity: camera-relative translation only, like renderSnowAndRain.
        PoseStack pose = new PoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float partialTick = event.getPartialTick();
        for (OrbitalVisual v : VISUALS.values()) {
            pose.pushPose();
            pose.translate(v.x - cam.x, v.y - cam.y, v.z - cam.z);
            RENDERER.render(v, partialTick, pose, buffers, cam, event.getCamera().rotation());
            pose.popPose();
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        VISUALS.clear();
        lastLevel = null;
    }

    private OrbitalVisuals() {}
}
