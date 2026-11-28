package com.craftostudio.skyforce.ground.client;

import com.craftostudio.skyforce.ground.GroundVehicleEntity;
import com.craftostudio.skyforce.ground.RhinoEntity;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/**
 * Engine loop that follows a ground vehicle; louder and higher with speed.
 * The sounds stream (few channels), so a loop only lives while the engine runs near the listener.
 */
public class GroundEngineSound extends AbstractTickableSoundInstance {
    /** Start radius around the local player; loops stop a bit further out. */
    public static final double RANGE = 32.0;
    private static final double STOP_RANGE_SQR = (RANGE + 8.0) * (RANGE + 8.0);

    private final GroundVehicleEntity vehicle;
    private final float topSpeed, basePitch;
    private int idleTicks;

    public GroundEngineSound(GroundVehicleEntity vehicle) {
        super(vehicle instanceof RhinoEntity ? SkySounds.TANK_ENGINE.get() : SkySounds.CAR_ENGINE.get(),
                SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        boolean tank = vehicle instanceof RhinoEntity;
        topSpeed = tank ? 0.4f : 1.0f;
        basePitch = tank ? 0.7f : 0.8f;
        looping = true;
        delay = 0;
        volume = 0.0f;
        x = vehicle.getX();
        y = vehicle.getY();
        z = vehicle.getZ();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        float power = vehicle.getEnginePower();
        idleTicks = power < 0.01f ? idleTicks + 1 : 0;
        LocalPlayer player = Minecraft.getInstance().player;
        if (vehicle.isRemoved() || idleTicks > 20 || player == null || player.distanceToSqr(vehicle) > STOP_RANGE_SQR) {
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
