package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.SkyForce;
import com.craftostudio.skyforce.ground.CoaxGun;
import com.craftostudio.skyforce.ground.GroundFireMessage;
import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import immersive_aircraft.cobalt.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/** Ground vehicle input (clicks become tank guns) and engine loops. */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GroundClientEvents {
    private static final int MOUNT_GRACE_TICKS = 10; // the right click that mounts the tank must not fire
    private static final Map<Integer, GroundEngineSound> ENGINES = new HashMap<>(); // entity id -> playing loop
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
        if (mc.level != null && mc.player != null && mc.level.getGameTime() % 5 == 0) {
            startEngineSounds(mc);
        }
        if (mc.player == null || !(mc.player.getVehicle() instanceof RhinoEntity tank) || tank.getGunner(0) != mc.player) {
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

    /** One engine loop per running vehicle near the player; loops stop themselves (engine off, far, removed). */
    private static void startEngineSounds(Minecraft mc) {
        ENGINES.values().removeIf(sound -> sound.isStopped() || !mc.getSoundManager().isActive(sound));
        AABB area = mc.player.getBoundingBox().inflate(GroundEngineSound.RANGE);
        for (GroundVehicleEntity vehicle : mc.level.getEntitiesOfClass(GroundVehicleEntity.class, area)) {
            if (vehicle.getEnginePower() > 0.01f && !ENGINES.containsKey(vehicle.getId())) {
                GroundEngineSound sound = new GroundEngineSound(vehicle);
                ENGINES.put(vehicle.getId(), sound);
                mc.getSoundManager().play(sound);
            }
        }
    }

    private GroundClientEvents() {}
}
