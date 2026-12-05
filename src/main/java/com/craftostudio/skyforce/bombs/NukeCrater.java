package com.craftostudio.skyforce.bombs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/**
 * V9 nuclear crater, carved column by column from ground zero outward behind the blast front, within the shared
 * {@link BlockBudget} and with the per-block checks of {@link BombRules} (same gates as {@link Crater}).
 * <ul>
 * <li>ragged outline: the edge radius wobbles with the direction (three sine lobes seeded by the bomb) and per column;</li>
 * <li>a bowl: deepest at the centre, a gentle slope up to the edge; everything above the floor goes, up to
 * {@link #CLEAR_UP} blocks over ground zero (less near the edge), so nothing is left standing or floating inside;</li>
 * <li>every floor block becomes scorched earth (basalt and embers at the centre, then gravel, tuff and ash, barren
 * dirt outside), and the band just outside the edge is scorched too: no ring of bare dirt, no black or green floor.</li>
 * </ul>
 * Blast-proof blocks go too (still not unbreakable ones such as bedrock). No drops.
 */
final class NukeCrater {
    static final int CLEAR_UP = 40;
    private static final int FLOOR_SEARCH = 6, MAX_THROWN = 200;
    /** Edge wobble (fraction of the radius) and how far outside the edge the ground is still scorched. */
    private static final float WOBBLE = 0.23f, BAND = 0.16f;

    private static final BlockState[] CORE = states(Blocks.SMOOTH_BASALT, Blocks.SMOOTH_BASALT, Blocks.SMOOTH_BASALT,
            Blocks.BASALT, Blocks.BASALT, Blocks.TUFF, Blocks.TUFF, Blocks.GRAVEL, Blocks.MAGMA_BLOCK);
    private static final BlockState[] MIDDLE = states(Blocks.GRAVEL, Blocks.GRAVEL, Blocks.TUFF, Blocks.TUFF,
            Blocks.SMOOTH_BASALT, Blocks.COARSE_DIRT, Blocks.COARSE_DIRT, Blocks.LIGHT_GRAY_CONCRETE_POWDER,
            Blocks.LIGHT_GRAY_CONCRETE_POWDER);
    private static final BlockState[] OUTER = states(Blocks.COARSE_DIRT, Blocks.COARSE_DIRT, Blocks.COARSE_DIRT,
            Blocks.COARSE_DIRT, Blocks.GRAVEL, Blocks.GRAVEL, Blocks.ROOTED_DIRT, Blocks.LIGHT_GRAY_CONCRETE_POWDER, Blocks.TUFF);

    private static BlockState[] states(Block... blocks) {
        BlockState[] out = new BlockState[blocks.length];
        for (int i = 0; i < blocks.length; i++) out[i] = blocks[i].defaultBlockState();
        return out;
    }

    private final BlockPos center;
    private final float radius, kill, depth;
    private final float p1, p2, p3;
    final DiscCursor cursor;
    private int thrown;

    /**
     * @param radius mean crater radius
     * @param kill   radius cleared up to {@link #CLEAR_UP} whatever the wobble (the bomb's kill radius)
     * @param seed   fixes the outline (the same after a save / reload)
     */
    NukeCrater(BlockPos center, float radius, float kill, long seed) {
        this.center = center;
        this.radius = radius;
        this.kill = kill;
        this.depth = Mth.clamp(0.35f * kill, 8.0f, 20.0f);
        this.p1 = (seed & 0xFF) / 255.0f * Mth.TWO_PI;
        this.p2 = (seed >> 8 & 0xFF) / 255.0f * Mth.TWO_PI;
        this.p3 = (seed >> 16 & 0xFF) / 255.0f * Mth.TWO_PI;
        this.cursor = new DiscCursor(reach());
    }

    /** Farthest column touched (edge wobble and scorched band included). */
    float reach() {
        return radius * (1.0f + WOBBLE + BAND) + 2.0f;
    }

    boolean done() {
        return cursor.done();
    }

    /** Crater edge in this direction. */
    private float edge(int dx, int dz) {
        float a = (float) Mth.atan2(dz, dx);
        return radius * (1.0f + 0.12f * Mth.sin(3.0f * a + p1) + 0.07f * Mth.sin(7.0f * a + p2) + 0.04f * Mth.sin(13.0f * a + p3));
    }

    /** Carves the columns inside {@code front} (blocks from the centre); the caller checked the config and the veto. */
    void step(ServerLevel level, ServerPlayer owner, float front) {
        int budget = BlockBudget.left();
        if (cursor.done() || budget <= 0) return;
        FakePlayer fake = BombRules.fake(level, owner);
        RandomSource random = level.random;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        Vec3 from = Vec3.atCenterOf(center);
        int spent = cursor.advance(front, budget, (dx, dz, dist) -> {
            int x = center.getX() + dx, z = center.getZ() + dz;
            if (!level.hasChunk(x >> 4, z >> 4)) return 0; // getHeight would load it
            float t = Math.max(0.0f, dist + random.nextFloat() * 2.0f - 1.0f) / edge(dx, dz);
            if (t >= 1.0f) return t < 1.0f + BAND ? scorchBand(level, owner, fake, pos, x, z, (1.0f + BAND - t) / BAND) : 0;

            // bowl: cosine profile (flat at the very centre, gentle slope, level with the ground at the edge)
            int floor = center.getY() - Math.round(depth * 0.5f * (1.0f + Mth.cos(Mth.PI * t)) + random.nextFloat() * 0.8f);
            float clear = dist <= kill ? CLEAR_UP : CLEAR_UP * Mth.clamp((1.0f - t) / 0.2f, 0.0f, 1.0f);
            int top = Math.min(center.getY() + Math.max(2, Math.round(clear)), level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1);
            boolean edgeColumn = t > 0.9f;
            boolean mayThrow = thrown < MAX_THROWN && t > 0.25f && random.nextInt(40) == 0;
            int work = 0;
            for (int y = top; y >= floor; y--, work++) {
                pos.set(x, y, z);
                BlockState state = level.getBlockState(pos);
                if (!BombRules.breakable(level, pos, state) || !BombRules.mayEdit(level, pos, state, owner, fake)) continue;
                if (mayThrow && !state.is(BlockTags.LEAVES) && BombBehavior.solid(level, pos, state)) {
                    mayThrow = false;
                    if (FlyingBlocks.launch(level, pos, state, from, owner.getUUID())) {
                        thrown++;
                        continue;
                    }
                }
                BombRules.remove(level, pos, state, edgeColumn || y == top || y <= floor + 1 ? BombRules.RIM_FLAGS : BombRules.INNER_FLAGS);
            }
            return work + scorch(level, owner, fake, pos, x, floor - 1, z, t, t < 0.5f && random.nextInt(60) == 0);
        });
        BlockBudget.spend(spent);
    }

    /** Outside the edge: the surface is scorched (less and less), with a few fires. */
    private int scorchBand(ServerLevel level, ServerPlayer owner, FakePlayer fake, BlockPos.MutableBlockPos pos, int x, int z, float chance) {
        RandomSource random = level.random;
        if (random.nextFloat() > chance) return 0;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        if (Math.abs(y - center.getY()) > CLEAR_UP) return 0;
        return scorch(level, owner, fake, pos, x, y, z, 1.0f, random.nextInt(25) == 0);
    }

    /** Turns the first ground block at or below {@code y} into scorched earth; returns the work spent. */
    private int scorch(ServerLevel level, ServerPlayer owner, FakePlayer fake, BlockPos.MutableBlockPos pos, int x, int y, int z,
                       float t, boolean fire) {
        int work = 1;
        pos.set(x, y, z);
        BlockState state = level.getBlockState(pos);
        for (int i = 0; i < FLOOR_SEARCH && (state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty()); i++, work++) {
            pos.setY(--y);
            state = level.getBlockState(pos);
        }
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() || state.getDestroySpeed(level, pos) < 0
                || !BombBehavior.solid(level, pos, state) || !BombRules.mayEdit(level, pos, state, owner, fake)) return work;
        RandomSource random = level.random;
        float zone = t + (random.nextFloat() - 0.5f) * 0.3f;
        BlockState[] palette = zone < 0.3f ? CORE : zone < 0.75f ? MIDDLE : OUTER;
        level.setBlock(pos, palette[random.nextInt(palette.length)], BombRules.RIM_FLAGS);
        if (fire) {
            pos.setY(y + 1);
            BlockState above = level.getBlockState(pos);
            if (above.isAir() && BaseFireBlock.canBePlacedAt(level, pos, Direction.UP) && BombRules.mayEdit(level, pos, above, owner, fake)) {
                level.setBlock(pos, BaseFireBlock.getState(level, pos), BombRules.RIM_FLAGS);
            }
        }
        return work + 2;
    }
}
