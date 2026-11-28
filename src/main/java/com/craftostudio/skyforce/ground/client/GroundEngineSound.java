package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * Engine loop that follows a ground vehicle; louder and higher with speed.
 * The sounds stream (few channels), so a loop only lives while the engine runs where it can be heard.
 */
public class GroundEngineSound extends AbstractTickableSoundInstance {
    /** Minecraft's attenuation distance when sounds.json gives none. */
    private static final int DEFAULT_RANGE = 16;
    /** A loop starts inside its audible range and stops this much further out, so it does not restart at the edge. */
    private static final double STOP_MARGIN = 4.0;

    private final GroundVehicleEntity vehicle;
    private final float topSpeed, basePitch;
    private final double stopRangeSqr;
    private int idleTicks;

    public GroundEngineSound(GroundVehicleEntity vehicle) {
        super(engineSound(vehicle), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        boolean tank = vehicle instanceof RhinoEntity;
        topSpeed = tank ? 0.4f : 1.0f;
        basePitch = tank ? 0.7f : 0.8f;
        double stop = audibleRange(engineSound(vehicle)) + STOP_MARGIN;
        stopRangeSqr = stop * stop;
        looping = true;
        delay = 0;
        volume = 0.0f;
        x = vehicle.getX();
        y = vehicle.getY();
        z = vehicle.getZ();
    }

    public static SoundEvent engineSound(GroundVehicleEntity vehicle) {
        return vehicle instanceof RhinoEntity ? SkySounds.TANK_ENGINE.get() : SkySounds.CAR_ENGINE.get();
    }

    /**
     * Distance at which the loop fades to silence: the attenuation_distance of its sounds.json entry
     * (the volume never exceeds 1, so it is not scaled up). Follows sounds.json if that value changes.
     */
    public static double audibleRange(SoundEvent event) {
        WeighedSoundEvents events = Minecraft.getInstance().getSoundManager().getSoundEvent(event.getLocation());
        return events == null ? DEFAULT_RANGE : events.getSound(SoundInstance.createUnseededRandom()).getAttenuationDistance();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        float power = vehicle.getEnginePower();
        idleTicks = power < 0.01f ? idleTicks + 1 : 0;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (vehicle.isRemoved() || vehicle.level() != mc.level || idleTicks > 20 || player == null
                || player.distanceToSqr(vehicle) > stopRangeSqr) {
            stop();
            return;
        }
        x = vehicle.getX();
        y = vehicle.getY() + 1.0;
        z = vehicle.getZ();
        float speed = (float) Math.min(1.0, Math.hypot(vehicle.getX() - vehicle.xo, vehicle.getZ() - vehicle.zo) / topSpeed);
        volume = power * (0.45f + 0.55f * speed);
        pitch = basePitch + 0.55f * speed;
    }
}
