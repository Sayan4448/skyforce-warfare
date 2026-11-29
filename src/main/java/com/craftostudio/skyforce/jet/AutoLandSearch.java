package com.craftostudio.skyforce.jet;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Server (V8): budgeted search for a flat landing strip around a jet. Read-only, loaded chunks only (getChunkNow never
 * loads one), at most {@link #COLUMNS_PER_TICK} heightmap columns per tick and {@link #MAX_TICKS} ticks in all.
 * A strip is 2x{@link #HALF_LENGTH} by 2x{@link #HALF_WIDTH} blocks, surface within ±1 block, no leaves, logs or fluid.
 * Strips along the current heading are tried first, then the two cardinal axes; candidates ahead of the jet and about
 * {@link #IDEAL_DISTANCE} blocks out (room to line up) come first, so the first strip found is the one kept.
 */
final class AutoLandSearch {
    static final int RADIUS = 200;
    private static final int GRID = 8;
    private static final int MIN_DISTANCE = 40;
    private static final double IDEAL_DISTANCE = 120.0;
    static final int HALF_LENGTH = 20;
    private static final int HALF_WIDTH = 4;
    private static final int COLUMNS_PER_TICK = 3000;
    private static final int MAX_TICKS = 100;

    /** Touchdown point (on the surface, a few blocks into the strip) and unit landing direction. */
    record Strip(double x, double y, double z, float dx, float dz) {}

    private final double ox, oz;
    private final float[][] dirs;
    private final int[][] candidates;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int dirIndex, candIndex, ticks, spent;
    private Strip found;

    AutoLandSearch(double x, double z, float yaw) {
        ox = x;
        oz = z;
        float hx = -Mth.sin(yaw * Mth.DEG_TO_RAD), hz = Mth.cos(yaw * Mth.DEG_TO_RAD);
        boolean xMajor = Math.abs(hx) >= Math.abs(hz);
        dirs = new float[][]{{hx, hz}, xMajor ? new float[]{1, 0} : new float[]{0, 1}, xMajor ? new float[]{0, 1} : new float[]{1, 0}};
        List<int[]> list = new ArrayList<>();
        for (int i = -RADIUS; i <= RADIUS; i += GRID) {
            for (int j = -RADIUS; j <= RADIUS; j += GRID) {
                double d = Math.hypot(i, j);
                if (d >= MIN_DISTANCE && d <= RADIUS) list.add(new int[]{i, j});
            }
        }
        list.sort(Comparator.comparingDouble(c -> Math.abs(Math.hypot(c[0], c[1]) - IDEAL_DISTANCE) + (c[0] * hx + c[1] * hz < 0 ? 150 : 0)));
        candidates = list.toArray(new int[0][]);
    }

    /** One tick's budget. True once finished: {@link #result()} is then the strip, or null when none was found. */
    boolean step(Level level) {
        spent = 0;
        if (++ticks > MAX_TICKS) return true;
        while (dirIndex < dirs.length) {
            float[] d = dirs[dirIndex];
            while (candIndex < candidates.length) {
                if (spent >= COLUMNS_PER_TICK) return false;
                int[] c = candidates[candIndex++];
                double cx = Math.floor(ox) + c[0] + 0.5, cz = Math.floor(oz) + c[1] + 0.5;
                int y = flatSurface(level, cx, cz, d[0], d[1]);
                if (y != Integer.MIN_VALUE) {
                    // Land away from the jet: it comes in from the side it is on now
                    float sign = c[0] * d[0] + c[1] * d[1] >= 0 ? 1.0f : -1.0f;
                    float dx = d[0] * sign, dz = d[1] * sign;
                    double back = HALF_LENGTH - 6;
                    found = new Strip(cx - dx * back, y + 1.0, cz - dz * back, dx, dz);
                    return true;
                }
            }
            dirIndex++;
            candIndex = 0;
        }
        return true;
    }

    Strip result() {
        return found;
    }

    /** Top block Y of a flat strip centred on (cx, cz) along (dx, dz), or MIN_VALUE. Center line first: most fail fast. */
    private int flatSurface(Level level, double cx, double cz, float dx, float dz) {
        int ref = column(level, cx, cz);
        if (ref == Integer.MIN_VALUE) return ref;
        for (int across : new int[]{0, HALF_WIDTH, -HALF_WIDTH}) {
            for (int s = -HALF_LENGTH; s <= HALF_LENGTH; s += 2) {
                int y = column(level, cx + dx * s - dz * across, cz + dz * s + dx * across);
                if (y == Integer.MIN_VALUE || Math.abs(y - ref) > 1) return Integer.MIN_VALUE;
            }
        }
        return ref;
    }

    /** Surface Y of one column if it is landable ground in a loaded chunk, else MIN_VALUE. */
    private int column(Level level, double x, double z) {
        spent++;
        int bx = Mth.floor(x), bz = Mth.floor(z);
        LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (chunk == null) return Integer.MIN_VALUE;
        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);  // top block, leaves and fluids included
        if (y <= level.getMinBuildHeight()) return Integer.MIN_VALUE;
        pos.set(bx, y, bz);
        BlockState state = chunk.getBlockState(pos);
        if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || !chunk.getFluidState(pos).isEmpty()) {
            return Integer.MIN_VALUE;
        }
        return y;
    }
}
