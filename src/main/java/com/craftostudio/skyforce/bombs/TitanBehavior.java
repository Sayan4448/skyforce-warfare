package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Titan (MOAB style): a very wide blast. The shockwave runs out to 1.5 R (R ~16) in a second, flattening and throwing
 * everything; the crater is as wide as R but only R / 3 deep (a flattened ellipsoid carved behind the front).
 */
final class TitanBehavior extends BombBehavior {
    private static final int WAVE_TICKS = 20;
    private static final double SQUASH = 3.0;

    private final Wave wave = new Wave();
    private final Crater crater;

    TitanBehavior(BombEffectEntity fx) {
        super(fx);
        crater = new Crater(centerPos(), fx.getRadius(), SQUASH);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        float r = radius();
        if (age == 0) {
            fx.sound(level, c, SkySounds.THERMOBARIC_BLAST.get(), 12.0f, 0.7f, 480.0);
            fx.sound(level, c, SkySounds.BIG_EXPLOSION.get(), 8.0f, 0.6f, 320.0);
            fx.sound(level, c, SoundEvents.GENERIC_EXPLODE, 8.0f, 0.5f, 0.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;
        if (age == 0) BlastShock.apply(level, c, owner, 3.0 * r, 0.8f);
        float front = 1.5f * r * easeOut(age + 1, WAVE_TICKS);
        if (age <= WAVE_TICKS + 1) {
            wave.step(level, fx, blast, c, front, (e, d) -> {
                float damage = d <= 0.5 * r ? 80.0f : (float) Mth.lerp(Mth.clamp((d - 0.5 * r) / r, 0.0, 1.0), 50.0, 5.0);
                if (!BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, damage)) return;
                double strength = 3.5 * Math.max(0.0, 1.0 - d / (1.5 * r)) + 0.3;
                BombRules.push(e, away(c, e).multiply(1.0, 0.3, 1.0).scale(strength).add(0.0, 0.6, 0.0));
            });
        }
        crater.step(level, fx, owner, Math.min(r + 1.0f, front), BombRules.blocksAllowed());
    }

    @Override
    boolean finished(int age) {
        return age > WAVE_TICKS + 20 && (fx.isDisarmed() || crater.done());
    }

    @Override
    void save(CompoundTag tag) {
        crater.save(tag, "Crater");
    }

    @Override
    void load(CompoundTag tag) {
        crater.load(tag, "Crater");
    }
}
