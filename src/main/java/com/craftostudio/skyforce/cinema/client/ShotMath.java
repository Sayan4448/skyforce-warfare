package com.craftostudio.skyforce.cinema.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Small helpers for placing cinematic cameras in the world. */
public final class ShotMath {
    /** Horizontal unit vector from {@code from} to {@code to}; the yaw's direction when they are too close. */
    public static Vec3 horizontalDir(Vec3 from, Vec3 to, float fallbackYaw) {
        double dx = to.x - from.x, dz = to.z - from.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 4.0) {
            float rad = fallbackYaw * Mth.DEG_TO_RAD;
            return new Vec3(-Mth.sin(rad), 0, Mth.cos(rad));
        }
        return new Vec3(dx / len, 0, dz / len);
    }

    /** How far to raise {@code pos} (0..maxLift blocks) so the camera is not inside a solid block (unloaded = free). */
    public static double clearLift(Vec3 pos, int maxLift) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lift = 0; lift <= maxLift; lift++) {
            boolean free = true;
            for (int dy = -1; dy <= 1 && free; dy++) { // the camera and the blocks just above and below
                p.set(Mth.floor(pos.x), Mth.floor(pos.y) + lift + dy, Mth.floor(pos.z));
                BlockState state = level.getBlockState(p);
                free = state.isAir() || state.getCollisionShape(level, p).isEmpty();
            }
            if (free) return lift;
        }
        return maxLift;
    }

    /**
     * V9: how far to raise a camera at (x, y, z) so it sits {@code margin} blocks above the relief (heightmap without
     * leaves; not under a dimension ceiling) and out of solid blocks. Unloaded chunks = free.
     */
    public static double groundLift(ClientLevel level, double x, double y, double z, double margin) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (!level.hasChunk(bx >> 4, bz >> 4)) return 0;
        double top = y;
        if (!level.dimensionType().hasCeiling()) {
            int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz); // first free block above
            if (surface > level.getMinBuildHeight()) top = Math.max(top, surface + margin);
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 48; i++) { // caves, ceilings, leaves: climb until the camera and the margin under it are free
            if (free(level, p.set(bx, Mth.floor(top), bz)) && free(level, p.set(bx, Mth.floor(top - margin * 0.5), bz))
                    && free(level, p.set(bx, Mth.floor(top - margin), bz))) break;
            top = Math.floor(top) + 1.0 + (margin - Math.floor(margin));
        }
        return top - y;
    }

    private static boolean free(ClientLevel level, BlockPos p) {
        BlockState state = level.getBlockState(p);
        return state.isAir() || state.getCollisionShape(level, p).isEmpty();
    }

    /** Ease in and out (smoothstep on 0..1). */
    public static float smooth(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private ShotMath() {}
}
