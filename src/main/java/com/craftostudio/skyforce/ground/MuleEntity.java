package com.craftostudio.skyforce.ground;

import com.craftostudio.skyforce.registry.SkyItems;
import immersive_aircraft.item.upgrade.VehicleStat;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

/** Jeep: fast, steering scales with speed, light drift, driver + passenger, no fuel. */
public class MuleEntity extends GroundVehicleEntity {
    /** Front wheel steering for the renderer, -1..1 (+1 = left), on every side. */
    public float steerVisual, prevSteerVisual;

    public MuleEntity(EntityType<? extends MuleEntity> type, Level level) {
        super(type, level);
    }

    @Override
    public Item asItem() {
        return SkyItems.MULE.get();
    }

    @Override
    protected float lateralGrip() {
        return 0.6f; // a bit of drift
    }

    // No turning in place; the sign flips automatically in reverse.
    @Override
    protected float steer(float input, double forwardSpeed) {
        return steerScale(forwardSpeed) * input;
    }

    private float steerScale(double forwardSpeed) {
        return getProperties().get(VehicleStat.YAW_SPEED) * (float) Mth.clamp(forwardSpeed / 0.25, -1.0, 1.0);
    }

    // Wheel contact points (V1 contract §4, x S): (±0.85, 0, ±1.15)
    @Override
    protected float tiltHalfLength() {
        return GroundScale.JEEP * 1.15f;
    }

    @Override
    protected float tiltHalfWidth() {
        return GroundScale.JEEP * 0.85f;
    }

    @Override
    public double getZoom() {
        return GroundScale.JEEP * 2.0;
    }

    // open jeep: just above the occupants' heads
    @Override
    public double cameraPivotHeight() {
        return getBbHeight() + 1.0;
    }

    @Override
    public void tick() {
        super.tick();

        // The driver sees its own input; everyone else derives the steering from the yaw rate.
        float target;
        if (isControlledByLocalInstance() && isVehicle()) {
            target = steerInput;
        } else {
            float scale = steerScale(travelled - prevTravelled);
            float yawRate = Mth.wrapDegrees(getYRot() - yRotO);
            target = Math.abs(scale) > 0.2f ? Mth.clamp(-yawRate / scale, -1.0f, 1.0f) : steerVisual * 0.9f;
        }
        prevSteerVisual = steerVisual;
        steerVisual += (target - steerVisual) * 0.5f;
    }
}
