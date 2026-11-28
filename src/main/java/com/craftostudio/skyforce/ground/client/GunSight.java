package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.HydreEntity;
import com.craftostudio.skyforce.ground.TaureauEntity;
import com.craftostudio.skyforce.ground.TurretVehicleEntity;
import com.craftostudio.skyforce.weapon.Targeting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Third-person gun sight for the Rhino and Hydre gunner: a pipper where the main gun really points. Vanilla draws no
 * crosshair in third person, and {@link GroundCamera} orbits a pivot above the hull and stops following the view pitch
 * past 12 degrees up, so the screen centre runs 5 to 10 blocks off the gun line when the Hydre looks up. The pipper sits
 * on the gun line at the distance of what it points at (first block or entity, else the Hydre's radar target, else
 * {@link #RANGE} blocks), so it covers whatever the rounds would hit. The Taureau keeps its impact marker (ballistic).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GunSight {
    private static final double RANGE = 150.0;
    private static final double MIN_RANGE = 8.0;
    private static final int WHITE = 0xE8FFFFFF, SHADOW = 0x90000000;

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 cameraPos = Vec3.ZERO;
    private static boolean captured;
    /** Distance along the gun line to what it points at, refreshed every client tick; negative: no sight. */
    private static double distance = -1.0;

    /** The turret this player mans in third person with a direct-fire main gun, or null. */
    @Nullable
    private static TurretVehicleEntity sighted(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != player
                || !(player.getVehicle() instanceof TurretVehicleEntity vehicle) || vehicle instanceof TaureauEntity
                || vehicle.getGunner(0) != player) {
            return null;
        }
        return vehicle;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        TurretVehicleEntity vehicle = sighted(mc);
        Vec3[] line = vehicle == null ? null : vehicle.gunLine(1.0f);
        distance = line == null ? -1.0 : aimDistance(mc, vehicle, line[0], line[1]);
        if (distance < 0.0) {
            captured = false;
        }
    }

    /** How far along the gun line the rounds would meet something (block, entity), or a sensible range in open sky. */
    private static double aimDistance(Minecraft mc, TurretVehicleEntity vehicle, Vec3 from, Vec3 dir) {
        Vec3 far = from.add(dir.scale(RANGE));
        BlockHitResult block = mc.level.clip(new ClipContext(from, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        boolean wall = block.getType() != HitResult.Type.MISS;
        double reach = wall ? block.getLocation().distanceTo(from) : RANGE;
        Vec3 end = from.add(dir.scale(reach));
        Entity root = vehicle.getRootVehicle();
        // own rounds fly along this line (fireball-like projectiles are pickable): never sight on them
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(mc.player, from, end, new AABB(from, end).inflate(1.0),
                e -> !e.isSpectator() && e.isPickable() && !(e instanceof Projectile) && e.getRootVehicle() != root, reach * reach);
        if (hit != null) {
            return Math.max(1.0, hit.getLocation().distanceTo(from));
        }
        if (wall) {
            return Math.max(1.0, reach);
        }
        if (vehicle instanceof HydreEntity aa && aa.getLockTargetId() >= 0) {
            Entity target = mc.level.getEntity(aa.getLockTargetId());
            if (target != null) {
                double along = Targeting.center(target).subtract(from).dot(dir);
                if (along > MIN_RANGE) {
                    return Math.min(RANGE, along);
                }
            }
        }
        return RANGE;
    }

    /** Keeps this frame's camera matrices for the world -> screen projection. */
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER && distance > 0.0) {
            VIEW.set(event.getPoseStack().last().pose());
            PROJECTION.set(event.getProjectionMatrix());
            cameraPos = event.getCamera().getPosition();
            captured = true;
        }
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || distance <= 0.0 || !captured) {
            return;
        }
        TurretVehicleEntity vehicle = sighted(mc);
        Vec3[] line = vehicle == null ? null : vehicle.gunLine(event.getPartialTick());
        if (line == null) {
            return;
        }
        int width = event.getWindow().getGuiScaledWidth(), height = event.getWindow().getGuiScaledHeight();
        float[] p = project(line[0].add(line[1].scale(distance)), width, height);
        if (p != null) {
            GuiGraphics g = event.getGuiGraphics();
            int x = Math.round(p[0]), y = Math.round(p[1]);
            pipper(g, x + 1, y + 1, SHADOW);
            pipper(g, x, y, WHITE);
            // V6: range under the pipper (where the gun line meets terrain or a target)
            g.drawCenteredString(mc.font, net.minecraft.network.chat.Component.translatableWithFallback(
                    "hud.skyforce.gunsight.range", "%s m", Math.round(distance)), x, y + 13, WHITE);
        }
    }

    /** Four ticks around a centre dot. */
    private static void pipper(GuiGraphics g, int x, int y, int color) {
        g.fill(x - 8, y, x - 3, y + 1, color);
        g.fill(x + 4, y, x + 9, y + 1, color);
        g.fill(x, y - 8, x + 1, y - 3, color);
        g.fill(x, y + 4, x + 1, y + 9, color);
        g.fill(x, y, x + 1, y + 1, color);
        for (int i = 0; i < 16; i++) { // broken circle between the ticks
            if (i % 4 == 0) continue;
            double t = i * Math.PI / 8.0;
            int px = x + (int) Math.round(Math.sin(t) * 6), py = y - (int) Math.round(Math.cos(t) * 6);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    /** World position -> GUI coordinates, or null when behind the camera. */
    @Nullable
    private static float[] project(Vec3 world, int width, int height) {
        Vector4f v = new Vector4f((float) (world.x - cameraPos.x), (float) (world.y - cameraPos.y), (float) (world.z - cameraPos.z), 1.0f);
        VIEW.transform(v);
        PROJECTION.transform(v);
        if (v.w() <= 0.05f) {
            return null;
        }
        return new float[]{(v.x() / v.w() * 0.5f + 0.5f) * width, (0.5f - v.y() / v.w() * 0.5f) * height};
    }

    private GunSight() {}
}
