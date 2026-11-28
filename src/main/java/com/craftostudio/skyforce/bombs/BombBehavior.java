package com.craftostudio.skyforce.bombs;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Server logic of one bomb type, run every tick by its {@link BombEffectEntity} (age 0 = impact). Owners may be null
 * (offline): behaviours then only make noise, {@link BombEffectEntity#armed} fails closed.
 */
abstract class BombBehavior {
    protected final BombEffectEntity fx;

    protected BombBehavior(BombEffectEntity fx) {
        this.fx = fx;
    }

    static BombBehavior create(BombEffectEntity fx) {
        return switch (fx.getBombType()) {
            case NUKE -> new NukeBehavior(fx);
            case NAPALM -> new NapalmBehavior(fx);
            case THERMOBARIC -> new ThermobaricBehavior(fx);
            case BUNKER_BUSTER -> new BunkerBusterBehavior(fx);
            case TITAN -> new TitanBehavior(fx);
            case EMP -> new EmpBehavior(fx);
            case SINGULARITY -> new SingularityBehavior(fx);
            case CRYO -> new CryoBehavior(fx);
            case TESLA -> new TeslaBehavior(fx);
            case SEISMIC -> new SeismicBehavior(fx);
            case SMOKE -> new SmokeBehavior(fx);
            case SHRAPNEL -> new ShrapnelBehavior(fx);
        };
    }

    /** Server, every tick from impact (age 0). */
    abstract void tick(ServerLevel level, @Nullable ServerPlayer owner, int age);

    /** True once the effect can be removed ({@code age} = ticks already run). */
    abstract boolean finished(int age);

    /** {@link BombVisualMessage} flags. */
    int visualFlags() {
        return 0;
    }

    void save(CompoundTag tag) {
    }

    void load(CompoundTag tag) {
    }

    // ---- shared helpers ----------------------------------------------------------------------

    Vec3 center() {
        return fx.position();
    }

    BlockPos centerPos() {
        return BlockPos.containing(fx.position());
    }

    float radius() {
        return fx.getRadius();
    }

    /** 0..1 ease-out over {@code ticks}. */
    static float easeOut(int age, int ticks) {
        float t = Mth.clamp(age / (float) ticks, 0.0f, 1.0f);
        return 1.0f - (1.0f - t) * (1.0f - t);
    }

    /** Unit vector from the blast centre to the entity's centre (straight up when on top of it). */
    static Vec3 away(Vec3 c, Entity e) {
        Vec3 d = e.getBoundingBox().getCenter().subtract(c);
        return d.lengthSqr() < 1.0e-4 ? new Vec3(0.0, 1.0, 0.0) : d.normalize();
    }

    /** Does a block resist like a wall (not air, collides)? */
    static boolean solid(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.isAir() && !state.getCollisionShape(level, pos).isEmpty();
    }

    /**
     * Top solid block of a column between {@code yTop} and {@code yBottom} (inclusive, scanning down), with a non-solid
     * block above it; null when none or the chunk is not loaded.
     */
    @Nullable
    static BlockPos topSolid(ServerLevel level, int x, int z, int yTop, int yBottom) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, yTop, z);
        if (!level.isLoaded(pos)) return null;
        boolean aboveFree = !solid(level, pos, level.getBlockState(pos));
        for (int y = yTop - 1; y >= yBottom; y--) {
            pos.setY(y);
            BlockState state = level.getBlockState(pos);
            boolean isSolid = solid(level, pos, state);
            if (isSolid && aboveFree) return pos.immutable();
            aboveFree = !isSolid;
        }
        return null;
    }

    /** Hits every target once as an expanding front passes it. */
    static final class Wave {
        interface Hit {
            void apply(Entity target, double distance);
        }

        private final Set<UUID> hit = new HashSet<>();

        void step(ServerLevel level, BombEffectEntity fx, Explosion blast, Vec3 c, double front, Hit onHit) {
            List<Entity> targets = BombRules.targets(level, fx, blast, c, front, e -> !hit.contains(e.getUUID()));
            for (Entity e : targets) {
                hit.add(e.getUUID());
                onHit.apply(e, BombRules.distToBox(c, e.getBoundingBox()));
            }
        }
    }
}
