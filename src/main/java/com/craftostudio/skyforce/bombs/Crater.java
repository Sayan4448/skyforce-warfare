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
 * no owner, a vetoed bomb or block breaking disabled in the config = no crater. Blast-proof blocks
 * ({@link BombRules#blastProof}: obsidian, reinforced deepslate...) stay, except in a {@link #nuclear()} crater.
 */
final class Crater {
    private final BlockPos center;
    private final int shells;
    /** The crater holds the offsets with dx² + dz² + k2·dy² &lt; r2 (shells 0 .. shells - 1 of the cursor). */
    private final long r2;
    private final double k2;
    private final EllipsoidCursor cursor;
    private final Predicate<BlockState> filter;
    /** Only part of the blocks go (filter): their neighbours stay, so every removal updates them. */
    private final boolean partial;
    private boolean nuclear;
    private boolean done;
    /** V9: surface blocks of the rim still to throw ({@link FlyingBlocks}); not saved. */
    private int debris;

    /** @param squash horizontal / vertical radius ratio (1 = ball) */
    Crater(BlockPos center, float radius, double squash, Predicate<BlockState> filter) {
        this(center, radius, squash, filter, true);
    }

    Crater(BlockPos center, float radius, double squash) {
        this(center, radius, squash, state -> true, false);
    }

    private Crater(BlockPos center, float radius, double squash, Predicate<BlockState> filter, boolean partial) {
        this.center = center;
        this.shells = Math.max(1, (int) Math.ceil(radius));
        this.r2 = (long) shells * shells;
        double k = Math.max(1.0, squash); // as the cursor
        this.k2 = k * k;
        this.cursor = new EllipsoidCursor(squash);
        this.filter = filter;
        this.partial = partial;
        this.debris = partial ? 0 : Math.min(96, shells * 3);
    }

    /** The nuke's crater: blast-proof blocks go too (still not unbreakable ones such as bedrock). */
    Crater nuclear() {
        nuclear = true;
        return this;
    }

    /**
     * True if one of the 6 neighbours of this offset is outside the crater, so the block there needs neighbour and
     * shape updates (fluids flow in, sand falls, torches drop). Exact for any squash: a flattened crater's floor and
     * ceiling span several shells per block of height.
     */
    private boolean rim(int dx, int dy, int dz) {
        long x2 = (long) dx * dx, z2 = (long) dz * dz;
        long ax = Math.abs(dx) + 1L, az = Math.abs(dz) + 1L, ay = Math.abs(dy) + 1L;
        double v2 = k2 * dy * dy;
        return ax * ax + z2 + v2 >= r2 || x2 + az * az + v2 >= r2 || x2 + z2 + k2 * ay * ay >= r2;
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
            if (!nuclear && BombRules.blastProof(state)) return;
            if (!BombRules.mayEdit(level, pos, state, owner, fake)) return;
            boolean rim = partial || rim(dx, dy, dz);
            if (rim && debris > 0 && dy >= 0 && level.random.nextInt(4) == 0 && level.getBlockState(pos.above()).isAir()
                    && BombBehavior.solid(level, pos, state)
                    && FlyingBlocks.launch(level, pos, state, net.minecraft.world.phys.Vec3.atCenterOf(center), owner.getUUID())) {
                debris--;
                return;
            }
            BombRules.remove(level, pos, state, rim ? BombRules.RIM_FLAGS : BombRules.INNER_FLAGS);
        });
        BlockBudget.spend(spent);
        if (cursor.doneBelow(shells)) {
            done = true;
            Collapse.watch(level, center, shells, (int) Math.ceil(shells / Math.sqrt(k2)) + 2, Math.min(48, shells + 8), owner.getUUID());
        }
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
