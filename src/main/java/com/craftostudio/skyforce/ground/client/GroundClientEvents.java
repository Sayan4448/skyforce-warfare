package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.CoaxGun;
import com.craftostudio.skyforce.ground.GroundFireMessage;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ground vehicle input (clicks become tank guns) and engine loops. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GroundClientEvents {
    private static final int MOUNT_GRACE_TICKS = 10; // the right click that mounts the tank must not fire
    private static final Map<Integer, GroundEngineSound> ENGINES = new HashMap<>(); // entity id -> playing loop
    /** Engine loops stream; Minecraft has about 8 streaming channels, shared with music, jukeboxes and the orbital dome. */
    private static final int MAX_ENGINE_LOOPS = 4;
    private static int ridingTicks, cannonRequestCooldown, mgCooldown;

    /** Driving one of our vehicles, or manning the tank: clicks never break blocks, hit or use items. */
    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Player player = Minecraft.getInstance().player;
        if (event.isPickBlock() || player == null || !(player.getVehicle() instanceof GroundVehicleEntity vehicle)) {
            return;
        }
        if (vehicle.getControllingPassenger() == player || vehicle instanceof RhinoEntity && vehicle.getGunner(0) == player) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (cannonRequestCooldown > 0) cannonRequestCooldown--;
        if (mgCooldown > 0) mgCooldown--;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            ENGINES.clear(); // left the world: drop the loops and the old vehicles (and their level) they hold
            ridingTicks = 0;
            return;
        }
        if (mc.level.getGameTime() % 5 == 0) {
            startEngineSounds(mc);
        }
        if (!(mc.player.getVehicle() instanceof RhinoEntity tank) || tank.getGunner(0) != mc.player) {
            ridingTicks = 0;
            return;
        }
        if (++ridingTicks < MOUNT_GRACE_TICKS || mc.screen != null) {
            return;
        }
        // The server re-checks gunner, reload, ammo and aims from the turret; these timers only limit traffic.
        if (mc.options.keyAttack.isDown() && tank.reload <= 0 && cannonRequestCooldown <= 0) {
            NetworkHandler.sendToServer(new GroundFireMessage(true));
            cannonRequestCooldown = 10;
        }
        if (mc.options.keyUse.isDown() && mgCooldown <= 0) {
            NetworkHandler.sendToServer(new GroundFireMessage(false));
            mgCooldown = CoaxGun.INTERVAL;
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
