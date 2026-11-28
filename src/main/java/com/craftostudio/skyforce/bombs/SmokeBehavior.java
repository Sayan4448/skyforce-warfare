package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Smoke bomb: a big smoke screen (dome of radius R, 14) for 20 s. Harmless; missiles cannot lock on anything inside or
 * through it ({@link SmokeZones}). Registered again after a world reload.
 */
final class SmokeBehavior extends BombBehavior {
    static final int DURATION = SmokeZones.SMOKE_TICKS;

    private boolean registered;

    SmokeBehavior(BombEffectEntity fx) {
        super(fx);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        if (age == 0) fx.sound(level, c, SkySounds.SMOKE_HISS.get(), 5.0f, 1.0f, 200.0);
        else if (age == 140 || age == 280) fx.sound(level, c, SkySounds.SMOKE_HISS.get(), 2.0f, 0.8f, 0.0);
        if (!registered) {
            registered = true;
            SmokeZones.add(level, c.add(0.0, SmokeZones.LIFT, 0.0), radius() + 1.0, Math.max(1, DURATION - age));
        }
    }

    @Override
    boolean finished(int age) {
        return age >= DURATION;
    }
}
