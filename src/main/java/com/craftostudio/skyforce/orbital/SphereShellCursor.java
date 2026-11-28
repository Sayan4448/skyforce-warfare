package com.craftostudio.skyforce.orbital;

/**
 * Resumable walk over the integer offsets of a ball, shell by shell from the centre outward
 * (shell s = offsets with s <= |d| < s + 1). Work is split per (dx, dz) column, so it can stop after
 * any column and resume on the next tick. Each offset of the ball is visited exactly once.
 */
final class SphereShellCursor {
    interface Visitor {
        void visit(int dx, int dy, int dz, int shell);
    }

    int shell;
    int column;

    /** Walks shells below {@code maxShellExclusive} until about {@code budget} work units were spent. */
    int advance(int maxShellExclusive, int budget, Visitor visitor) {
        int work = 0;
        while (shell < maxShellExclusive && work < budget) {
            int side = 2 * shell + 1;
            if (column >= side * side) {
                shell++;
                column = 0;
                continue;
            }
            int dx = column % side - shell;
            int dz = column / side - shell;
            column++;
            work++; // empty columns cost one unit so the loop stays bounded
            int h2 = dx * dx + dz * dz;
            int hi = (shell + 1) * (shell + 1) - 1 - h2;
            if (hi < 0) continue;
            int lo = shell * shell - h2;
            int dyMin = lo <= 0 ? 0 : ceilSqrt(lo);
            int dyMax = floorSqrt(hi);
            for (int dy = dyMin; dy <= dyMax; dy++) {
                visitor.visit(dx, dy, dz, shell);
                if (dy != 0) visitor.visit(dx, -dy, dz, shell);
                work += dy != 0 ? 2 : 1;
            }
        }
        return work;
    }

    static int floorSqrt(int n) {
        int r = (int) Math.sqrt(n);
        while (r * r > n) r--;
        while ((r + 1) * (r + 1) <= n) r++;
        return r;
    }

    static int ceilSqrt(int n) {
        int r = floorSqrt(n);
        return r * r == n ? r : r + 1;
    }
}
