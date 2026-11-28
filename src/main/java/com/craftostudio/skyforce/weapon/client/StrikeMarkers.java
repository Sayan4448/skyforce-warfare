package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.weapon.MissileStrikes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Client: the strike remote's red laser markers. A beam from the caller's hand to the target while the strike is
 * pending, a pulsing ring the size of the impact area, a column of red light over the target, red sparks, and for the
 * caller a countdown under the crosshair.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StrikeMarkers {
    private static final DustParticleOptions RED_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.08f, 0.05f), 1.6f);
    private static final int RING_SEGMENTS = 40;

    private static final class Marker {
        final Vec3 target;
        final int callerId;
        final float radius;
        final int total;
        int age;

        Marker(Vec3 target, int callerId, int total, float radius) {
            this.target = target;
            this.callerId = callerId;
            this.total = total;
            this.radius = radius;
        }

        /** Ticks until the first missile leaves (negative once the salvo started). */
        int untilSalvo() {
            return MissileStrikes.DELAY - age;
        }
    }

    private static final List<Marker> MARKERS = new ArrayList<>();

    /** From a {@link com.craftostudio.skyforce.weapon.StrikeMarkerMessage} (values from the server, still bounded). */
    public static void add(Vec3 target, int callerId, int ticks, float radius) {
        if (!Double.isFinite(target.x) || !Double.isFinite(target.y) || !Double.isFinite(target.z)) return;
        if (MARKERS.size() >= 32) MARKERS.remove(0);
        MARKERS.add(new Marker(target, callerId, Mth.clamp(ticks, 1, 400), Mth.clamp(radius, 1.0f, 32.0f)));
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || MARKERS.isEmpty() || mc.isPaused()) return;
        if (mc.level == null) {
            MARKERS.clear();
            return;
        }
        MARKERS.removeIf(m -> ++m.age > m.total);
        for (Marker m : MARKERS) {
            if (m.untilSalvo() < -10) continue;
            Vec3 t = m.target;
            mc.level.addParticle(RED_DUST, true, t.x, t.y + 0.1, t.z, 0.0, 0.0, 0.0);
            double a = mc.level.random.nextDouble() * Math.PI * 2.0;
            mc.level.addParticle(RED_DUST, true, t.x + Math.cos(a) * m.radius, t.y + 0.2, t.z + Math.sin(a) * m.radius, 0.0, 0.02, 0.0);
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || MARKERS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float pt = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f m4 = pose.last().pose();
        Matrix3f m3 = pose.last().normal();
        float time = mc.level.getGameTime() + pt;
        for (Marker m : MARKERS) {
            float fade = m.untilSalvo() > 0 ? 1.0f : Math.max(0.0f, 1.0f + m.untilSalvo() / 20.0f);
            if (fade <= 0.0f) continue;
            float pulse = 0.6f + 0.4f * Mth.sin(time * 0.6f);
            int alpha = (int) (255 * fade * pulse);
            Vec3 t = m.target.subtract(cam);
            // laser from the caller's hand while the strike is pending
            Entity caller = mc.level.getEntity(m.callerId);
            if (caller != null && m.untilSalvo() > 0) {
                Vec3 eye = caller.getEyePosition(pt);
                Vec3 look = caller.getViewVector(pt);
                Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
                right = right.lengthSqr() < 1.0e-6 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
                Vec3 hand = eye.add(right.scale(0.35)).add(0.0, -0.3, 0.0).add(look.scale(0.4));
                if (caller instanceof Player p && p == mc.player && mc.options.getCameraType().isFirstPerson()) {
                    hand = eye.add(right.scale(0.3)).add(0.0, -0.25, 0.0).add(look.scale(0.6));
                }
                line(lines, m4, m3, hand.subtract(cam), t, 255, 30, 20, alpha);
            }
            // column of light and the impact ring
            line(lines, m4, m3, t, t.add(0.0, 24.0, 0.0), 255, 40, 30, alpha);
            float r = m.radius * (m.untilSalvo() > 0 ? 1.0f : 1.0f + 0.15f * pulse);
            ring(lines, m4, m3, t, r, alpha);
            ring(lines, m4, m3, t, r * (0.25f + 0.75f * ((time * 0.05f) % 1.0f)), alpha / 2);
            line(lines, m4, m3, t.add(-1.5, 0.05, 0.0), t.add(1.5, 0.05, 0.0), 255, 60, 40, alpha);
            line(lines, m4, m3, t.add(0.0, 0.05, -1.5), t.add(0.0, 0.05, 1.5), 255, 60, 40, alpha);
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void ring(VertexConsumer vc, Matrix4f m4, Matrix3f m3, Vec3 center, float radius, int alpha) {
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = i * Math.PI * 2.0 / RING_SEGMENTS, a1 = (i + 1) * Math.PI * 2.0 / RING_SEGMENTS;
            line(vc, m4, m3, center.add(Math.cos(a0) * radius, 0.1, Math.sin(a0) * radius),
                    center.add(Math.cos(a1) * radius, 0.1, Math.sin(a1) * radius), 255, 30, 20, alpha);
        }
    }

    private static void line(VertexConsumer vc, Matrix4f m4, Matrix3f m3, Vec3 a, Vec3 b, int r, int g, int bl, int alpha) {
        Vec3 n = b.subtract(a);
        double len = n.length();
        if (len < 1.0e-6) return;
        n = n.scale(1.0 / len);
        vc.vertex(m4, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, alpha).normal(m3, (float) n.x, (float) n.y, (float) n.z).endVertex();
        vc.vertex(m4, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, alpha).normal(m3, (float) n.x, (float) n.y, (float) n.z).endVertex();
    }

    /** Countdown for the caller's own strikes, under the crosshair. */
    public static void renderHud(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || MARKERS.isEmpty()) return;
        int y = height / 2 + 18;
        for (Marker m : MARKERS) {
            if (m.callerId != mc.player.getId()) continue;
            int until = m.untilSalvo();
            if (until > 0) {
                g.drawCenteredString(mc.font, WeaponHud.text("hud.skyforce.strike.countdown", "MISSILES IN %s s",
                        String.format("%.1f", until / 20.0f)), width / 2, y, 0xFFFF4040);
            } else if (until > -25) {
                g.drawCenteredString(mc.font, WeaponHud.text("hud.skyforce.strike.inbound", "MISSILES INBOUND"), width / 2, y, 0xFFFF9A2E);
            }
            y += 10;
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        MARKERS.clear();
    }

    private StrikeMarkers() {}
}
