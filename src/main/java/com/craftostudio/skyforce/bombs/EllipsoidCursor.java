package com.craftostudio.skyforce.bombs;

/**
 * Resumable walk over the integer offsets of an ellipsoid (horizontal radius r, vertical radius r / {@code squash}),
 * shell by shell from the centre outward: shell s holds the offsets with s &lt;= sqrt(dx² + dz² + (squash·dy)²) &lt; s + 1.
 * Work is split per (dx, dz) column so it can stop after any column and resume on the next tick; every offset is visited
 * exactly once. {@code squash} = 1 gives a ball (same walk as the orbital strike's sphere).
 * V5: public, reused by space.SpaceBlast.
 */
public final class EllipsoidCursor {
    public interface Visitor {
        void visit(int dx, int dy, int dz, int shell);
    }

    private final double squash;
    public int shell;
    public int column;

    public EllipsoidCursor(double squash) {
        this.squash = Math.max(1.0, squash);
    }

    /**
     * Walks shells below {@code maxShellExclusive} until about {@code budget} work units were spent (one per column
     * plus one per visited offset). Returns the units spent.
     */
    public int advance(int maxShellExclusive, int budget, Visitor visitor) {
        int work = 0;
        double k2 = squash * squash;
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
            work++;
            int h2 = dx * dx + dz * dz;
            long lo = (long) shell * shell, hi = (long) (shell + 1) * (shell + 1);
            if (h2 >= hi) continue;
            // candidate |dy| range, then the exact test so each offset lands in exactly one shell
            int dyMin = lo <= h2 ? 0 : (int) Math.floor(Math.sqrt((lo - h2) / k2));
            int dyMax = (int) Math.ceil(Math.sqrt((hi - h2) / k2));
            for (int dy = Math.max(0, dyMin - 1); dy <= dyMax; dy++) {
                double e2 = h2 + k2 * dy * dy;
                if (e2 < lo || e2 >= hi) continue;
                visitor.visit(dx, dy, dz, shell);
                if (dy != 0) visitor.visit(dx, -dy, dz, shell);
                work += dy != 0 ? 2 : 1;
            }
        }
        return work;
    }

    public boolean doneBelow(int maxShellExclusive) {
        return shell >= maxShellExclusive;
    }
}
