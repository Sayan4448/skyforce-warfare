package com.craftostudio.skyforce.jet.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.jet.Attitude;
import com.craftostudio.skyforce.jet.CockpitView;
import com.mojang.logging.LogUtils;
import immersive_aircraft.entity.VehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Per-frame cockpit camera (V4) for the local rider of a skyforce jet or of the Frelon, first and third person.
 * <p>
 * Every frame, in ViewportEvent.ComputeCameraAngles: the vehicle's attitude interpolated with the partial tick, exactly
 * as its model is drawn ({@link Attitude#interpolated}), times the rider's look relative to the cockpit (the player's
 * rotation, see {@link CockpitView}), gives the full view orientation, roll included. It goes into the event
 * (yaw/pitch/roll) and into the camera's own rotation and axes (billboards, sound, near plane), and the eye is put
 * where the seated head is: the rider's interpolated position plus the eye height turned with the vehicle. In third
 * person the camera sits behind that eye along the view, clipped like vanilla's.
 * Nothing rotates the player per tick for the view any more, and it works upside down, through loops.
 * <p>
 * Why: V3 turned the pilot's rotation with the jet in positionRider at 20 Hz, clamped to ±90°, and LocalPlayer does not
 * interpolate getViewXRot, so every pitch change of the nose reached the view as a 20 Hz step. On top of that IA's
 * GameRendererMixin pivots the eye with the vehicle using the previous frame's camera angles: an eye error that grows
 * with the nose angle (about 1.6 blocks of pivot at 60° down), so in dives the eye swam as soon as the view moved.
 * That hook is neutralised for our vehicles during the camera set-up ({@link CockpitView.Window}).
 * <p>
 * The camera position needs Camera.setPosition (protected): found once by reflection under its SRG name. If that
 * fails, the orientation still comes from here and IA's eye pivot is left alone.
 * Runs at HIGHEST priority: later handlers (screen shake, cinematics) still add to or replace the angles; a
 * cinematic that moves the camera elsewhere switches the camera entity, and this camera then stands aside.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CockpitCamera {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final float DEG = Mth.DEG_TO_RAD;
    /** Vanilla third-person distance; the vehicle's getZoom() is added on top, as IA's CameraMixin does. */
    private static final double THIRD_PERSON_DISTANCE = 4.0;

    @Nullable private static final Method SET_POSITION = find("m_90581_", Vec3.class);   // Camera.setPosition(Vec3)
    @Nullable private static final Method MAX_ZOOM = find("m_90566_", double.class);      // Camera.getMaxZoom(double)

    /** A reflective call failed once: from then on the eye stays where vanilla puts it (and IA's pivot is left on). */
    private static boolean broken;

    private static final float[] ANGLES = new float[3];

    @Nullable
    private static Method find(String srgName, Class<?>... parameters) {
        try {
            return ObfuscationReflectionHelper.findMethod(Camera.class, srgName, parameters);
        } catch (RuntimeException e) {
            LOGGER.warn("SkyForce cockpit camera: Camera.{} not found, the eye stays where vanilla puts it", srgName, e);
            return null;
        }
    }

    /** The skyforce vehicle the local player rides and sees from, or null. */
    @Nullable
    static VehicleEntity cockpitVehicle(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.getCameraEntity() != player) {
            return null;
        }
        return player.getVehicle() instanceof VehicleEntity v && v instanceof CockpitView ? v : null;
    }

    /** Frame start (before the camera set-up): IA's eye pivot must not see our vehicle's pitch and roll this frame. */
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START && SET_POSITION != null && !broken) {
            CockpitView.Window.open(cockpitVehicle(Minecraft.getInstance()));
        } else {
            CockpitView.Window.close();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        CockpitView.Window.close();  // before anything below reads the vehicle's view angles
        Minecraft mc = Minecraft.getInstance();
        VehicleEntity vehicle = cockpitVehicle(mc);
        Camera camera = event.getCamera();
        LocalPlayer player = mc.player;
        if (vehicle == null || player == null || camera.getEntity() != player) {
            return;
        }
        float partialTick = (float) event.getPartialTick();
        Quaternionf attitude = Attitude.interpolated(vehicle, partialTick, new Quaternionf());

        Quaternionf view;
        if (((CockpitView) vehicle).cockpitFollows(player)) {
            float lookYaw = Mth.wrapDegrees(player.getViewYRot(partialTick) - Mth.lerp(partialTick, vehicle.yRotO, vehicle.getYRot()));
            view = new Quaternionf(attitude).mul(new Quaternionf().rotationYXZ(-lookYaw * DEG, player.getViewXRot(partialTick) * DEG, 0.0f));
        } else {
            // Jet mouse mode: the player's rotation is the world aim, the horizon stays level (V2/V3 behaviour)
            view = new Quaternionf().rotationYXZ(-player.getViewYRot(partialTick) * DEG, player.getViewXRot(partialTick) * DEG, 0.0f);
        }
        boolean detached = camera.isDetached();
        if (detached && mc.options.getCameraType().isMirrored()) {
            view.rotateY(Mth.PI);  // front view: looking back at the rider
        }

        Attitude.euler(view, event.getYaw(), ANGLES);
        event.setYaw(ANGLES[0]);
        event.setPitch(ANGLES[1]);
        event.setRoll(event.getRoll() + ANGLES[2]);
        // Forge only copies yaw and pitch back into the camera: its rotation and axes are set here, roll included
        camera.rotation().set(view);
        camera.getLookVector().set(0.0f, 0.0f, 1.0f).rotate(view);
        camera.getUpVector().set(0.0f, 1.0f, 0.0f).rotate(view);
        camera.getLeftVector().set(1.0f, 0.0f, 0.0f).rotate(view);

        if (SET_POSITION != null && !broken) {
            Vector3f head = attitude.transform(new Vector3f(0.0f, player.getEyeHeight(), 0.0f));
            Vec3 eye = new Vec3(Mth.lerp(partialTick, player.xo, player.getX()) + head.x(),
                    Mth.lerp(partialTick, player.yo, player.getY()) + head.y(),
                    Mth.lerp(partialTick, player.zo, player.getZ()) + head.z());
            setPosition(camera, eye);
            if (detached) {
                double distance = maxZoom(camera, THIRD_PERSON_DISTANCE + vehicle.getZoom());
                Vector3f forward = camera.getLookVector();
                setPosition(camera, eye.subtract(forward.x() * distance, forward.y() * distance, forward.z() * distance));
            }
        }
    }

    private static void setPosition(Camera camera, Vec3 position) {
        if (SET_POSITION == null || broken) {
            return;
        }
        try {
            SET_POSITION.invoke(camera, position);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;  // never crash the render loop over the eye position: vanilla's stays
            LOGGER.error("SkyForce cockpit camera: Camera.setPosition failed, the eye stays where vanilla puts it", e);
        }
    }

    /** Vanilla's clipped camera distance (against blocks), from the current position along the current look vector. */
    private static double maxZoom(Camera camera, double distance) {
        if (MAX_ZOOM == null || broken) {
            return distance;
        }
        try {
            return (double) MAX_ZOOM.invoke(camera, distance);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            LOGGER.error("SkyForce cockpit camera: Camera.getMaxZoom failed", e);
            return distance;
        }
    }

    // --- Mouse mode switch (V): keep looking the same way ---------------------------------------

    /** Keyboard -> mouse mode: the player's rotation becomes the world direction the camera was looking at. */
    public static void lookToWorld(LocalPlayer player, VehicleEntity vehicle) {
        Quaternionf attitude = Attitude.of(vehicle.getYRot(), vehicle.getXRot(), vehicle.roll, new Quaternionf());
        float lookYaw = Mth.wrapDegrees(player.getYRot() - vehicle.getYRot());
        Quaternionf view = attitude.mul(new Quaternionf().rotationYXZ(-lookYaw * DEG, player.getXRot() * DEG, 0.0f));
        Vector3f forward = Attitude.forward(view);
        setLook(player, Attitude.yawOf(forward), Attitude.pitchOf(forward));
    }

    /** Mouse -> keyboard mode: the world aim becomes a look relative to the cockpit (CockpitView convention). */
    public static void lookToCockpit(LocalPlayer player, VehicleEntity vehicle) {
        Quaternionf attitude = Attitude.of(vehicle.getYRot(), vehicle.getXRot(), vehicle.roll, new Quaternionf());
        Vector3f world = Attitude.forward(new Quaternionf().rotationYXZ(-player.getYRot() * DEG, player.getXRot() * DEG, 0.0f));
        Vector3f local = attitude.conjugate().transform(world);
        setLook(player, vehicle.getYRot() + Attitude.yawOf(local), Mth.clamp(Attitude.pitchOf(local), -90.0f, 90.0f));
    }

    private static void setLook(Entity player, float yaw, float pitch) {
        yaw = player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot());  // same turn count as before
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
    }

    private CockpitCamera() {}
}
