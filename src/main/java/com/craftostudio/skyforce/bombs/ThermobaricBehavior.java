package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.config.SkyConfig;
import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import org.jetbrains.annotations.Nullable;

/**
 * Thermobaric bomb: a fuel-air cloud for 1 s (clients), then ignition: a pressure blast with no line of sight check (it
 * hurts behind thin walls), a small crater, and every weak block (glass, leaves, wool, plants) blown away further out.
 */
final class ThermobaricBehavior extends BombBehavior {
    static final int IGNITE = 20;
    private static final float CORE_RADIUS = 5.0f;

    private final Crater core;
    private final Crater weak;

    ThermobaricBehavior(BombEffectEntity fx) {
        super(fx);
        core = new Crater(centerPos(), SkyConfig.scaled(CORE_RADIUS), 1.0); // V5: explosionScale
        weak = new Crater(centerPos(), fx.getRadius() * 0.8f, 1.0, ThermobaricBehavior::isWeak);
    }

    /** Blown away by the pressure wave: glass, panes, leaves, wool, plants and other replaceable blocks (not fluids). */
    static boolean isWeak(BlockState state) {
        return state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.WOOL) || state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        float r = radius();
        if (age == 0) fx.sound(level, c, SkySounds.SMOKE_HISS.get(), 3.0f, 0.7f, 120.0);
        if (age == IGNITE) {
            fx.sound(level, c, SkySounds.THERMOBARIC_BLAST.get(), 10.0f, 1.0f, 400.0);
            fx.sound(level, c, SkySounds.BIG_EXPLOSION.get(), 6.0f, 0.8f, 0.0);
            fx.startPhase(level, c);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null || age < IGNITE) return;
        if (age == IGNITE) {
            BlastShock.apply(level, c, owner, 2.5 * r, 0.7f);
            for (Entity e : BombRules.targets(level, fx, blast, c, r, e -> true)) {
                double d = BombRules.distToBox(c, e.getBoundingBox());
                float damage = 6.0f + 40.0f * (float) Math.pow(Math.max(0.0, 1.0 - d / r), 0.7);
                if (!BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, damage)) continue;
                if (d < r * 0.5) e.setSecondsOnFire(6);
                BombRules.push(e, away(c, e).scale(1.8 * (1.0 - d / r)).add(0.0, 0.5, 0.0));
            }
        }
        float front = (age - IGNITE + 1) * 3.0f;
        core.step(level, fx, owner, front, BombRules.blocksAllowed());
        weak.step(level, fx, owner, front, BombRules.blocksAllowed());
    }

    @Override
    boolean finished(int age) {
        return age >= IGNITE + 30 && (fx.isDisarmed() || core.done() && weak.done());
    }

    @Override
    void save(CompoundTag tag) {
        core.save(tag, "Core");
        weak.save(tag, "Weak");
    }

    @Override
    void load(CompoundTag tag) {
        core.load(tag, "Core");
        weak.load(tag, "Weak");
    }
}
