package com.craftostudio.skyforce.cinema.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.config.SkyClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Timer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Field;

/**
 * Client cinematic camera: plays a {@link Cinematic} (shots with smooth camera moves, short fades, letterbox bars,
 * captions, "Shift: skip") and gives the view back at the end.
 * <p>
 * The view goes through a client-only {@link Marker} set as camera entity (as vanilla spectating does): the real player
 * stays where he is, his movement keys, clicks, wheel, item drop, hand swap and F5 are swallowed, and his head is held
 * still. The scene aborts at once if he takes damage, dies, mounts something, changes level, or if something else takes
 * the camera. It only starts with the player standing still on the ground, on foot (no "floating" kick on servers: the
 * client sends no movement while the camera is not the player).
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CinematicDirector {
    static final ResourceLocation OVERLAY_ID = new ResourceLocation(SkyForce.MOD_ID, "cinema");
    private static final ResourceLocation ORBITAL_FLASH_ID = new ResourceLocation(SkyForce.MOD_ID, "orbital_flash");
    private static final int BARS_TICKS = 10, END_TICKS = 8, RETURN_TICKS = 8, ABORT_RETURN_TICKS = 3;
    private static final float BAR_HEIGHT = 0.1f; // of the screen height, each

    private enum Phase { PLAYING, FADE_OUT, ENDING }

    @Nullable private static Cinematic playing;
    private static Phase phase = Phase.PLAYING;
    private static int index, shotTicks, totalTicks, outTicks, endTicks;
    private static int fadeInLeft, fadeInTotal, fadeInColor;
    private static int returnLeft, returnTotal;
    @Nullable private static CameraMarker camera;
    @Nullable private static ClientLevel level;
    private static CameraType savedCameraType = CameraType.FIRST_PERSON;
    private static float savedYRot, savedXRot;
    private static boolean sneakHeld;
    private static int lastHurtTime;
    private static float lastHealth;
    private static final CameraState CAM = new CameraState();
    /** V9: no camera in the ground. Every shot's position is raised this far above the relief and out of solid blocks. */
    private static final double GROUND_MARGIN = 1.5;
    private static double lift;
    private static boolean liftSnap;
    /** V9: slow motion (Shot.timeScale) = the client timer's tick length, restored when the cinematic ends. */
    private static float timeScale = 1f;
    @Nullable private static Field timerField, msPerTickField;

    /** True while a cinematic owns the view. */
    public static boolean active() {
        return playing != null;
    }

    /**
     * Starts {@code cinematic} unless one is already playing or the player cannot watch now (riding, flying, falling,
     * spectating, already looking through another camera). Returns whether it started.
     */
    public static boolean play(Cinematic cinematic) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        String refused = playing != null ? "another cinematic" : p == null || mc.level == null ? "no player"
                : !p.isAlive() || p.isSpectator() || p.isPassenger() || p.isFallFlying() || p.isSleeping() ? "player state"
                // creative flight (mayfly) cannot be kicked by the anti-fly check while the camera is away
                : !(p.onGround() || p.isInWater() || p.onClimbable() || p.getAbilities().mayfly) ? "not on the ground"
                : mc.getCameraEntity() != p ? "camera elsewhere" : null; // missile camera, spectating...
        if (refused != null) {
            com.craftostudio.skyforce.SkyForce.LOGGER.info("Cinematic not started: {}", refused);
            return false;
        }
        playing = cinematic;
        level = mc.level;
        camera = new CameraMarker(mc.level);
        savedCameraType = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON); // a detached camera would sit 4 blocks behind the marker
        savedYRot = p.getYRot();
        savedXRot = p.getXRot();
        sneakHeld = mc.options.keyShift.isDown();
        lastHurtTime = p.hurtTime;
        lastHealth = p.getHealth();
        index = 0;
        totalTicks = 0;
        returnLeft = 0;
        startShot(cinematic.shots.get(0));
        placeCamera(0f);
        mc.setCameraEntity(camera);
        return true;
    }

    /** Ends the cinematic now (no fade). */
    public static void stop() {
        finish(ABORT_RETURN_TICKS);
    }

    /** Fades out and ends (what Shift does). */
    public static void skip() {
        if (playing != null && phase != Phase.ENDING) {
            phase = Phase.ENDING;
            endTicks = 0;
        }
    }

    @Nullable
    private static Shot current() {
        return playing == null ? null : playing.shots.get(index);
    }

    private static void startShot(Shot shot) {
        phase = Phase.PLAYING;
        liftSnap = true;
        shotTicks = 0;
        outTicks = 0;
        fadeInTotal = Math.max(0, shot.fadeInTicks());
        fadeInLeft = fadeInTotal;
        fadeInColor = shot.fadeInColor();
    }

    private static void finish(int returnTicks) {
        Minecraft mc = Minecraft.getInstance();
        setTimeScale(1f);
        boolean was = playing != null;
        playing = null;
        level = null;
        if (!was) return;
        LocalPlayer p = mc.player;
        if (p != null) {
            if (mc.getCameraEntity() == camera || mc.getCameraEntity() == null) mc.setCameraEntity(p);
            p.setYRot(savedYRot);
            p.setXRot(savedXRot);
            p.yRotO = savedYRot;
            p.xRotO = savedXRot;
        }
        if (mc.options.getCameraType() == CameraType.FIRST_PERSON) mc.options.setCameraType(savedCameraType);
        camera = null;
        returnTotal = returnTicks;
        returnLeft = returnTicks;
    }

    // ---- ticking -------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (playing == null) {
            if (returnLeft > 0 && !mc.isPaused()) returnLeft--;
            return;
        }
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.level != level) {
            finish(0);
            return;
        }
        // Hurt, dead, mounted, or another camera took over (respawn, missile...): give the view back at once.
        boolean hurt = p.hurtTime > lastHurtTime || p.getHealth() < lastHealth - 0.01f;
        if (hurt || !p.isAlive() || p.isPassenger() || mc.getCameraEntity() != camera) {
            finish(ABORT_RETURN_TICKS);
            return;
        }
        lastHurtTime = p.hurtTime;
        lastHealth = p.getHealth();
        holdStill(mc, p);
        if (mc.isPaused()) return;

        if (mc.screen == null) {
            boolean sneak = mc.options.keyShift.isDown();
            if (!sneak) sneakHeld = false;
            else if (!sneakHeld) {
                sneakHeld = true;
                skip();
            }
        }

        totalTicks++;
        shotTicks++;
        if (fadeInLeft > 0) fadeInLeft--;
        Shot shot = current();
        if (shot == null) return;
        setTimeScale(phase == Phase.PLAYING ? shot.timeScale(shotTicks) : 1f);
        switch (phase) {
            case ENDING -> {
                if (++endTicks >= END_TICKS) finish(RETURN_TICKS);
            }
            case FADE_OUT -> {
                shot.tick(shotTicks);
                if (++outTicks >= shot.fadeOutTicks()) nextShot();
            }
            case PLAYING -> {
                boolean done = shot.tick(shotTicks) || shotTicks >= shot.maxTicks();
                if (!done) return;
                if (index >= playing.shots.size() - 1) skip();
                else if (shot.fadeOutTicks() > 0) {
                    phase = Phase.FADE_OUT;
                    outTicks = 0;
                } else nextShot();
            }
        }
    }

    private static void nextShot() {
        if (playing == null) return;
        if (index >= playing.shots.size() - 1) {
            skip();
            return;
        }
        index++;
        startShot(playing.shots.get(index));
    }

    /** The camera is not the player: vanilla stops reading his movement keys but keeps his last impulse and turns his head. */
    private static void holdStill(Minecraft mc, LocalPlayer p) {
        p.xxa = 0f;
        p.zza = 0f;
        p.setJumping(false);
        p.setYRot(savedYRot);
        p.setXRot(savedXRot);
        //noinspection StatementWithEmptyBody
        while (mc.options.keyTogglePerspective.consumeClick()) {
        }
        //noinspection StatementWithEmptyBody
        while (mc.options.keyDrop.consumeClick()) {
        }
        //noinspection StatementWithEmptyBody
        while (mc.options.keySwapOffhand.consumeClick()) {
        }
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (playing == null) return;
        Input in = event.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    // ---- camera --------------------------------------------------------------------------------

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || playing == null) return;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) { // mouse turns the body even when it is not the camera
            p.setYRot(savedYRot);
            p.setXRot(savedXRot);
        }
        placeCamera(event.renderTickTime);
    }

    private static void placeCamera(float partialTick) {
        Shot shot = current();
        CameraMarker cam = camera;
        if (shot == null || cam == null) return;
        CAM.looked = false;
        shot.camera(shotTicks + partialTick, partialTick, CAM);
        LocalPlayer p = Minecraft.getInstance().player;
        if (shot.scene() != null && p != null) {
            // The scene hides the world: keep the camera (and the sound listener) at the player's eyes.
            cam.setPos(p.getX(), p.getEyeY() - CameraMarker.EYE, p.getZ());
            cam.setYRot(savedYRot);
            cam.setXRot(savedXRot);
        } else {
            keepAboveGround();
            cam.setPos(CAM.x, CAM.y - CameraMarker.EYE, CAM.z);
            cam.setYRot(CAM.yaw);
            cam.setXRot(Mth.clamp(CAM.pitch, -90f, 90f));
        }
        cam.setOldPosAndRot(); // no interpolation between ticks: the shot already gave this frame's exact pose
    }

    /** Central fix for every cinematic: the shot's camera is lifted above the relief and out of solid blocks. */
    private static void keepAboveGround() {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return;
        double need = ShotMath.groundLift(world, CAM.x, CAM.y, CAM.z, GROUND_MARGIN);
        lift = liftSnap || need > lift ? need : lift + (need - lift) * 0.1; // up at once, back down gently
        liftSnap = false;
        if (lift < 1e-3) return;
        CAM.y += lift;
        if (CAM.looked) CAM.lookAt(CAM.lookX, CAM.lookY, CAM.lookZ); // keep the subject in frame
    }

    /** Slow motion: stretches the client tick (animations, particles, entity moves); the server keeps its pace. */
    private static void setTimeScale(float scale) {
        scale = Mth.clamp(scale, 0.2f, 1f);
        if (scale == timeScale) return;
        timeScale = scale;
        try {
            if (msPerTickField == null) {
                timerField = ObfuscationReflectionHelper.findField(Minecraft.class, "f_90991_"); // Minecraft.timer
                msPerTickField = ObfuscationReflectionHelper.findField(Timer.class, "f_92521_"); // Timer.msPerTick
            }
            msPerTickField.setFloat(timerField.get(Minecraft.getInstance()), 50f / scale);
        } catch (ReflectiveOperationException | RuntimeException e) {
            SkyForce.LOGGER.debug("Cinematic slow motion unavailable: {}", e.toString()); // the shot plays at normal speed
        }
    }

    /** HIGH: set the shot angles first; screen shake (normal priority) then adds to them. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Shot shot = current();
        if (shot == null || shot.scene() != null) return;
        float time = shotTicks + (float) event.getPartialTick();
        float s = SkyClientConfig.screenShake() ? shot.shake(time) : 0f; // light tremble of the shot itself
        event.setYaw(CAM.yaw + s * Mth.sin(time * 1.9f));
        event.setPitch(CAM.pitch + s * 0.7f * Mth.sin(time * 2.7f + 1f));
        event.setRoll(CAM.roll + s * 0.5f * Mth.sin(time * 3.3f + 2f));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFov(ViewportEvent.ComputeFov event) {
        Shot shot = current();
        if (shot != null && shot.scene() == null) event.setFOV(CAM.fov);
    }

    /** Full-screen scenes (space) are drawn over the finished level, with their own projection. */
    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Shot shot = current();
        SceneRenderer scene = shot == null ? null : shot.scene();
        if (scene == null) return;
        Minecraft mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        buffers.endBatch(); // nothing pending may be drawn with the scene's projection
        mc.getMainRenderTarget().bindWrite(false);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        float aspect = (float) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        Matrix4f projection = new Matrix4f().setPerspective(CAM.fov * Mth.DEG_TO_RAD, aspect, 0.3f, 40000f);
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        PoseStack view = new PoseStack();
        view.mulPose(Axis.ZP.rotationDegrees(CAM.roll));
        view.mulPose(Axis.XP.rotationDegrees(CAM.pitch));
        view.mulPose(Axis.YP.rotationDegrees(CAM.yaw + 180f));
        scene.render(view, buffers, CAM, event.getPartialTick());
        buffers.endBatch();
        modelView.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
    }

    // ---- input and HUD while playing ------------------------------------------------------------

    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (playing == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (playing != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (playing != null) event.setCanceled(true);
    }

    /** Only the letterbox and the orbital flash are drawn during a cinematic. */
    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (playing == null) return;
        ResourceLocation id = event.getOverlay().id();
        if (!id.equals(OVERLAY_ID) && !id.equals(ORBITAL_FLASH_ID)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        finish(0);
        returnLeft = 0;
    }

    /** Letterbox bars, fades, caption and skip hint (registered above all overlays by CinemaClientSetup). */
    static void renderOverlay(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        if (playing == null) {
            if (returnLeft > 0 && returnTotal > 0) {
                float a = Mth.clamp((returnLeft - partialTick) / returnTotal, 0f, 1f);
                fill(g, width, height, 0x000000, a);
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Shot shot = current();
        if (shot == null) return;
        float pt = mc.isPaused() ? 0f : partialTick;

        // fades first, bars on top so they stay black
        float fade = 0f;
        int colour = 0x000000;
        if (phase == Phase.ENDING) {
            fade = (endTicks + pt) / END_TICKS;
        } else if (phase == Phase.FADE_OUT && shot.fadeOutTicks() > 0) {
            fade = (outTicks + pt) / shot.fadeOutTicks();
            colour = shot.fadeOutColor();
        } else if (fadeInLeft > 0 && fadeInTotal > 0) {
            fade = (fadeInLeft - pt) / fadeInTotal;
            colour = fadeInColor;
        }
        if (fade > 0f) fill(g, width, height, colour, Mth.clamp(fade, 0f, 1f));

        float bars = Mth.clamp((totalTicks + pt) / BARS_TICKS, 0f, 1f);
        int bar = Math.round(height * BAR_HEIGHT * smooth(bars));
        if (bar > 0) {
            g.fill(0, 0, width, bar, 0xFF000000);
            g.fill(0, height - bar, width, height, 0xFF000000);
        }
        Font font = mc.font;
        float textAlpha = bars * (phase == Phase.ENDING ? 1f - Mth.clamp((endTicks + pt) / END_TICKS, 0f, 1f) : 1f);
        int alpha = Math.round(textAlpha * 255f);
        if (alpha > 8) {
            Component caption = shot.caption();
            if (caption != null) {
                float in = Mth.clamp((shotTicks + pt) / 8f, 0f, 1f);
                int a = Math.round(alpha * in);
                if (a > 8) g.drawCenteredString(font, caption, width / 2, bar + 8, (a << 24) | 0xF2F2F2);
            }
            Component title = shot.title();
            if (title != null) { // short title at the bottom, just above the lower bar
                int a = Math.round(alpha * Mth.clamp((shotTicks + pt) / 8f, 0f, 1f));
                if (a > 8) {
                    g.pose().pushPose();
                    g.pose().translate(width / 2f, height - bar - 20f, 0f);
                    g.pose().scale(1.5f, 1.5f, 1f);
                    g.drawCenteredString(font, title, 0, 0, (a << 24) | 0xFFFFFF);
                    g.pose().popPose();
                }
            }
            Component hint = Component.translatableWithFallback("hud.skyforce.cinema.skip", "%s: skip",
                    mc.options.keyShift.getTranslatedKeyMessage());
            int x = width - font.width(hint) - 8;
            int y = height - bar + Math.max(2, (bar - font.lineHeight) / 2);
            g.drawString(font, hint, x, Math.min(y, height - font.lineHeight - 2), (Math.round(alpha * 0.7f) << 24) | 0xBBBBBB, false);
        }
    }

    private static void fill(GuiGraphics g, int width, int height, int rgb, float alpha) {
        int a = Math.round(Mth.clamp(alpha, 0f, 1f) * 255f);
        if (a <= 0) return;
        g.fill(0, 0, width, height, (a << 24) | (rgb & 0xFFFFFF));
    }

    /**
     * The camera entity. Vanilla's Camera eases its height toward the entity's eye height over a few ticks: with the
     * player's standing eye height there is nothing to ease when the view switches to it and back.
     */
    private static final class CameraMarker extends Marker {
        static final float EYE = 1.62f;

        CameraMarker(Level level) {
            super(EntityType.MARKER, level);
        }

        @Override
        protected float getEyeHeight(Pose pose, EntityDimensions dimensions) {
            return EYE;
        }
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }

    private CinematicDirector() {}
}
