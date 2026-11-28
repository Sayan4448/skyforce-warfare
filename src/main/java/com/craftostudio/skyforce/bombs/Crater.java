package com.craftostudio.skyforce.bombs;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayer;

import java.util.function.Predicate;

/**
 * A crater carved shell by shell from the centre (sphere, or a flattened ellipsoid), never past a moving front, within
 * the shared {@link BlockBudget}, with the per-block protection checks of {@link BombRules}. No drops. Fails closed:
 * no owner, a vetoed bomb or block breaking disabled in the config = no crater.
 */
final class Crater {
    private final BlockPos center;
    private final int shells;
    private final EllipsoidCursor cursor;
    private final Predicate<BlockState> filter;
    private boolean done;

    /** @param squash horizontal / vertical radius ratio (1 = ball) */
    Crater(BlockPos center, float radius, double squash, Predicate<BlockState> filter) {
        this.center = center;
        this.shells = Math.max(1, (int) Math.ceil(radius));
        this.cursor = new EllipsoidCursor(squash);
        this.filter = filter;
    }

    Crater(BlockPos center, float radius, double squash) {
        this(center, radius, squash, state -> true);
    }

    boolean done() {
        return done;
    }

    /**
     * Carves the shells inside {@code front} (blocks from the centre, horizontally).
     * @param allowed the config allows this bomb to break blocks
     */
    void step(ServerLevel level, BombEffectEntity fx, ServerPlayer owner, float front, boolean allowed) {
        if (done) return;
        if (!allowed || owner == null || fx.isDisarmed()) {
            done = true;
            return;
        }
        int maxShell = Math.min(shells, (int) Math.ceil(front));
        int budget = BlockBudget.left();
        if (maxShell <= 0 || budget <= 0) return;
        FakePlayer fake = BombRules.fake(level, owner); // once per tick, not per block
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int spent = cursor.advance(maxShell, budget, (dx, dy, dz, shell) -> {
            pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
            if (!level.isLoaded(pos)) return; // never loads chunks (getBlockState would)
            BlockState state = level.getBlockState(pos);
            if (!BombRules.breakable(level, pos, state) || !filter.test(state)) return;
            if (!BombRules.mayEdit(level, pos, state, owner, fake)) return;
            BombRules.remove(level, pos, state, shell >= shells - 2 ? BombRules.RIM_FLAGS : BombRules.INNER_FLAGS);
        });
        BlockBudget.spend(spent);
        if (cursor.doneBelow(shells)) done = true;
    }

    void save(CompoundTag tag, String key) {
        CompoundTag t = new CompoundTag();
        t.putInt("Shell", cursor.shell);
        t.putInt("Column", cursor.column);
        t.putBoolean("Done", done);
        tag.put(key, t);
    }

    void load(CompoundTag tag, String key) {
        if (!tag.contains(key)) return;
        CompoundTag t = tag.getCompound(key);
        cursor.shell = Math.max(0, t.getInt("Shell"));
        cursor.column = Math.max(0, t.getInt("Column"));
        done = t.getBoolean("Done");
    }
}
