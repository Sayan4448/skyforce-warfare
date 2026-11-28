package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Seismic bomb: a 5 s earthquake. Creatures on the ground are shaken, thrown and hurt; 5 to 7 fissures run out from the
 * impact to R (18), 1-2 blocks wide and 2-3 deep (explosionsBreakBlocks), throwing rubble that vanishes when it lands
 * (falling blocks with no drop and no placement). Camera shake on clients.
 */
final class SeismicBehavior extends BombBehavior {
    static final int QUAKE_TICKS = 100;
    private static final int CRACK_TICKS = 60, MAX_RUBBLE = 40;
    private static final double STEP = 0.8;

    private final double[] angles;
    private final double[] progress;
    private final long seed;
    private int rubble;

    SeismicBehavior(BombEffectEntity fx) {
        super(fx);
        seed = fx.getUUID().getLeastSignificantBits();
        RandomSource random = RandomSource.create(seed);
        angles = new double[5 + random.nextInt(3)];
        for (int i = 0; i < angles.length; i++) angles[i] = (i + random.nextDouble() * 0.6) * Math.PI * 2.0 / angles.length;
        progress = new double[angles.length];
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        float r = radius();
        if (age == 0) {
            fx.sound(level, c, SkySounds.QUAKE_RUMBLE.get(), 8.0f, 1.0f, 400.0);
            fx.sound(level, c, SoundEvents.GENERIC_EXPLODE, 4.0f, 0.5f, 0.0);
        } else if (age == 50) {
            fx.sound(level, c, SkySounds.QUAKE_RUMBLE.get(), 6.0f, 0.8f, 200.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null || age >= QUAKE_TICKS) return;
        if (age % 10 == 0) shake(level, blast, owner, c, r);
        if (BombRules.blocksAllowed() && age < CRACK_TICKS) crack(level, owner, c, r, age);
    }

    /** Creatures standing in the area: hurt, tossed about and slowed down. */
    private void shake(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 c, float r) {
        RandomSource random = level.getRandom();
        for (Entity e : BombRules.targets(level, fx, blast, c, r, e -> e.onGround() || e instanceof LivingEntity)) {
            double d = BombRules.distToBox(c, e.getBoundingBox());
            if (!BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, 2.0f + 3.0f * (float) (1.0 - d / r))) continue;
            BombRules.push(e, new Vec3((random.nextDouble() - 0.5) * 0.3, 0.25 + random.nextDouble() * 0.15, (random.nextDouble() - 0.5) * 0.3));
            if (e instanceof LivingEntity living) living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1), owner);
        }
    }

    /** Runs every fissure a bit further (all reach R at CRACK_TICKS). */
    private void crack(ServerLevel level, ServerPlayer owner, Vec3 c, float r, int age) {
        double head = r * Math.min(1.0, (age + 1) / (double) CRACK_TICKS);
        FakePlayer fake = BombRules.fake(level, owner);
        RandomSource random = level.getRandom();
        for (int i = 0; i < angles.length; i++) {
            while (progress[i] + STEP <= head && BlockBudget.left() > 32) {
                progress[i] += STEP;
                double s = progress[i];
                double jitter = Math.sin(s * 0.7 + seed % 13 + i * 2.1) * 1.2;
                double ca = Math.cos(angles[i]), sa = Math.sin(angles[i]);
                double x = c.x + ca * s - sa * jitter, z = c.z + sa * s + ca * jitter;
                int depth = s < r * 0.5 ? 3 : 2;
                fissure(level, owner, fake, random, Mth.floor(x), Mth.floor(c.y), Mth.floor(z), depth);
                if (random.nextBoolean()) fissure(level, owner, fake, random, Mth.floor(x - sa), Mth.floor(c.y), Mth.floor(z + ca), depth - 1);
            }
        }
    }

    /** Opens one fissure column: removes its top {@code depth} blocks, sometimes throwing one as rubble. */
    private void fissure(ServerLevel level, ServerPlayer owner, FakePlayer fake, RandomSource random, int x, int cy, int z, int depth) {
        BlockPos top = topSolid(level, x, z, cy + 4, cy - 6);
        BlockBudget.spend(10);
        if (top == null) return;
        BlockPos.MutableBlockPos pos = top.mutable();
        for (int k = 0; k < depth; k++, pos.move(0, -1, 0)) {
            BlockState state = level.getBlockState(pos);
            if (!BombRules.breakable(level, pos, state) || BombRules.blastProof(state) || !BombRules.mayEdit(level, pos, state, owner, fake)) return;
            BlockBudget.spend(4);
            if (k == 0 && rubble < MAX_RUBBLE && !state.hasBlockEntity() && state.getFluidState().isEmpty() && random.nextFloat() < 0.35f) {
                FallingBlockEntity block = FallingBlockEntity.fall(level, pos.immutable(), state);
                block.disableDrop();    // vanishes when it lands: nothing placed, nothing dropped
                block.dropItem = false;
                block.setDeltaMovement((random.nextDouble() - 0.5) * 0.2, 0.35 + random.nextDouble() * 0.25, (random.nextDouble() - 0.5) * 0.2);
                block.hasImpulse = true;
                rubble++;
                continue;
            }
            if (k == 0) level.levelEvent(2001, pos, Block.getId(state)); // crumbling particles and sound
            BombRules.remove(level, pos, state, BombRules.RIM_FLAGS);
        }
    }

    @Override
    boolean finished(int age) {
        return age >= QUAKE_TICKS + 10;
    }

    @Override
    void save(CompoundTag tag) {
        tag.putInt("Rubble", rubble);
        for (int i = 0; i < progress.length; i++) tag.putDouble("Crack" + i, progress[i]);
    }

    @Override
    void load(CompoundTag tag) {
        rubble = tag.getInt("Rubble");
        for (int i = 0; i < progress.length; i++) progress[i] = tag.getDouble("Crack" + i);
    }
}
