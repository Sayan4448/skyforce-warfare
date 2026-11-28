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
 * as its model is drawn ({@link Attitude#interpolated}), times the rider's look relative to the cockpit, gives the full
 * view orientation, roll included. It goes into the event (yaw/pitch/roll) and into the camera's own rotation and axes
 * (billboards, sound, near plane), and the eye is put where the seated head is: the rider's interpolated position plus
 * the eye height turned with the vehicle. In third person the camera sits behind that eye along the view, clipped like
 * vanilla's. It works upside down, through loops.
 * <p>
 * Look ({@link CockpitView} convention): the player's own rotation stays the world look direction, so the vanilla
 * pick, bows, the remotes, IA's turret aim and the server all see where the screen centre points. The look relative to
 * the cockpit is kept here ({@link #lookYaw}, {@link #lookPitch}) and the mouse turns it: at the start of every frame,
 * after the mouse input and before the crosshair pick ({@link #syncLook}), the change of the player's rotation since
 * the last write is the mouse input (Entity.turn). It is applied in the cockpit frame, so it moves across the rolled
 * screen as expected, and the world look of the result is written back into the player. Entity.turn clamps the pitch
 * at ±90: so that a mouse move past the vertical is not lost with the look straight up or down, the player's xRotO is
 * parked at 0 between frames ({@link #parkLook}), where Entity.turn adds the same input far from that clamp.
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
    /** A mouse input larger than this in one frame is not one (see syncLook). */
    private static final float MAX_FRAME_PITCH_INPUT = 45.0f;

    @Nullable private static final Method SET_POSITION = find("m_90581_", Vec3.class);   // Camera.setPosition(Vec3)
    @Nullable private static final Method MAX_ZOOM = find("m_90566_", double.class);      // Camera.getMaxZoom(double)

    /** A reflective call failed once: from then on the eye stays where vanilla puts it (and IA's pivot is left on). */
    private static boolean broken;

    private static final float[] ANGLES = new float[3];

    // The local rider's look relative to the cockpit (degrees, player convention) and what it belongs to; null = none
    @Nullable private static LocalPlayer lookRider;
    @Nullable private static VehicleEntity lookVehicle;
    private static float lookYaw, lookPitch;
    private static float writtenYaw, writtenPitch;      // the player's rotation as last written by syncLook
    private static boolean parked;                      // the player's xRotO is parked at 0 (parkLook)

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

    /**
     * Frame start: after the mouse input (Minecraft.runTick turns the player just before), before the crosshair pick
     * and the camera set-up. The world look is written for this frame; IA's eye pivot must not see our vehicle's pitch
     * and roll until the camera angles. Frame end: the xRotO channel is parked again for the next mouse input.
     */
    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START) {
            VehicleEntity vehicle = cockpitVehicle(mc);
            if (vehicle != null && ((CockpitView) vehicle).cockpitFollows(mc.player)) {
                syncLook(mc.player, vehicle, event.renderTickTime);
            } else {
                resetLook();
            }
            CockpitView.Window.open(SET_POSITION != null && !broken ? vehicle : null);
        } else {
            CockpitView.Window.close();
            parkLook();
        }
    }

    /** After every client tick: LivingEntity.baseTick has reset xRotO to xRot, park it again before the mouse input. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            parkLook();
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
            syncLook(player, vehicle, partialTick);  // normally done at the frame start already: no input left, same values
            view = new Quaternionf(attitude).mul(lookRotation(new Quaternionf()));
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

    // --- Look relative to the cockpit (see the class comment) --------------------------------------

    /**
     * Takes the change of the player's rotation since the last write as mouse input, turns the cockpit-relative look by
     * it, and writes the world look of the result (this frame's vehicle attitude) back into the player. A new rider or
     * vehicle, or the return from mouse mode, starts from the player's world look, so the view does not jump.
     */
    private static void syncLook(LocalPlayer player, VehicleEntity vehicle, float partialTick) {
        Quaternionf attitude = Attitude.interpolated(vehicle, partialTick, new Quaternionf());
        if (player != lookRider || vehicle != lookVehicle) {
            resetLook();
            Vector3f local = new Quaternionf(attitude).conjugate().transform(direction(player.getYRot(), player.getXRot()));
            lookYaw = Attitude.yawOf(local);
            lookPitch = Mth.clamp(Attitude.pitchOf(local), -90.0f, 90.0f);
            lookRider = player;
            lookVehicle = vehicle;
        } else {
            float mousePitch = player.getXRot() - writtenPitch;
            if (parked && Math.abs(player.getXRot()) >= 90.0f - 1.0e-3f && player.xRotO != player.getXRot()) {
                // The pitch hit Entity.turn's clamp: the parked xRotO (0 + the same input) holds the whole input
                float unclamped = player.xRotO;
                if (Math.abs(unclamped) > Math.abs(mousePitch) && Math.abs(unclamped) < MAX_FRAME_PITCH_INPUT
                        && unclamped * player.getXRot() > 0.0f) {
                    mousePitch = unclamped;
                }
            }
            lookYaw = Mth.wrapDegrees(lookYaw + player.getYRot() - writtenYaw);
            lookPitch = Mth.clamp(lookPitch + mousePitch, -90.0f, 90.0f);
        }

        Vector3f look = Attitude.forward(attitude.mul(lookRotation(new Quaternionf())));
        // Straight up or down the yaw means nothing: keep the current one there
        float yaw = look.x() * look.x() + look.z() * look.z() > 1.0e-8f ? Attitude.yawOf(look) : player.getYRot();
        yaw = player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot());  // same turn count as before
        float pitch = Mth.clamp(Attitude.pitchOf(look), -90.0f, 90.0f);

        // The hand sway (LocalPlayer's bob) lags behind the mouse only, not behind the vehicle's own motion: the hands
        // ride with the cockpit (and the look passing straight up in a loop turns the world yaw by half a turn at once).
        float vehicleYaw = yaw - player.getYRot();
        float vehiclePitch = pitch - player.getXRot();
        player.yBob += vehicleYaw;
        player.yBobO += vehicleYaw;
        player.xBob += vehiclePitch;
        player.xBobO += vehiclePitch;

        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        player.setYHeadRot(yaw);
        player.yHeadRotO = yaw;
        writtenYaw = yaw;
        writtenPitch = pitch;
        parked = false;
    }

    /** Between frames: xRotO is the mouse's unclamped pitch channel (nothing reads the local player's xRotO there). */
    private static void parkLook() {
        LocalPlayer rider = lookRider;
        if (rider == null) {
            return;
        }
        if (rider != Minecraft.getInstance().player || rider.getVehicle() != lookVehicle) {
            resetLook();  // left the vehicle: the player keeps its world look
            return;
        }
        rider.xRotO = 0.0f;
        parked = true;
    }

    /**
     * Forgets the cockpit-relative look; the player's rotation, already the world look, stays as it is. The next sync
     * starts again from it (the jets' V key: mouse mode steers toward that same look).
     */
    public static void resetLook() {
        if (lookRider != null && parked) {
            lookRider.xRotO = lookRider.getXRot();
        }
        lookRider = null;
        lookVehicle = null;
        parked = false;
    }

    private static Quaternionf lookRotation(Quaternionf dest) {
        return dest.rotationYXZ(-lookYaw * DEG, lookPitch * DEG, 0.0f);
    }

    /** World direction of a yaw/pitch look (vanilla convention). */
    private static Vector3f direction(float yaw, float pitch) {
        return Attitude.forward(new Quaternionf().rotationYXZ(-yaw * DEG, pitch * DEG, 0.0f));
    }

    private CockpitCamera() {}
}
