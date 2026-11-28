package com.craftostudio.skyforce.guided;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Server movement helpers of the guided weapons (they are {@code noPhysics} space entities: they move themselves).
 * Never loads a chunk: a ray that reaches an unloaded chunk stops there and says so.
 */
public final class GuidedPhysics {
    /** What a move ran into: a block or an entity at {@code at}, or an unloaded chunk / the world border. */
    public record Hit(Vec3 at, @Nullable Entity entity, boolean unloaded) {}

    /**
     * First thing hit moving from {@code from} to {@code to} (block collision shapes and any fluid, then entities
     * passing {@code canHit}, boxes inflated by 0.3), or null when the path is clear.
     */
    @Nullable
    public static Hit sweep(Level level, Entity self, Vec3 from, Vec3 to, Predicate<Entity> canHit) {
        if (!level.getWorldBorder().isWithinBounds(BlockPos.containing(to))) return new Hit(from, null, true);
        boolean[] unloaded = {false};
        BlockHitResult miss = BlockHitResult.miss(to, net.minecraft.core.Direction.UP, BlockPos.containing(to));
        ClipContext ctx = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, self);
        // BlockGetter#clip, except that the ray ends at the first chunk that is not loaded (a server-side clip would
        // load or generate every chunk it crosses on the main thread).
        BlockHitResult block = BlockGetter.traverseBlocks(from, to, ctx, (c, pos) -> {
            if (!level.hasChunkAt(pos)) {
                unloaded[0] = true;
                return BlockHitResult.miss(Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos);
            }
            BlockState state = level.getBlockState(pos);
            BlockHitResult b = level.clipWithInteractionOverride(from, to, pos, c.getBlockShape(state, level, pos), state);
            BlockHitResult f = c.getFluidShape(level.getFluidState(pos), level, pos).clip(from, to, pos);
            if (b == null || f == null) return b == null ? f : b;
            return from.distanceToSqr(b.getLocation()) <= from.distanceToSqr(f.getLocation()) ? b : f;
        }, c -> miss);
        Vec3 end = to;
        boolean blockHit = block != null && block.getType() != HitResult.Type.MISS;
        if (unloaded[0]) end = block.getLocation();
        else if (blockHit) end = block.getLocation();
        AABB box = self.getBoundingBox().move(from.subtract(self.getBoundingBox().getCenter()))
                .expandTowards(end.subtract(from)).inflate(1.0);
        EntityHitResult entity = ProjectileUtil.getEntityHitResult(level, self, from, end, box, canHit);
        if (entity != null) return new Hit(entity.getLocation(), entity.getEntity(), false);
        if (unloaded[0]) return new Hit(end, null, true);
        if (blockHit) return new Hit(block.getLocation(), null, false);
        return null;
    }

    /**
     * Default entity filter of a warhead: alive, pickable (players, mobs, vehicles), not a spectator. Falling blocks are
     * pickable too in 1.20.1, but they are the crater debris a blast throws up: the next warhead of the chain (or the
     * cruise missile) must fly through them, not go off above the ground.
     */
    public static boolean hittable(Entity e) {
        return e.isAlive() && e.isPickable() && !e.isSpectator() && !(e instanceof FallingBlockEntity);
    }

    /**
     * More game ticks than this between two ticks of an entity: it sat frozen in a chunk that stopped ticking (its owner
     * walked or teleported away) and the area now runs again. A save and reload leaves no gap (the game time is saved).
     */
    public static final long MAX_TICK_GAP = 20L;

    /**
     * True if entities tick at {@code pos} (its chunk). An entity that enters a loaded but non-ticking chunk freezes
     * there, is saved with it and resumes much later: the guided weapons only fly where this is true.
     */
    public static boolean ticks(ServerLevel level, Vec3 pos) {
        return level.isPositionEntityTicking(BlockPos.containing(pos));
    }

    /** True when {@code now - lastTick} shows a freeze (see {@link #MAX_TICK_GAP}); {@code lastTick < 0} = first tick. */
    public static boolean resumedLate(long lastTick, long now) {
        return lastTick >= 0L && now - lastTick > MAX_TICK_GAP;
    }

    /**
     * Ground height (top of the motion-blocking blocks) at x/z, or {@code fallback} when that chunk is not loaded
     * (the heightmap lookup would load it).
     */
    public static double groundY(Level level, double x, double z, double fallback) {
        BlockPos pos = BlockPos.containing(x, fallback, z);
        if (!level.hasChunkAt(pos)) return fallback;
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
    }

    /** Unit vector {@code dir} turned toward {@code want} by at most {@code maxAngle} radians. */
    public static Vec3 turn(Vec3 dir, Vec3 want, double maxAngle) {
        if (want.lengthSqr() < 1.0e-9) return dir;
        want = want.normalize();
        double cos = Mth.clamp(dir.dot(want), -1.0, 1.0);
        if (Math.acos(cos) <= maxAngle) return want;
        Vec3 perp = want.subtract(dir.scale(cos));
        if (perp.lengthSqr() < 1.0e-8) perp = Math.abs(dir.y) < 0.9 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
        return dir.scale(Math.cos(maxAngle)).add(perp.normalize().scale(Math.sin(maxAngle))).normalize();
    }

    private GuidedPhysics() {}
}
