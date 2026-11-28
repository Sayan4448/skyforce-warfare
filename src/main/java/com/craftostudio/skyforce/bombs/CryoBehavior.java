package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Cryo bomb: a frost front out to R (12) in half a second. Water freezes to ice, fires go out, snow covers the ground
 * (explosionsBreakBlocks); creatures are frozen (frost overlay and freezing damage), slowed down and weakened for 8 s.
 */
final class CryoBehavior extends BombBehavior {
    private static final int FRONT_TICKS = 10, CHILL_TICKS = 160, COLUMNS_PER_TICK = 60;

    private final Wave wave = new Wave();
    private final DiscCursor disc;

    CryoBehavior(BombEffectEntity fx) {
        super(fx);
        disc = new DiscCursor(fx.getRadius());
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        float r = radius();
        if (age == 0) {
            fx.sound(level, c, SkySounds.CRYO_FREEZE.get(), 6.0f, 1.0f, 240.0);
            fx.sound(level, c, SoundEvents.GLASS_BREAK, 4.0f, 0.6f, 0.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;
        float front = r * Math.min(1.0f, (age + 1) / (float) FRONT_TICKS);
        if (age <= FRONT_TICKS + 1) {
            wave.step(level, fx, blast, c, front, (e, d) -> {
                if (chill(owner, e)) BombRules.hurt(level, BombRules.Kind.FREEZE, fx, e, owner, 4.0f);
            });
        }
        if (age > FRONT_TICKS && age % 10 == 0 && age <= CHILL_TICKS) {
            for (Entity e : BombRules.targets(level, fx, blast, c, r, e -> e instanceof LivingEntity)) {
                if (chill(owner, e) && age % 40 == 0) BombRules.hurt(level, BombRules.Kind.FREEZE, fx, e, owner, 2.0f);
            }
        }
        if (BombRules.blocksAllowed() && !disc.done() && BlockBudget.left() > 0) freeze(level, owner, c, front);
    }

    /** Frost overlay (and vanilla freezing damage while it lasts), slowness and mining fatigue; false if spared. */
    private boolean chill(ServerPlayer owner, Entity e) {
        if (!(e instanceof LivingEntity living) || !BombRules.mayAffect(owner, e)) return false;
        if (living.canFreeze()) living.setTicksFrozen(Math.max(living.getTicksFrozen(), living.getTicksRequiredToFreeze() + 60));
        living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2), owner);
        living.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 60, 1), owner);
        return true;
    }

    private void freeze(ServerLevel level, ServerPlayer owner, Vec3 c, float front) {
        FakePlayer fake = BombRules.fake(level, owner);
        int cx = Mth.floor(c.x), cy = Mth.floor(c.y), cz = Mth.floor(c.z);
        float r = radius();
        int spent = disc.advance(front, Math.min(COLUMNS_PER_TICK * 16, BlockBudget.left()),
                (dx, dz, dist) -> freezeColumn(level, owner, fake, cx + dx, cy, cz + dz, dist / r));
        BlockBudget.spend(spent);
    }

    /** Freezes the top of one column: water to ice (2 layers), fire out, snow on the ground. Returns the work spent. */
    private static int freezeColumn(ServerLevel level, ServerPlayer owner, FakePlayer fake, int x, int cy, int z, float f) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, cy + 6, z);
        if (!level.isLoaded(pos)) return 1;
        int work = 0;
        for (int y = cy + 6; y >= cy - 8; y--) {
            pos.setY(y);
            work++;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
                if (BombRules.mayEdit(level, pos, state, owner, fake)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), BombRules.RIM_FLAGS);
                continue;
            }
            if (state.is(Blocks.WATER) && state.getFluidState().is(FluidTags.WATER)) {
                for (int layer = 0; layer < 2; layer++, pos.setY(pos.getY() - 1)) {
                    BlockState water = level.getBlockState(pos);
                    if (!water.is(Blocks.WATER) || !BombRules.mayEdit(level, pos, water, owner, fake)) break;
                    level.setBlock(pos, Blocks.ICE.defaultBlockState(), BombRules.RIM_FLAGS);
                    work += 8;
                }
                return work;
            }
            if (!state.getFluidState().isEmpty() || state.canBeReplaced()) continue; // lava, plants: look below / skip
            BlockPos above = pos.above();
            BlockState air = level.getBlockState(above);
            if (air.isAir() && level.getRandom().nextFloat() < 0.85f) {
                int layers = f < 0.5f ? 2 : 1;
                BlockState snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
                if (snow.canSurvive(level, above) && BombRules.mayEdit(level, above, air, owner, fake)) {
                    level.setBlock(above, snow, BombRules.RIM_FLAGS);
                    work += 8;
                }
            }
            return work;
        }
        return work;
    }

    @Override
    boolean finished(int age) {
        return age > CHILL_TICKS && (fx.isDisarmed() || disc.done() || !BombRules.blocksAllowed());
    }
}
