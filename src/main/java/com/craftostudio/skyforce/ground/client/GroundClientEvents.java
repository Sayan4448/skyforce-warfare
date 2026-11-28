package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.ArtilleryShellEntity;
import com.craftostudio.skyforce.ground.GroundFireMessage;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.ground.HydreEntity;
import com.craftostudio.skyforce.ground.TaureauEntity;
import com.craftostudio.skyforce.ground.TurretVehicleEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Ground vehicle input (clicks become turret guns), Hydre lock tones, Taureau zoom and impact prediction, engine loops.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GroundClientEvents {
    private static final int MOUNT_GRACE_TICKS = 10; // the right click that mounts the vehicle must not fire
    private static final Map<Integer, GroundEngineSound> ENGINES = new HashMap<>(); // entity id -> playing loop
    /** Engine loops stream; Minecraft has about 8 streaming channels, shared with music, jukeboxes and the orbital dome. */
    private static final int MAX_ENGINE_LOOPS = 4;
    /** FOV multiplier at full zoom (Taureau, right click held), and the zoom change per tick. */
    private static final float ZOOM_FOV = 0.3f, ZOOM_STEP = 0.25f;
    private static final int LOCK_TONE_TICKS = 20; // lock_tone.ogg lasts 1 s: a steady tone while locked

    private static int ridingTicks, primaryCooldown, secondaryCooldown, lockToneTimer;
    private static boolean wasLocked;
    private static float zoom, prevZoom;
    /** Taureau gunner: where a shell fired now would land (read by the HUD). */
    @Nullable static ArtilleryShellEntity.Impact prediction;

    /** Driving one of our vehicles, or manning a turret: clicks never break blocks, hit or use items. */
    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Player player = Minecraft.getInstance().player;
        if (event.isPickBlock() || player == null || !(player.getVehicle() instanceof GroundVehicleEntity vehicle)) {
            return;
        }
        if (vehicle.getControllingPassenger() == player || vehicle instanceof TurretVehicleEntity && vehicle.getGunner(0) == player) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (primaryCooldown > 0) primaryCooldown--;
        if (secondaryCooldown > 0) secondaryCooldown--;
        prevZoom = zoom;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            ENGINES.clear(); // left the world: drop the loops and the old vehicles (and their level) they hold
            resetGunner();
            zoom = prevZoom = 0.0f;
            return;
        }
        if (mc.level.getGameTime() % 5 == 0) {
            startEngineSounds(mc);
        }
        boolean zooming = false;
        if (mc.player.getVehicle() instanceof TurretVehicleEntity vehicle && vehicle.getGunner(0) == mc.player) {
            zooming = gunnerTick(mc, vehicle);
        } else {
            resetGunner();
        }
        zoom = Mth.approach(zoom, zooming ? 1.0f : 0.0f, ZOOM_STEP);
    }

    private static void resetGunner() {
        ridingTicks = 0;
        prediction = null;
        wasLocked = false;
    }

    /** Returns whether the view should zoom. */
    private static boolean gunnerTick(Minecraft mc, TurretVehicleEntity vehicle) {
        prediction = vehicle instanceof TaureauEntity gun ? gun.predictImpact() : null;
        if (vehicle instanceof HydreEntity aa) {
            lockTones(mc, aa);
        } else {
            wasLocked = false;
        }
        if (++ridingTicks < MOUNT_GRACE_TICKS || mc.screen != null) {
            return false;
        }
        // The server re-checks gunner, rate, reload, ammo and aims from the turret; these timers only limit traffic.
        boolean secondary = mc.options.keyUse.isDown();
        trigger(vehicle, true, mc.options.keyAttack.isDown());
        if (vehicle.zoomsOnSecondary()) {
            return secondary;
        }
        trigger(vehicle, false, secondary);
        return false;
    }

    private static void trigger(TurretVehicleEntity vehicle, boolean primary, boolean held) {
        int interval = vehicle.triggerInterval(primary);
        if (!held || interval <= 0 || !vehicle.triggerReady(primary) || (primary ? primaryCooldown : secondaryCooldown) > 0) {
            return;
        }
        NetworkHandler.sendToServer(new GroundFireMessage(primary));
        if (primary) {
            primaryCooldown = interval;
        } else {
            secondaryCooldown = interval;
        }
    }

    /** Seeker growl while the radar builds a lock, then a steady lock tone. */
    private static void lockTones(Minecraft mc, HydreEntity aa) {
        boolean locked = aa.isLocked();
        if (locked) {
            if (!wasLocked || --lockToneTimer <= 0) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SkySounds.LOCK_TONE.get(), 1.0f, 0.9f));
                lockToneTimer = LOCK_TONE_TICKS;
            }
        } else if (aa.getLockTargetId() >= 0 && aa.getLockProgress() > 0 && mc.level.getGameTime() % 4 == 0) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_HAT, 1.8f));
        }
        wasLocked = locked;
    }

    /** Current zoom, 0..1, for the HUD. */
    static float zoom(float partialTick) {
        return Mth.lerp(partialTick, prevZoom, zoom);
    }

    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) {
            return;
        }
        float z = zoom((float) event.getPartialTick());
        if (z > 0.0f) {
            event.setFOV(event.getFOV() * Mth.lerp(z, 1.0f, ZOOM_FOV));
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getVehicle() instanceof TurretVehicleEntity) {
                TurretHud.capture(event);
            }
        }
    }

    /**
     * One engine loop per running vehicle within earshot of the player, nearest first, at most {@link #MAX_ENGINE_LOOPS}
     * (the vehicle the player rides always gets one). Loops stop themselves (engine off, out of earshot, removed).
     */
    private static void startEngineSounds(Minecraft mc) {
        SoundManager sounds = mc.getSoundManager();
        ENGINES.values().removeIf(sound -> sound.isStopped() || !sounds.isActive(sound));
        double reach = Math.max(GroundEngineSound.audibleRange(SkySounds.TANK_ENGINE.get()), GroundEngineSound.audibleRange(SkySounds.CAR_ENGINE.get()));
        AABB area = mc.player.getBoundingBox().inflate(reach);
        List<GroundVehicleEntity> candidates = mc.level.getEntitiesOfClass(GroundVehicleEntity.class, area, vehicle -> {
            double range = GroundEngineSound.audibleRange(GroundEngineSound.engineSound(vehicle));
            return vehicle.getEnginePower() > 0.01f && !ENGINES.containsKey(vehicle.getId())
                    && mc.player.distanceToSqr(vehicle) < range * range;
        });
        candidates.sort(Comparator.comparingDouble(mc.player::distanceToSqr));
        Entity ridden = mc.player.getVehicle();
        for (GroundVehicleEntity vehicle : candidates) {
            if (ENGINES.size() >= MAX_ENGINE_LOOPS && vehicle != ridden) {
                continue;
            }
            GroundEngineSound sound = new GroundEngineSound(vehicle);
            ENGINES.put(vehicle.getId(), sound);
            sounds.play(sound);
        }
    }

    private GroundClientEvents() {}
}
