package com.craftostudio.skyforce.space.cannon;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Server helpers shared by the two weapons that fall from the sky on a straight "virtual" path (the Jupiter cannon's
 * plasma ball and the planetary strike's meteor).
 * <p>
 * Their entity never moves: it waits at the target (where entities are known to tick, the remote checked it) and walks a
 * virtual point from a start high in the sky down to the target, so the start may be far outside the simulation distance.
 * Clients draw that point from the far visual (start, target and age are sent), the server only checks it for terrain
 * in the way, chunk-safely.
 */
public final class SkyFall {
    /**
     * Start of a fall onto {@code target}: {@code altitude} blocks above it and {@code horizontal} blocks away, on the far
     * side of the target as seen from the user, turned by {@code sideDegrees} to a random side, so the user sees it cross
     * the sky in front of him instead of coming straight at him.
     */
    public static Vec3 start(RandomSource random, Vec3 user, Vec3 target, double altitude, double horizontal, double sideDegrees) {
        double dx = user.x - target.x, dz = user.z - target.z;
        double toUser = dx * dx + dz * dz < 1.0e-6 ? random.nextDouble() * Math.PI * 2.0 : Math.atan2(dz, dx);
        double side = Math.toRadians(sideDegrees) * (random.nextBoolean() ? 1.0 : -1.0);
        double a = toUser + Math.PI + side;
        return new Vec3(target.x + Math.cos(a) * horizontal, target.y + altitude, target.z + Math.sin(a) * horizontal);
    }

    /** Point of the straight path from {@code start} to {@code target} at {@code progress} (0 = start, 1 = target). */
    public static Vec3 at(Vec3 start, Vec3 target, float progress) {
        return start.add(target.subtract(start).scale(progress));
    }

    /**
     * Where the segment first enters a block with a collision shape or a fluid, or null. Only loaded chunks are read
     * (an unloaded one counts as air, nothing is ever loaded or generated), and nothing outside the build height.
     */
    @Nullable
    public static Vec3 firstHit(ServerLevel level, Vec3 from, Vec3 to) {
        if (from.distanceToSqr(to) < 1.0e-8) return null;
        return BlockGetter.traverseBlocks(from, to, level, (lvl, pos) -> {
            if (!lvl.isLoaded(pos)) return null; // also false outside the build height
            BlockState state = lvl.getBlockState(pos);
            if (state.isAir()) return null;
            VoxelShape shape = state.getCollisionShape(lvl, pos);
            if (shape.isEmpty()) {
                if (state.getFluidState().isEmpty()) return null; // grass, flowers, fire...
                shape = Shapes.block();
            }
            BlockHitResult hit = shape.clip(from, to, pos);
            return hit == null ? null : hit.getLocation();
        }, lvl -> null);
    }

    private SkyFall() {}
}
