package com.craftostudio.skyforce.guided.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.cinema.client.CinematicDirector;
import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.guided.CruiseControlMessage;
import com.craftostudio.skyforce.guided.CruiseMissileEntity;
import com.craftostudio.skyforce.guided.CruiseViewMessage;
import com.mojang.blaze3d.platform.InputConstants;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;

/**
 * The pilot's side of the cruise missile remote: camera in the nose of the {@link CruiseMissileEntity}, keyboard flight,
 * prediction (same scheme as weapon.client.TvMissileControl, V4 fixes kept).
 * <p>
 * Keys: forward / back (Z/S on AZERTY) pitch down / up, left / right (Q/D) turn, jump (Space) boost, F (primary fire
 * key) or right click detonate, sneak (Shift) abort (harmless self-destruct). Every client tick sends one input with a
 * sequence number; after the entity tick the missile copy is placed on the server's last state replayed with the inputs
 * the server has not applied yet (same {@link CruiseMissileEntity.Steer} code). The camera banks into turns and widens a
 * little while boosting. The player's body stays where it is (still vulnerable: the HUD flashes when it is hit); clicks
 * do not reach the world. When the flight ends the view comes back, with a short impact view when the server allows it
 * (outside the blast zone) and the client config CINEMATIC_SPACE is on.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CruiseMissileControl {
    private record Input(int seq, int flags) {}

    private static final int EXPECT_TICKS = 40;
    private static final int MAX_PENDING = 64;
    static final int LOST_SCREEN_TICKS = 30;
    /** ABORT is repeated this many ticks after leaving the camera (the server may drop one message). */
    private static final int ABORT_REPEATS = 10;

    private static int expectId = -1, expectLeft;
    @Nullable private static CruiseMissileEntity missile;
    private static int seq;
    private static final ArrayDeque<Input> PENDING = new ArrayDeque<>();
    private static boolean detonateQueued, abortQueued;
    private static int abortingId = -1, abortSeq, abortLeft;
    // Keys held at attach time (the right click that launched, a sneak) act only after being released once.
    private static boolean useHeld, fireHeld, sneakHeld, fireWas;
    /** The last missile flown, and how its flight ended (the end message may come before or after its removal). */
    private static int lastId = -1;
    private static int endedId = -1, endedEvent = -1;
    private static Vec3 endedPos = Vec3.ZERO, endedDir = Vec3.ZERO;
    private static float endedRadius;
    private static boolean endedView;

    // Read by the HUD and the renderer
    @Nullable static CruiseMissileEntity.Steer predicted;
    private static boolean boosting;
    static int lostTicks;
    static Component lostText = Component.empty();
    private static float roll, rollO, fovBoost, fovBoostO;

    /** Server says: this missile is yours; take its camera as soon as the client has it. */
    public static void expect(int missileId) {
        expectId = missileId;
        expectLeft = EXPECT_TICKS;
    }

    /** Server says how the flight of this missile ended (sent right before it is removed). */
    public static void ended(int missileId, int event, Vec3 pos, float radius, boolean view, Vec3 dir) {
        endedId = missileId;
        endedEvent = event;
        endedPos = pos;
        endedRadius = radius;
        endedView = view;
        endedDir = dir;
        if (missile == null && lastId == missileId) {
            // Removal already handled (packet order): correct the message and play the impact view now.
            lostText = reasonText(event);
            lostTicks = LOST_SCREEN_TICKS;
            afterFlight();
        }
    }

    /** True while the local player flies a cruise missile (its camera is on). */
    public static boolean piloting() {
        return missile != null;
    }

    @Nullable
    static CruiseMissileEntity missile() {
        return missile;
    }

    /** Boosting on the predicted state (renderer of the pilot's own copy). */
    public static boolean boosting() {
        return boosting;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) startTick();
        else predict();
    }

    private static void startTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (lostTicks > 0) lostTicks--;
        rollO = roll;
        fovBoostO = fovBoost;
        if (player == null || mc.level == null) {
            detach(null);
            expectId = -1;
            abortLeft = 0;
            return;
        }
        if (!mc.isPaused()) repeatAbort();
        if (missile == null && expectId >= 0) {
            Entity e = mc.level.getEntity(expectId);
            if (e instanceof CruiseMissileEntity m && m.isAlive() && m.pilotEntityId() == player.getId()) {
                attach(mc, m);
            } else if (--expectLeft <= 0) {
                expectId = -1;
            }
        }
        CruiseMissileEntity m = missile;
        if (m == null) {
            roll *= 0.6f;
            fovBoost *= 0.6f;
            return;
        }
        if (m.isRemoved() || mc.level.getEntity(m.getId()) != m) {
            detach(endedId == m.getId() ? reasonText(endedEvent) : reasonText(CruiseViewMessage.IMPACT));
            if (endedId == lastId) afterFlight();
            return;
        }
        // Dead, mounted, or something else took the camera (respawn, spectating): the flight ends, harmlessly.
        if (!player.isAlive() || player.isPassenger() || mc.getCameraEntity() != m) {
            queueAbort(m);
            detach(reasonText(CruiseViewMessage.SIGNAL_LOST));
            return;
        }
        // F also swaps hands in vanilla, and SkyKeys' own guard only runs aboard a vehicle.
        if (SkyKeys.FIRE_PRIMARY.getKey().equals(mc.options.keySwapOffhand.getKey())) {
            //noinspection StatementWithEmptyBody
            while (mc.options.keySwapOffhand.consumeClick()) {
            }
        }
        // The camera is not the player: vanilla stops reading his movement keys, but keeps his last impulse.
        player.xxa = 0.0f;
        player.zza = 0.0f;
        player.setJumping(false);
        if (mc.isPaused()) return; // singleplayer pause: the server does not step either

        int flags = 0;
        if (mc.screen == null) {
            if (mc.options.keyUp.isDown()) flags |= CruiseMissileEntity.PITCH_DOWN;
            if (mc.options.keyDown.isDown()) flags |= CruiseMissileEntity.PITCH_UP;
            if (mc.options.keyLeft.isDown()) flags |= CruiseMissileEntity.YAW_LEFT;
            if (mc.options.keyRight.isDown()) flags |= CruiseMissileEntity.YAW_RIGHT;
            if (mc.options.keyJump.isDown()) flags |= CruiseMissileEntity.BOOST;
            boolean fire = down(SkyKeys.FIRE_PRIMARY);
            if (!fire) fireHeld = false;
            if (fire && !fireWas && !fireHeld) detonateQueued = true;
            fireWas = fire;
            boolean sneak = mc.options.keyShift.isDown();
            if (!sneak) sneakHeld = false;
            else if (!sneakHeld) abortQueued = true;
            if (!mc.options.keyUse.isDown()) useHeld = false;
        }
        // Sticky one-shot commands: DETONATE rides on every message from the press until the missile is gone (the server
        // waits until it is armed); ABORT is repeated a few ticks after leaving the camera.
        if (detonateQueued) flags |= CruiseMissileEntity.DETONATE;
        if (abortQueued) flags |= CruiseMissileEntity.ABORT;
        seq++;
        NetworkHandler.sendToServer(new CruiseControlMessage(m.getId(), seq, flags));
        PENDING.add(new Input(seq, flags));
        while (PENDING.size() > MAX_PENDING) PENDING.poll();
        if (abortQueued) {
            queueAbort(m);
            detach(reasonText(CruiseViewMessage.ABORTED));
        }
    }

    /** Keeps sending ABORT for this missile a few ticks (the view is already back). */
    private static void queueAbort(CruiseMissileEntity m) {
        abortingId = m.getId();
        abortSeq = seq;
        abortLeft = ABORT_REPEATS;
    }

    private static void repeatAbort() {
        if (abortLeft <= 0) return;
        abortLeft--;
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(abortingId);
        if (!(e instanceof CruiseMissileEntity m) || m.isRemoved()) {
            abortLeft = 0;
            return;
        }
        NetworkHandler.sendToServer(new CruiseControlMessage(abortingId, ++abortSeq, CruiseMissileEntity.ABORT));
    }

    /** After the entity tick: server state + the inputs it has not applied yet = where the camera is. */
    private static void predict() {
        CruiseMissileEntity m = missile;
        if (m == null || Minecraft.getInstance().isPaused()) return;
        int ack = m.ackedSeq();
        while (!PENDING.isEmpty() && PENDING.peek().seq() <= ack) PENDING.poll();
        CruiseMissileEntity.Steer s = m.syncedSteer();
        Vec3 pos = m.getPositionCodec().decode(0L, 0L, 0L); // last position the server sent
        boolean boost = m.syncedBoosting();
        for (Input in : PENDING) {
            boost = s.boosts(in.flags());
            s.apply(in.flags());
            pos = pos.add(s.velocity());
        }
        boosting = boost;
        m.applyPrediction(pos, s, boost);
        predicted = s;
        roll = Mth.clamp(-s.yawRate * 5.0f, -18.0f, 18.0f);
        fovBoost += ((boost ? 1.0f : 0.0f) - fovBoost) * 0.15f;
    }

    private static void attach(Minecraft mc, CruiseMissileEntity m) {
        missile = m;
        lastId = m.getId();
        m.clientPiloted = true;
        expectId = -1;
        seq = m.ackedSeq();
        PENDING.clear();
        detonateQueued = false;
        abortQueued = false;
        useHeld = mc.options.keyUse.isDown();
        fireHeld = down(SkyKeys.FIRE_PRIMARY);
        fireWas = fireHeld;
        sneakHeld = mc.options.keyShift.isDown();
        lostTicks = 0;
        predicted = m.syncedSteer();
        if (CinematicDirector.active()) CinematicDirector.stop(); // the nose camera wins
        mc.setCameraEntity(m);
    }

    private static void detach(@Nullable Component reason) {
        Minecraft mc = Minecraft.getInstance();
        if (missile != null) {
            missile.clientPiloted = false;
            missile = null;
            if (reason != null) {
                lostText = reason;
                lostTicks = LOST_SCREEN_TICKS;
            }
        }
        PENDING.clear();
        detonateQueued = false;
        abortQueued = false;
        boosting = false;
        predicted = null;
        if (mc.player != null && mc.getCameraEntity() instanceof CruiseMissileEntity) mc.setCameraEntity(mc.player);
    }

    /** The view is back on the player: the impact view if the server allowed it and the config wants it. */
    private static void afterFlight() {
        if (endedEvent != CruiseViewMessage.IMPACT || !endedView) return;
        endedView = false; // once
        GuidedCinematics.cruiseImpact(endedPos, endedRadius, endedDir);
    }

    static Component reasonText(int event) {
        return switch (event) {
            case CruiseViewMessage.ABORTED -> Component.translatableWithFallback("hud.skyforce.cruise.aborted", "MISSION ABORTED");
            case CruiseViewMessage.SIGNAL_LOST -> Component.translatableWithFallback("hud.skyforce.cruise.signal_lost", "SIGNAL LOST");
            case CruiseViewMessage.OUT_OF_FUEL -> Component.translatableWithFallback("hud.skyforce.cruise.fuel", "OUT OF FUEL");
            case CruiseViewMessage.DUD -> Component.translatableWithFallback("hud.skyforce.cruise.dud", "HIT BEFORE ARMING: NO DETONATION");
            default -> Component.translatableWithFallback("hud.skyforce.cruise.impact", "TARGET HIT");
        };
    }

    /** Held: the KeyMapping (active aboard skyforce vehicles only) or the physical key it is bound to. */
    static boolean down(KeyMapping key) {
        if (key.isDown()) return true;
        if (key.isUnbound()) return false;
        InputConstants.Key k = key.getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (k.getType()) {
            case KEYSYM -> InputConstants.isKeyDown(window, k.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, k.getValue()) == GLFW.GLFW_PRESS;
            default -> false;
        };
    }

    // ---- view ----------------------------------------------------------------------------------------

    /** Banks into turns (normal priority: after the cinema and ground cameras, which do not run meanwhile). */
    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (missile == null) return;
        event.setRoll(event.getRoll() + Mth.lerp((float) event.getPartialTick(), rollO, roll));
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (missile == null) return;
        float k = Mth.lerp((float) event.getPartialTick(), fovBoostO, fovBoost);
        event.setFOV(event.getFOV() * (1.0 + 0.12 * k));
    }

    /** Clicks never reach the world while flying: right click detonates (once released after the launch click). */
    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (missile == null) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isUseItem() && !useHeld) {
            detonateQueued = true;
            useHeld = true;
        }
    }

    /** No hotbar scrolling into another item while flying. */
    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (missile != null) event.setCanceled(true);
    }

    /** No hand holding the remote over the missile camera. */
    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (missile != null) event.setCanceled(true);
    }

    /** The missile HUD draws its own reticle. */
    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre event) {
        if (missile != null && event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        detach(null);
        expectId = -1;
        lostTicks = 0;
        abortLeft = 0;
        lastId = -1;
        endedId = -1;
    }

    private CruiseMissileControl() {}
}
