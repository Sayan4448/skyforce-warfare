package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;

/**
 * Third-person camera aboard the ground vehicles (Rhino, Hydre, Taureau, Mule). Vanilla (and IA's extra zoom) pull the
 * camera back from the player's eyes along the view and stop at the first block: looking up sends it down into the
 * ground under the hull, so it ended up inside the hull (V3 feedback). Here it orbits a pivot above the hull
 * ({@link GroundVehicleEntity#cameraPivotHeight}) at the same distance; past {@link #MAX_PLACEMENT_UP} degrees of
 * looking up only the view turns, the camera stays behind the vehicle. Terrain still shortens the distance (towards the
 * pivot, above the hull). Front view (F5 twice) works the same way. The screen centre is then off the gun line: the
 * gunner aims with {@link GunSight}'s pipper.
 * <p>
 * Runs after {@code Camera.setup} (ViewportEvent.ComputeCameraAngles, before the angles are applied) and moves the
 * camera through its protected {@code setPosition}, found once by reflection; if that fails the vanilla camera stays.
 * HIGH priority: a cinematic camera handler at normal priority still has the last word.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GroundCamera {
    private static final double VANILLA_DISTANCE = 4.0; // Camera.setup's own pull back, IA's getZoom() comes on top
    private static final float MAX_PLACEMENT_UP = 12.0f; // degrees
    private static final double PROBE = 0.1;            // half size of the camera probe box, as vanilla

    @Nullable private static Method setPosition;
    private static boolean unavailable;

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Camera camera = event.getCamera();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (unavailable || !camera.isDetached() || player == null || mc.level == null || camera.getEntity() != player
                || !(player.getVehicle() instanceof GroundVehicleEntity vehicle)) {
            return;
        }
        float partialTick = (float) event.getPartialTick();
        Vec3 pivot = vehicle.getPosition(partialTick).add(0.0, vehicle.cameraPivotHeight(), 0.0);
        // a roof, a tree or a tunnel above the crew: orbit just under it rather than inside it
        Vec3 eye = player.getEyePosition(partialTick);
        HitResult roof = mc.level.clip(new ClipContext(eye, pivot, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (roof.getType() != HitResult.Type.MISS) {
            Vec3 toPivot = pivot.subtract(eye);
            double room = roof.getLocation().distanceTo(eye) - 0.3;
            pivot = room > 0.0 && toPivot.lengthSqr() > 1.0e-6 ? eye.add(toPivot.normalize().scale(room)) : eye;
        }

        // the angles the event carries are the camera's (front view already turned around)
        float placementPitch = Math.max(event.getPitch(), -MAX_PLACEMENT_UP); // pitch < 0: looking up
        Vec3 away = Vec3.directionFromRotation(placementPitch, event.getYaw()).scale(-1.0);
        // no minimum distance: stopping short of the first block, as vanilla does, never puts the camera inside it
        // (a floor past a close hit, under a low roof, showed the rooms above through the ceiling)
        double distance = freeDistance(mc.level, pivot, away, VANILLA_DISTANCE + vehicle.getZoom(), player);
        move(camera, pivot.add(away.scale(distance)));
    }

    /** How far the camera can go from {@code from} along {@code dir}, as vanilla's getMaxZoom: 8 probe corners. */
    private static double freeDistance(Level level, Vec3 from, Vec3 dir, double want, LocalPlayer player) {
        double distance = want;
        for (int i = 0; i < 8; i++) {
            double ox = (i & 1) * 2 - 1, oy = (i >> 1 & 1) * 2 - 1, oz = (i >> 2 & 1) * 2 - 1;
            Vec3 a = from.add(ox * PROBE, oy * PROBE, oz * PROBE);
            Vec3 b = a.add(dir.scale(want));
            HitResult hit = level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) distance = Math.min(distance, hit.getLocation().distanceTo(a));
        }
        return distance;
    }

    private static void move(Camera camera, Vec3 position) {
        try {
            if (setPosition == null) {
                // Camera#setPosition(double, double, double), SRG name m_90584_ (remapped in dev)
                setPosition = ObfuscationReflectionHelper.findMethod(Camera.class, "m_90584_", double.class, double.class, double.class);
            }
            setPosition.invoke(camera, position.x, position.y, position.z);
        } catch (ReflectiveOperationException | RuntimeException e) {
            unavailable = true;
            SkyForce.LOGGER.warn("Ground vehicle camera disabled: cannot move the camera", e);
        }
    }

    private GroundCamera() {}
}
