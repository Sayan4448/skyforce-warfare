package com.craftostudio.skyforce.weapon;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Last two flight directions of a projectile, so the renderer can point its nose along the velocity smoothly. */
public final class FlightDir {
    @Nullable private Vec3 prev;
    @Nullable private Vec3 current;

    public void update(Vec3 velocity) {
        prev = current;
        if (velocity.lengthSqr() > 1.0e-5) current = velocity.normalize();
        if (prev == null) prev = current;
    }

    /** Interpolated unit direction, or null before the first known velocity. */
    @Nullable
    public Vec3 get(float partialTick) {
        if (current == null || prev == null) return current;
        Vec3 d = prev.lerp(current, partialTick);
        return d.lengthSqr() < 1.0e-6 ? current : d.normalize();
    }
}
