package com.craftostudio.skyforce.cinema.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Where a cinematic shot puts the camera for one frame: position, Minecraft yaw/pitch (degrees), roll, vertical FOV. */
public final class CameraState {
    public double x, y, z;
    public float yaw, pitch, roll, fov = 70f;
    /** Last {@link #lookAt} point: the director aims at it again after it moved the camera out of the ground. */
    double lookX, lookY, lookZ;
    boolean looked;

    public CameraState pos(double x, double y, double z) {
        this.x = x;
        this.y = y;
        this.z = z;
        return this;
    }

    public CameraState pos(Vec3 p) {
        return pos(p.x, p.y, p.z);
    }

    /** Turns toward a point (yaw 0 = +Z, pitch > 0 = down, as Minecraft). */
    public CameraState lookAt(double tx, double ty, double tz) {
        lookX = tx;
        lookY = ty;
        lookZ = tz;
        looked = true;
        double dx = tx - x, dy = ty - y, dz = tz - z;
        double h = Math.sqrt(dx * dx + dz * dz);
        if (h < 1e-6 && Math.abs(dy) < 1e-6) return this;
        yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        pitch = (float) (-Mth.atan2(dy, h) * Mth.RAD_TO_DEG);
        return this;
    }

    public CameraState lookAt(Vec3 p) {
        return lookAt(p.x, p.y, p.z);
    }

    public CameraState fov(float fov) {
        this.fov = fov;
        return this;
    }

    public CameraState roll(float roll) {
        this.roll = roll;
        return this;
    }

    public Vec3 position() {
        return new Vec3(x, y, z);
    }

    public void reset() {
        x = y = z = 0;
        yaw = pitch = roll = 0f;
        fov = 70f;
    }
}
