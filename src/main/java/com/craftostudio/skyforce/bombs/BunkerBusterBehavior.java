package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.registry.SkySounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Bunker buster: drills 8 to 12 blocks along its fall (one block per tick, a 3-block-wide bore) and explodes down there:
 * crater of radius 7 and heavy damage around the blast (no line of sight needed). Stops early on unbreakable or
 * blast-proof blocks (obsidian...), protected ground, or when block breaking is disabled (then it blows at the surface).
 */
final class BunkerBusterBehavior extends BombBehavior {
    private static final int DELAY_AFTER_DRILL = 4;
    private static final float BLAST_RESISTANCE_STOP = BombRules.BLAST_PROOF; // its deep crater keeps that layer too

    private final int maxDepth;
    private final Vec3 dir;
    private int depth;
    private boolean drillDone;
    private int drillEnd = -1;
    @Nullable private Crater crater;

    BunkerBusterBehavior(BombEffectEntity fx) {
        super(fx);
        Vec3 d = fx.direction();
        if (d.y > -0.4) d = new Vec3(d.x * 0.5, -1.0, d.z * 0.5).normalize(); // a shallow hit still digs down
        dir = d;
        maxDepth = 8 + Math.floorMod(fx.getUUID().hashCode(), 5);
    }

    private Vec3 at(int depth) {
        return center().add(dir.scale(depth));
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
        if (crater == null && age >= drillEnd + DELAY_AFTER_DRILL) detonate(level, blast, owner, at(depth));
        if (crater != null) crater.step(level, fx, owner, (age - drillEnd - DELAY_AFTER_DRILL + 1) * 2.0f, BombRules.blocksAllowed());
    }

    /** One block deeper; false when the drill stops here. */
    private boolean drill(ServerLevel level, ServerPlayer owner) {
        if (depth >= maxDepth || !BlockBudget.take(20)) return depth < maxDepth;
        Vec3 next = at(depth + 1);
        BlockPos centerPos = BlockPos.containing(next);
        if (!level.isLoaded(centerPos)) return false;
        BlockState centerState = level.getBlockState(centerPos);
        if (!centerState.isAir() && (centerState.getDestroySpeed(level, centerPos) < 0
                || centerState.getBlock().getExplosionResistance() >= BLAST_RESISTANCE_STOP)) {
            return false; // bedrock, obsidian, reinforced blocks: the bomb stops and blows here
        }
        FakePlayer fake = BombRules.fake(level, owner);
        if (!centerState.isAir() && !BombRules.mayEdit(level, centerPos, centerState, owner, fake)) return false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx * dx + dy * dy + dz * dz > 2) continue;
                    pos.set(centerPos.getX() + dx, centerPos.getY() + dy, centerPos.getZ() + dz);
                    if (!level.isLoaded(pos)) continue;
                    BlockState state = level.getBlockState(pos);
                    if (!BombRules.breakable(level, pos, state) || state.getBlock().getExplosionResistance() >= BLAST_RESISTANCE_STOP) continue;
                    if (!BombRules.mayEdit(level, pos, state, owner, fake)) continue;
                    if (dx == 0 && dz == 0) level.levelEvent(2001, pos, Block.getId(state)); // break particles + sound
                    BombRules.remove(level, pos, state, BombRules.RIM_FLAGS);
                }
            }
        }
        depth++;
        return depth < maxDepth;
    }

    private void detonate(ServerLevel level, Explosion blast, ServerPlayer owner, Vec3 p) {
        fx.sound(level, p, SkySounds.BIG_EXPLOSION.get(), 8.0f, 0.6f, 320.0);
        fx.sound(level, p, SoundEvents.GENERIC_EXPLODE, 6.0f, 0.5f, 0.0);
        fx.startPhase(level, p);
        float r = radius() + 3.0f;
        for (Entity e : BombRules.targets(level, fx, blast, p, r, e -> true)) {
            double d = BombRules.distToBox(p, e.getBoundingBox());
            if (BombRules.hurt(level, BombRules.Kind.BLAST, fx, e, owner, 8.0f + 45.0f * (float) Math.max(0.0, 1.0 - d / r))) {
                BombRules.push(e, away(p, e).scale(1.5 * (1.0 - d / r)).add(0.0, 0.6, 0.0));
            }
        }
        crater = new Crater(BlockPos.containing(p), radius(), 1.0);
    }

    @Override
    boolean finished(int age) {
        return fx.isDisarmed() && age > 10 || crater != null && crater.done() && age > drillEnd + 30;
    }

    @Override
    void save(CompoundTag tag) {
        tag.putInt("Depth", depth);
        tag.putBoolean("DrillDone", drillDone);
        tag.putInt("DrillEnd", drillEnd);
        if (crater != null) crater.save(tag, "Crater");
    }

    @Override
    void load(CompoundTag tag) {
        depth = Math.max(0, Math.min(maxDepth, tag.getInt("Depth")));
        drillDone = tag.getBoolean("DrillDone");
        drillEnd = tag.contains("DrillEnd") ? tag.getInt("DrillEnd") : -1;
        if (tag.contains("Crater")) {
            crater = new Crater(BlockPos.containing(at(depth)), radius(), 1.0);
            crater.load(tag, "Crater");
        }
    }
}
