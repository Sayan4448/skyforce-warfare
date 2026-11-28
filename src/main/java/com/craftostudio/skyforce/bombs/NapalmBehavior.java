package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Napalm: a sheet of fire spreading to ~12 blocks in under a second, fire blocks on the ground (explosionsBreakBlocks),
 * creatures on it burn and take fire damage for 10 s; black smoke (clients).
 */
final class NapalmBehavior extends BombBehavior {
    private static final int SPREAD_TICKS = 16, BURN_TICKS = 200, COLUMNS_PER_TICK = 40;

    private final DiscCursor disc;

    NapalmBehavior(BombEffectEntity fx) {
        super(fx);
        disc = new DiscCursor(fx.getRadius());
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        if (age == 0) {
            fx.sound(level, c, SkySounds.BIG_EXPLOSION.get(), 4.0f, 1.2f, 240.0);
            fx.sound(level, c, SkySounds.NAPALM_BURN.get(), 5.0f, 1.0f, 200.0);
        } else if (age % 60 == 0 && age < BURN_TICKS) {
            fx.sound(level, c, SkySounds.NAPALM_BURN.get(), 4.0f, 0.9f + level.getRandom().nextFloat() * 0.2f, 0.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;
        float r = radius() * easeOut(age + 1, SPREAD_TICKS);

        if (age == 0) {
            for (Entity e : BombRules.targets(level, fx, blast, c, 4.0, e -> true)) {
                if (BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, 10.0f)) e.setSecondsOnFire(8);
            }
        }
        if (BombRules.blocksAllowed() && !disc.done() && BlockBudget.left() > 0) spreadFire(level, owner, c, r);
        if (age % 5 == 0 && age < BURN_TICKS) burn(level, blast, owner, c, r);
    }

    private void spreadFire(ServerLevel level, ServerPlayer owner, Vec3 c, float r) {
        FakePlayer fake = BombRules.fake(level, owner);
        int cx = Mth.floor(c.x), cy = Mth.floor(c.y), cz = Mth.floor(c.z);
        int spent = disc.advance(r, Math.min(COLUMNS_PER_TICK * 16, BlockBudget.left()), (dx, dz, dist) -> {
            if (level.getRandom().nextFloat() > 0.75f) return 1;
            BlockPos ground = topSolid(level, cx + dx, cz + dz, cy + 6, cy - 8);
            if (ground == null) return 14;
            BlockPos pos = ground.above();
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !state.canBeReplaced() || !BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)) return 14;
            if (BombRules.mayEdit(level, pos, state, owner, fake)) {
                level.setBlock(pos, BaseFireBlock.getState(level, pos), BombRules.RIM_FLAGS);
            }
            return 15;
        });
        BlockBudget.spend(spent);
    }

    /** Creatures on the burning sheet (within a few blocks of the ground): set on fire and burnt. */
    private void burn(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 c, float r) {
        List<Entity> targets = BombRules.targets(level, fx, blast, c, r + 1.0,
                e -> Math.abs(e.getY() - c.y) <= 4.0 && Math.hypot(e.getX() - c.x, e.getZ() - c.z) <= r + 1.0);
        for (Entity e : targets) {
            if (BombRules.hurt(level, BombRules.Kind.FIRE, fx, e, owner, 3.0f)) e.setSecondsOnFire(8);
        }
    }

    @Override
    boolean finished(int age) {
        return age >= BURN_TICKS + 10;
    }
}
