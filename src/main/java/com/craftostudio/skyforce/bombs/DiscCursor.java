package com.craftostudio.skyforce.bombs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Resumable walk over the (dx, dz) columns of a disc, nearest first (spreading fire sheet, frost front...). */
final class DiscCursor {
    private final int[] dx, dz;
    private final float[] dist;
    int next;

    DiscCursor(float radius) {
        int r = (int) Math.ceil(radius);
        List<int[]> cells = new ArrayList<>();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if (x * x + z * z <= radius * radius) cells.add(new int[]{x, z});
            }
        }
        cells.sort(Comparator.comparingInt(c -> c[0] * c[0] + c[1] * c[1]));
        dx = new int[cells.size()];
        dz = new int[cells.size()];
        dist = new float[cells.size()];
        for (int i = 0; i < cells.size(); i++) {
            dx[i] = cells.get(i)[0];
            dz[i] = cells.get(i)[1];
            dist[i] = (float) Math.sqrt(dx[i] * dx[i] + dz[i] * dz[i]);
        }
    }

    interface Visitor {
        /** Returns the work units spent on this column. */
        int visit(int dx, int dz, float dist);
    }

    boolean done() {
        return next >= dx.length;
    }

    /** Visits the next columns up to {@code front} (blocks) until {@code budget} units are spent; returns the units. */
    int advance(float front, int budget, Visitor visitor) {
        int work = 0;
        while (next < dx.length && dist[next] <= front && work < budget) {
            work += 1 + visitor.visit(dx[next], dz[next], dist[next]);
            next++;
        }
        return work;
    }
}
