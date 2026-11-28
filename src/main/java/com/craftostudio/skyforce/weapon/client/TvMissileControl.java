package com.craftostudio.skyforce.weapon.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.client.SkyKeys;
import com.craftostudio.skyforce.weapon.TvMissileControlMessage;
import com.craftostudio.skyforce.weapon.TvMissileEntity;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;

/**
 * The pilot's side of the missile remote: camera on the {@link TvMissileEntity}, keyboard flight, prediction.
 * <p>
 * Keys: forward / back (Z/S on AZERTY) pitch down / up, left / right (Q/D) yaw, jump (Space) boost, F (primary fire key)
 * or right click detonate, sneak (Shift) leaves the camera (the missile flies straight on). Every client tick sends one
 * input with a sequence number; after the entity tick the missile copy is placed on the server's last state replayed with
 * the inputs the server has not applied yet (same {@link TvMissileEntity.Steer} code), so the camera is smooth and
 * stays on the server's trajectory. The player's body does not move meanwhile; clicks do not reach the world.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TvMissileControl {
    private record Input(int seq, int flags) {}

    private static final int EXPECT_TICKS = 40;
    private static final int MAX_PENDING = 64;
    static final int LOST_SCREEN_TICKS = 25;

    private static int expectId = -1, expectLeft;
    @Nullable private static TvMissileEntity missile;
    private static int seq;
    private static final ArrayDeque<Input> PENDING = new ArrayDeque<>();
    private static boolean detonateQueued, releaseQueued;
    /** RELEASE is repeated this many ticks after leaving the camera (the server may drop one message). */
    private static final int RELEASE_REPEATS = 10;
    private static int releasingId = -1, releaseSeq, releaseLeft;
    // Keys held at attach time (the right click that launched, a sneak) act only after being released once.
    private static boolean useHeld, fireHeld, sneakHeld, fireWas;

    // Read by the HUD
    static int predictedSteps;
    static boolean boosting;
    static int lostTicks;
    static Component lostText = Component.empty();

    /** Server says: this missile is yours; take its camera as soon as the client has it. */
    public static void expect(int missileId) {
        expectId = missileId;
        expectLeft = EXPECT_TICKS;
    }

    /** True while the local player flies a missile (its camera is on). */
    public static boolean piloting() {
        return missile != null;
    }

    @Nullable
    static TvMissileEntity missile() {
        return missile;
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
        if (player == null || mc.level == null) {
            detach(null);
            expectId = -1;
            releaseLeft = 0;
            return;
        }
        if (!mc.isPaused()) repeatRelease(mc);
        if (missile == null && expectId >= 0) {
            Entity e = mc.level.getEntity(expectId);
            if (e instanceof TvMissileEntity m && m.isAlive() && !m.released() && m.pilotEntityId() == player.getId()) {
                attach(mc, m);
            } else if (--expectLeft <= 0) {
                expectId = -1;
            }
        }
        TvMissileEntity m = missile;
        if (m == null) return;
        if (m.isRemoved() || mc.level.getEntity(m.getId()) != m) {
            detach(predictedSteps >= TvMissileEntity.LIFETIME_STEPS - 3
                    ? WeaponHud.text("hud.skyforce.tv.fuel", "OUT OF FUEL")
                    : WeaponHud.text("hud.skyforce.tv.impact", "IMPACT"));
            return;
        }
        if (m.released() || !player.isAlive() || player.isPassenger()) {
            detach(WeaponHud.text("hud.skyforce.tv.signal_lost", "SIGNAL LOST"));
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
            if (mc.options.keyUp.isDown()) flags |= TvMissileEntity.PITCH_DOWN;
            if (mc.options.keyDown.isDown()) flags |= TvMissileEntity.PITCH_UP;
            if (mc.options.keyLeft.isDown()) flags |= TvMissileEntity.YAW_LEFT;
            if (mc.options.keyRight.isDown()) flags |= TvMissileEntity.YAW_RIGHT;
            if (mc.options.keyJump.isDown()) flags |= TvMissileEntity.BOOST;
            boolean fire = WeaponInput.down(SkyKeys.FIRE_PRIMARY);
            if (!fire) fireHeld = false;
            if (fire && !fireWas && !fireHeld) detonateQueued = true;
            fireWas = fire;
            boolean sneak = mc.options.keyShift.isDown();
            if (!sneak) sneakHeld = false;
            else if (!sneakHeld) releaseQueued = true;
            if (!mc.options.keyUse.isDown()) useHeld = false;
        }
        // Sticky one-shot commands (V4): DETONATE rides on every message from the press until the missile is gone, so a
        // message dropped by the server's rate limit or queue cannot lose it; the server waits until the missile is armed.
        if (detonateQueued) flags |= TvMissileEntity.DETONATE;
        if (releaseQueued) flags |= TvMissileEntity.RELEASE;
        seq++;
        NetworkHandler.sendToServer(new TvMissileControlMessage(m.getId(), seq, flags));
        PENDING.add(new Input(seq, flags));
        while (PENDING.size() > MAX_PENDING) PENDING.poll();
        boosting = (flags & TvMissileEntity.BOOST) != 0;
        if (releaseQueued) {
            releasingId = m.getId();
            releaseSeq = seq;
            releaseLeft = RELEASE_REPEATS;
            detach(WeaponHud.text("hud.skyforce.tv.released", "CAMERA OFF: the missile flies on"));
        }
    }

    /** After leaving the camera: repeats RELEASE a few ticks until the server shows the missile released. */
    private static void repeatRelease(Minecraft mc) {
        if (releaseLeft <= 0) return;
        releaseLeft--;
        Entity e = mc.level.getEntity(releasingId);
        if (!(e instanceof TvMissileEntity m) || m.isRemoved() || m.released()) {
            releaseLeft = 0;
            return;
        }
        NetworkHandler.sendToServer(new TvMissileControlMessage(releasingId, ++releaseSeq, TvMissileEntity.RELEASE));
    }

    /** After the entity tick: server state + the inputs it has not applied yet = where the camera is. */
    private static void predict() {
        TvMissileEntity m = missile;
        if (m == null || Minecraft.getInstance().isPaused()) return;
        int ack = m.ackedSeq();
        while (!PENDING.isEmpty() && PENDING.peek().seq() <= ack) PENDING.poll();
        TvMissileEntity.Steer s = m.syncedSteer();
        Vec3 pos = m.getPositionCodec().decode(0L, 0L, 0L); // last position the server sent
        for (Input in : PENDING) {
            s.apply(in.flags());
            pos = pos.add(s.velocity());
        }
        m.applyPrediction(pos, s);
        predictedSteps = m.syncedSteps() + PENDING.size();
    }

    private static void attach(Minecraft mc, TvMissileEntity m) {
        missile = m;
        m.clientPiloted = true;
        expectId = -1;
        seq = m.ackedSeq();
        PENDING.clear();
        detonateQueued = false;
        releaseQueued = false;
        useHeld = mc.options.keyUse.isDown();
        fireHeld = WeaponInput.down(SkyKeys.FIRE_PRIMARY);
        fireWas = fireHeld;
        sneakHeld = mc.options.keyShift.isDown();
        lostTicks = 0;
        predictedSteps = m.syncedSteps();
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
        releaseQueued = false;
        boosting = false;
        if (mc.player != null && mc.getCameraEntity() instanceof TvMissileEntity) mc.setCameraEntity(mc.player);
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
        releaseLeft = 0;
    }

    private TvMissileControl() {}
}
