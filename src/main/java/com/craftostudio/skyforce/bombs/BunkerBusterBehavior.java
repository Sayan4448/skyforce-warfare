package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import com.craftostudio.skyforce.util.FarEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Bunker buster. V9: it first goes through whatever is soft along its fall (air, leaves, plants, snow, glass, water)
 * without counting it, then drills 14 to 19 blocks of solid ground (one per tick, a 3-block-wide bore) and explodes
 * down there: a crater 1.3x the bomb radius, heavy damage around the blast (no line of sight needed) and a column of
 * dust out of the entry hole. Stops early on unbreakable or blast-proof blocks (obsidian...), protected ground, or when
 * block breaking is disabled (then it blows where it hit).
 */
final class BunkerBusterBehavior extends BombBehavior {
    private static final int DELAY_AFTER_DRILL = 4;
    private static final float BLAST_RESISTANCE_STOP = BombRules.BLAST_PROOF; // its deep crater keeps that layer too
    /** Soft blocks are crossed several per tick, and the whole path is bounded. */
    private static final int SOFT_PER_TICK = 4, MAX_TRAVEL = 64, DUST_TICKS = 50;
    private static final float DEEP = 1.3f;

    private final int maxDepth;
    private final Vec3 dir;
    /** Blocks travelled along the fall, solid blocks drilled among them, and where the first solid one was. */
    private int travel, depth, entry = -1;
    private boolean drillDone;
    private int drillEnd = -1;
    @Nullable private Crater crater;

    BunkerBusterBehavior(BombEffectEntity fx) {
        super(fx);
        Vec3 d = fx.direction();
        if (d.y > -0.4) d = new Vec3(d.x * 0.5, -1.0, d.z * 0.5).normalize(); // a shallow hit still digs down
        dir = d;
        maxDepth = 14 + Math.floorMod(fx.getUUID().hashCode(), 6);
    }

    private Vec3 at(int travel) {
        return center().add(dir.scale(travel));
    }

    /** Crossed for free and never a reason to blow: no collision, or leaves, plants, snow, glass, wool. */
    private static boolean soft(ServerLevel level, BlockPos pos, BlockState state) {
        return !solid(level, pos, state) || ThermobaricBehavior.isWeak(state) || state.is(BlockTags.SNOW);
    }

    @Override
    void tick(ServerLevel level, @Nullable ServerPlayer owner, int age) {
        Vec3 c = center();
        if (age == 0) {
            fx.sound(level, c, SoundEvents.ANVIL_LAND, 3.0f, 0.5f, 120.0);
            fx.sound(level, c, SoundEvents.GENERIC_EXPLODE, 2.0f, 1.6f, 0.0);
        }
        Explosion blast = fx.armed(level, owner);
        if (blast == null || owner == null) return;
        if (!drillDone) {
            if (!BombRules.blocksAllowed() || !drill(level, owner)) {
                drillDone = true;
                drillEnd = age;
            }
            return;
        }
        int since = age - drillEnd - DELAY_AFTER_DRILL;
        if (crater == null && since >= 0) detonate(level, blast, owner, at(travel));
        if (crater != null) {
            crater.step(level, fx, owner, (since + 1) * 2.0f, BombRules.blocksAllowed());
            dust(level, since);
        }
    }

    /** Goes on along the fall: soft blocks for free, one solid block per tick; false when the drill stops here. */
    private boolean drill(ServerLevel level, ServerPlayer owner) {
        FakePlayer fake = BombRules.fake(level, owner);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int step = 0; step < SOFT_PER_TICK; step++) {
            if (depth >= maxDepth || travel >= MAX_TRAVEL) return false;
            if (!BlockBudget.take(20)) return true; // again next tick
            BlockPos centerPos = BlockPos.containing(at(travel + 1));
            if (!level.isLoaded(centerPos)) return false;
            BlockState centerState = level.getBlockState(centerPos);
            boolean soft = soft(level, centerPos, centerState);
            if (!soft && (centerState.getDestroySpeed(level, centerPos) < 0
                    || centerState.getBlock().getExplosionResistance() >= BLAST_RESISTANCE_STOP)) {
                return false; // bedrock, obsidian, reinforced blocks: the bomb stops and blows here
            }
            if (!centerState.isAir() && !BombRules.mayEdit(level, centerPos, centerState, owner, fake)) return false;
            int bore = soft ? 0 : 1; // soft: only the block in the way goes (a hole in the canopy, not a felled tree)
            for (int dx = -bore; dx <= bore; dx++) {
                for (int dy = -bore; dy <= bore; dy++) {
                    for (int dz = -bore; dz <= bore; dz++) {
                        if (dx * dx + dy * dy + dz * dz > 2) continue;
                        pos.set(centerPos.getX() + dx, centerPos.getY() + dy, centerPos.getZ() + dz);
                        if (!level.isLoaded(pos)) continue;
                        BlockState state = level.getBlockState(pos);
                        if (!BombRules.breakable(level, pos, state) || !state.getFluidState().isEmpty()
                                || state.getBlock().getExplosionResistance() >= BLAST_RESISTANCE_STOP) continue;
                        if (!BombRules.mayEdit(level, pos, state, owner, fake)) continue;
                        if (dx == 0 && dz == 0) level.levelEvent(2001, pos, Block.getId(state)); // break particles + sound
                        BombRules.remove(level, pos, state, BombRules.RIM_FLAGS);
                    }
                }
            }
            travel++;
            if (!soft) {
                if (entry < 0) entry = travel;
                depth++;
                return depth < maxDepth;
            }
        }
        return true;
    }

    private void detonate(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 p) {
        fx.sound(level, p, SkySounds.BIG_EXPLOSION.get(), 8.0f, 0.6f, 320.0);
        fx.sound(level, p, SoundEvents.GENERIC_EXPLODE, 6.0f, 0.5f, 0.0);
        fx.startPhase(level, p);
        float r = DEEP * radius() + 4.0f;
        for (Entity e : BombRules.targets(level, fx, blast, p, r, e -> true)) {
            double d = BombRules.distToBox(p, e.getBoundingBox());
            if (BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, 12.0f + 70.0f * (float) Math.max(0.0, 1.0 - d / r))) {
                BombRules.push(e, away(p, e).scale(2.0 * (1.0 - d / r)).add(0.0, 0.7, 0.0));
            }
        }
        crater = new Crater(BlockPos.containing(p), DEEP * radius(), 1.0);
    }

    /** Dust and smoke blown back out of the entry hole, rising for a couple of seconds (far players see the smoke). */
    private void dust(ServerLevel level, int since) {
        if (since < 0 || since > DUST_TICKS || since % 2 != 0) return;
        Vec3 hole = at(Math.max(0, entry));
        double h = Math.min(18.0, 2.0 + since * 0.6);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COARSE_DIRT.defaultBlockState()),
                hole.x, hole.y + h * 0.5, hole.z, 24, 1.0, h * 0.5, 1.0, 0.15);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, hole.x, hole.y + h * 0.5, hole.z, 10, 0.9, h * 0.5, 0.9, 0.02);
        FarEffects.particles(level, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, hole.x, hole.y + 1.0, hole.z, 3, 0.8, 0.5, 0.8, 0.04, 0.0, 256.0);
    }

    @Override
    boolean finished(int age) {
        return fx.isDisarmed() && age > 10 || crater != null && crater.done() && age > drillEnd + DELAY_AFTER_DRILL + DUST_TICKS;
    }

    @Override
    void save(CompoundTag tag) {
        tag.putInt("Depth", depth);
        tag.putInt("Travel", travel);
        tag.putInt("Entry", entry);
        tag.putBoolean("DrillDone", drillDone);
        tag.putInt("DrillEnd", drillEnd);
        if (crater != null) crater.save(tag, "Crater");
    }

    @Override
    void load(CompoundTag tag) {
        depth = Math.max(0, Math.min(maxDepth, tag.getInt("Depth")));
        travel = tag.contains("Travel") ? Math.max(0, Math.min(MAX_TRAVEL, tag.getInt("Travel"))) : depth; // V8 save
        entry = tag.contains("Entry") ? Math.min(travel, tag.getInt("Entry")) : -1;
        drillDone = tag.getBoolean("DrillDone");
        drillEnd = tag.contains("DrillEnd") ? tag.getInt("DrillEnd") : -1;
        if (tag.contains("Crater")) {
            crater = new Crater(BlockPos.containing(at(travel)), DEEP * radius(), 1.0);
            crater.load(tag, "Crater");
        }
    }
}
