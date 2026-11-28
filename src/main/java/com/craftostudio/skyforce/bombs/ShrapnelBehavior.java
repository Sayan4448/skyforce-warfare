package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * Shrapnel bomb: bursts 2.5 blocks above the impact into fragments. Every creature in a wide radius (R, 18) with a clear
 * line from the burst takes heavy damage (nearest first, at most {@link #MAX_HITS} line checks); no block damage.
 */
final class ShrapnelBehavior extends BombBehavior {
    static final double BURST_HEIGHT = 2.5;
    private static final int MAX_HITS = 64;

    ShrapnelBehavior(BombEffectEntity fx) {
        super(fx);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        if (age != 0) return;
        Vec3 burst = center().add(0.0, BURST_HEIGHT, 0.0);
        float r = radius();
        fx.sound(level, burst, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 8.0f, 0.6f, 240.0);
        fx.sound(level, burst, SkySounds.BIG_EXPLOSION.get(), 5.0f, 1.3f, 240.0);
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;
        List<Entity> targets = BombRules.targets(level, fx, blast, burst, r, e -> true);
        targets.sort(Comparator.comparingDouble(e -> e.distanceToSqr(burst)));
        int checks = 0;
        for (Entity e : targets) {
            if (checks++ >= MAX_HITS) break;
            Vec3 aim = e.getBoundingBox().getCenter();
            HitResult hit = level.clip(new ClipContext(burst, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, fx));
            if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceToSqr(aim) > 1.0) continue; // behind cover
            double d = BombRules.distToBox(burst, e.getBoundingBox());
            float damage = 6.0f + 30.0f * (float) Math.max(0.0, 1.0 - d / r);
            if (BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, damage)) {
                BombRules.push(e, away(burst, e).scale(0.6 * (1.0 - d / r)));
            }
        }
    }

    @Override
    boolean finished(int age) {
        return age >= 5;
    }
}
