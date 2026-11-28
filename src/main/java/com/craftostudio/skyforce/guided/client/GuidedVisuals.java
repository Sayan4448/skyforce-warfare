package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.guided.MirvMissileEntity;
import com.craftostudio.skyforce.guided.WarheadEntity;
import com.craftostudio.skyforce.space.SpaceVisualMessage;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Far visuals of the guided weapons (space.SpaceVisualMessage kinds CRUISE_MISSILE and MIRV): players beyond entity
 * tracking (the server view distance) still see the ICBM climb with its smoke column, the bus re-enter, the warheads
 * rain down with their trails and the cruise missile's flame, out to 512 blocks. Each "ghost" is the last state the
 * server sent, flown on with its velocity between messages (at most {@link #EXTRAPOLATE_TICKS}); it is only drawn while
 * the real entity is not on this client (else its renderer draws it). The cinematics also read positions here.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GuidedVisuals {
    private static final int MAX_GHOSTS = 96, EXTRAPOLATE_TICKS = 8, FORGET_TICKS = 30;

    private static final class Ghost {
        int kind, data, power;
        float radius;
        Vec3 pos = Vec3.ZERO, prev = Vec3.ZERO, vel = Vec3.ZERO;
        long updated;
        int sinceUpdate;
        final ArrayDeque<Vec3> trail = new ArrayDeque<>();

        int role() {
            return data & 3;
        }

        int phase() {
            return (data >> 2) & 15;
        }
    }

    private static final Map<Integer, Ghost> GHOSTS = new HashMap<>();
    @Nullable private static ClientLevel lastLevel;

    /** Handler of both kinds (registered by GuidedClientSetup). */
    public static void receive(SpaceVisualMessage message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (message.has(SpaceVisualMessage.FLAG_END)) {
            GHOSTS.remove(message.key());
            return;
        }
        if (GHOSTS.size() >= MAX_GHOSTS && !GHOSTS.containsKey(message.key())) return;
        Ghost g = GHOSTS.computeIfAbsent(message.key(), k -> new Ghost());
        Vec3 pos = message.position(), vel = message.direction();
        if (vel.lengthSqr() > 16.0 * 16.0) vel = Vec3.ZERO; // not a velocity (bad data): stand still
        boolean fresh = g.updated == 0L;
        g.kind = message.kind();
        g.data = message.data();
        g.power = message.power();
        g.radius = message.radius();
        if (fresh || g.pos.distanceToSqr(pos) > 64.0 * 64.0) {
            g.prev = pos;
            g.trail.clear();
        } else {
            g.prev = g.pos;
        }
        g.pos = pos;
        g.vel = vel;
        g.updated = mc.level.getGameTime();
        g.sinceUpdate = 0;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != lastLevel) {
            GHOSTS.clear();
            lastLevel = mc.level;
            return;
        }
        if (mc.isPaused()) return;
        ClientLevel level = mc.level;
        for (Iterator<Map.Entry<Integer, Ghost>> it = GHOSTS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Ghost> e = it.next();
            Ghost g = e.getValue();
            if (++g.sinceUpdate > FORGET_TICKS) {
                it.remove();
                continue;
            }
            g.prev = g.pos;
            if (g.sinceUpdate <= EXTRAPOLATE_TICKS) g.pos = g.pos.add(g.vel);
            if (g.kind == SpaceVisualMessage.MIRV && g.role() == MirvMissileEntity.ROLE_WARHEAD
                    || g.kind == SpaceVisualMessage.CRUISE_MISSILE) {
                g.trail.addFirst(g.pos);
                while (g.trail.size() > WarheadEntity.TRAIL_POINTS) g.trail.removeLast();
            }
            // The climbing ICBM's smoke column, for players who do not have the entity.
            if (g.kind == SpaceVisualMessage.MIRV && g.role() == MirvMissileEntity.ROLE_MISSILE
                    && g.phase() == MirvMissileEntity.ASCENT && entity(level, e.getKey()) == null) {
                MirvMissileEntity.ascentTrail(level, null, g.prev.x, g.prev.y, g.prev.z, g.pos.x, g.pos.y, g.pos.z);
            }
        }
    }

    @Nullable
    private static Entity entity(ClientLevel level, int key) {
        Entity e = level.getEntity(key);
        if (e == null || e.isRemoved()) return null;
        return e instanceof MirvMissileEntity || e instanceof WarheadEntity || e instanceof CruiseMissileEntity ? e : null;
    }

    // ---- lookups for the cinematics -----------------------------------------------------------------------

    /** Where this missile / warhead is now: the entity when this client has it, else its far visual, else null. */
    @Nullable
    public static Vec3 position(int key, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Entity e = entity(mc.level, key);
        if (e != null) return e.getPosition(partialTick);
        Ghost g = GHOSTS.get(key);
        return g == null ? null : g.prev.lerp(g.pos, partialTick);
    }

    /** MIRV phase (entity, else far visual), or -1 when unknown (gone). */
    public static int mirvPhase(int key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return -1;
        if (entity(mc.level, key) instanceof MirvMissileEntity m) return m.phase();
        Ghost g = GHOSTS.get(key);
        return g == null || g.kind != SpaceVisualMessage.MIRV ? -1 : g.phase();
    }

    /** Warheads the MIRV has released so far (entity, else far visual), or -1 when unknown. */
    public static int mirvReleased(int key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return -1;
        if (entity(mc.level, key) instanceof MirvMissileEntity m) return m.released();
        Ghost g = GHOSTS.get(key);
        return g == null || g.kind != SpaceVisualMessage.MIRV ? -1 : (g.data >> 6) & 63;
    }

    // ---- drawing ------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || GHOSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        float pt = event.getPartialTick();
        float limit = mc.gameRenderer.getDepthFar() * 0.85f;
        // The level pose stack already holds the camera rotation at this stage: draw camera-relative positions with it.
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float time = mc.level.getGameTime() + pt;
        boolean drew = false;
        for (Map.Entry<Integer, Ghost> e : GHOSTS.entrySet()) {
            if (entity(mc.level, e.getKey()) != null) continue; // its renderer draws it
            Ghost g = e.getValue();
            Vec3 at = g.prev.lerp(g.pos, pt);
            Vec3 rel = at.subtract(cam);
            double dist = rel.length();
            if (dist > SpaceVisualMessage.DEFAULT_RANGE + 64.0) continue;
            // Past the far plane: scale toward the eye (same pixels on screen, nearer depth).
            float k = dist > limit && limit > 16.0f ? (float) (limit / dist) : 1.0f;
            pose.pushPose();
            pose.translate(rel.x * k, rel.y * k, rel.z * k);
            pose.scale(k, k, k);
            Vec3 camLocal = cam.subtract(at);
            int light = LightTexture.FULL_BRIGHT;
            if (g.kind == SpaceVisualMessage.CRUISE_MISSILE) {
                Vec3 dir = g.vel.lengthSqr() > 1.0e-6 ? g.vel : new Vec3(0.0, 0.0, 1.0);
                GuidedRenderers.drawCruise(pose, buffers, light, false, camera, dir, (g.data & 1) != 0, (g.data & 2) != 0, time);
            } else if (g.role() == MirvMissileEntity.ROLE_MISSILE) {
                GuidedRenderers.drawMirv(pose, buffers, light, false, camera, camLocal, g.phase(), g.vel.length(), time);
            } else {
                List<Vec3> trail = new ArrayList<>(g.trail.size() + 1);
                trail.add(Vec3.ZERO);
                for (Vec3 p : g.trail) {
                    Vec3 local = p.subtract(at);
                    if (local.lengthSqr() > 1.0e-4 || trail.size() > 1) trail.add(local);
                }
                Vec3 dir = g.vel.lengthSqr() > 1.0e-6 ? g.vel : new Vec3(0.0, -1.0, 0.0);
                GuidedRenderers.drawWarhead(pose, buffers, light, false, camera, dir, trail, camLocal, time);
            }
            pose.popPose();
            drew = true;
        }
        if (drew) buffers.endBatch();
    }

    private GuidedVisuals() {}
}
