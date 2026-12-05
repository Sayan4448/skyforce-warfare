package com.craftostudio.skyforce.bombs;

import com.craftostudio.skyforce.SkyForce;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * V8 collapse: after a SkyForce crater (bombs, space blasts, orbital strike) the crater and a margin around it are
 * scanned, within the shared {@link BlockBudget}, for blocks left hanging (air below, no connected solid block resting
 * on anything). Those crack (crack overlay, particles, sound), then either break up on the spot or fall as falling
 * blocks that vanish on landing (no item, never re-placed). V9: the support walk is paid per visited block and put
 * off when the tick's budget is gone; leaves left without a trunk are told to decay. Only blocks the owner may edit (online owner, {@link BombRules#mayEdit} with the fake player); never
 * blast-proof blocks, block entities, fluids, leaves or unbreakable blocks. Callers check the config's block breaking.
 */
@Mod.EventBusSubscriber(modid = SkyForce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class Collapse {
    private static final int CHECKS_PER_TICK = 1200, CRACK_TICKS = 30, MAX_FALLS = 1500, MAX_JOBS = 16,
            MAX_CRACKS = 64, SUPPORT_SEARCH = 192;
    /** {@link #hanging} answers; LATER = out of budget, ask again. */
    private static final int HELD = 0, HANGING = 1, LATER = 2;
    // shortcut: jobs live in memory only, a server restart drops pending collapses; save them if that ever matters
    private static final List<Job> JOBS = new ArrayList<>();

    /**
     * Watches the disc of {@code radius + 4} blocks around {@code center} (the crater and its edge), from {@code down}
     * blocks below to {@code up} blocks above it.
     */
    public static void watch(ServerLevel level, BlockPos center, float radius, int down, int up, UUID owner) {
        watch(level, center, 0.0f, radius + 4.0f, down, up, owner);
    }

    /** Same, over the ring {@code inner .. outer} only (a crater too wide to scan whole). */
    public static void watch(ServerLevel level, BlockPos center, float inner, float outer, int down, int up, UUID owner) {
        if (JOBS.size() < MAX_JOBS) JOBS.add(new Job(level.dimension(), center.immutable(), inner, outer, down, up, owner));
    }

    /** Singleplayer keeps statics between worlds: drop pending jobs (the level and its cracks go away with it). */
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        JOBS.clear();
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || JOBS.isEmpty()) return;
        int[] checks = {CHECKS_PER_TICK};
        for (Iterator<Job> it = JOBS.iterator(); it.hasNext(); ) {
            Job job = it.next();
            if (job.dim == level.dimension() && job.tick(level, checks)) it.remove();
        }
    }

    private static final Direction[] SUPPORT_DIRECTIONS = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP};

    /**
     * {@link #HANGING}: breakable, not protected by the rules above, air below and no connected solid block resting on
     * anything. Every block the walk visits costs one unit of the {@link BlockBudget}: {@link #LATER} once it is spent.
     */
    private static int hanging(ServerLevel level, BlockPos pos, BlockState state) {
        if (!BombRules.breakable(level, pos, state) || BombRules.blastProof(state) || state.hasBlockEntity()
                || !state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES) || !BombBehavior.solid(level, pos, state)) return HELD;
        BlockPos below = pos.below();
        if (!level.isLoaded(below) || !level.getBlockState(below).isAir()) return HELD;
        // bounded flood over the connected solid blocks (sideways and up): any of them resting on something holds it
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        open.add(pos.immutable());
        seen.add(pos.immutable());
        while (!open.isEmpty()) {
            if (!BlockBudget.take(1)) return LATER;
            BlockPos p = open.poll();
            if (!p.equals(pos)) {
                BlockPos s = p.below();
                if (!level.isLoaded(s)) return HELD; // unknown: leave it
                if (!level.getBlockState(s).isAir()) return HELD;
            }
            for (Direction d : SUPPORT_DIRECTIONS) {
                BlockPos n = p.relative(d);
                if (seen.contains(n)) continue;
                if (!level.isLoaded(n)) return HELD;
                if (!BombBehavior.solid(level, n, level.getBlockState(n))) continue;
                // shortcut: a structure bigger than SUPPORT_SEARCH blocks counts as held, so big builds never fall
                if (seen.size() >= SUPPORT_SEARCH) return HELD;
                seen.add(n);
                open.add(n);
            }
        }
        return HANGING;
    }

    private static final class Job {
        final ResourceKey<Level> dim;
        final BlockPos center;
        final UUID owner;
        final int inner2, outer, outer2, down, up;
        int column, y = Integer.MIN_VALUE, falls;
        final ArrayDeque<BlockPos> recheck = new ArrayDeque<>();
        final Set<BlockPos> queued = new HashSet<>();
        final List<Crack> cracks = new ArrayList<>();

        Job(ResourceKey<Level> dim, BlockPos center, float inner, float outer, int down, int up, UUID owner) {
            this.dim = dim;
            this.center = center;
            this.owner = owner;
            int in = Math.max(0, (int) Math.floor(inner));
            this.inner2 = in * in;
            this.outer = (int) Math.ceil(outer);
            this.outer2 = this.outer * this.outer;
            this.down = down;
            this.up = up;
        }

        private boolean scanDone() {
            int side = 2 * outer + 1;
            return column >= side * side;
        }

        /** True when finished (or the owner is gone: fail closed). */
        boolean tick(ServerLevel level, int[] checks) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
            if (player == null) {
                for (Crack c : cracks) level.destroyBlockProgress(c.id, c.pos, -1);
                return true;
            }
            FakePlayer fake = BombRules.fake(level, player);
            crack(level, player, fake);
            while (checks[0] > 0 && !recheck.isEmpty() && BlockBudget.take(1)) {
                checks[0] -= 8;
                BlockPos p = recheck.poll();
                queued.remove(p);
                consider(level, p, player, fake);
            }
            scan(level, checks, player, fake);
            return scanDone() && recheck.isEmpty() && cracks.isEmpty();
        }

        private void scan(ServerLevel level, int[] checks, ServerPlayer player, FakePlayer fake) {
            int side = 2 * outer + 1;
            int skips = 4096; // bounds the walk over the columns outside the ring
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            while (!scanDone() && checks[0] > 0 && skips-- > 0) {
                int dx = column % side - outer, dz = column / side - outer, d2 = dx * dx + dz * dz;
                int x = center.getX() + dx, z = center.getZ() + dz;
                if (d2 < inner2 || d2 > outer2 || !level.hasChunk(x >> 4, z >> 4)) {
                    column++;
                    y = Integer.MIN_VALUE;
                    continue;
                }
                int top = Math.min(center.getY() + up, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
                if (y == Integer.MIN_VALUE) y = top;
                int bottom = center.getY() - down;
                while (y >= bottom && checks[0] > 0 && BlockBudget.take(1)) {
                    checks[0]--;
                    pos.set(x, y--, z);
                    consider(level, pos, player, fake);
                }
                if (y < bottom) {
                    column++;
                    y = Integer.MIN_VALUE;
                } else {
                    return; // out of checks: resume this column next tick
                }
            }
        }

        private void consider(ServerLevel level, BlockPos pos, ServerPlayer player, FakePlayer fake) {
            if (falls + cracks.size() >= MAX_FALLS || cracks.size() >= MAX_CRACKS || !level.isLoaded(pos)) return;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return;
            BlockPos at = pos.immutable();
            if (state.is(BlockTags.LEAVES)) { // V9: recount the distance to a log, vanilla then decays the orphans
                level.scheduleTick(at, state.getBlock(), 1);
                return;
            }
            int hangs = hanging(level, pos, state);
            if (hangs == LATER) queue(at);
            if (hangs != HANGING) return;
            for (Crack c : cracks) if (c.pos.equals(at)) return;
            if (!BombRules.mayEdit(level, at, state, player, fake)) return;
            cracks.add(new Crack(at, level.getRandom().nextInt(CRACK_TICKS / 2)));
            if (level.getRandom().nextInt(8) == 0) // one sound for a few cracks: no packet flood
                level.playSound(null, at, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8f, 0.5f);
        }

        /** Grows the cracks; a finished crack falls if the block still hangs and may still be edited. */
        private void crack(ServerLevel level, ServerPlayer player, FakePlayer fake) {
            for (Iterator<Crack> it = cracks.iterator(); it.hasNext(); ) {
                Crack c = it.next();
                c.age++;
                if (!level.isLoaded(c.pos)) {
                    it.remove();
                    continue;
                }
                BlockState state = level.getBlockState(c.pos);
                if (c.age < CRACK_TICKS) {
                    int stage = c.age * 10 / CRACK_TICKS;
                    if (stage != c.stage) level.destroyBlockProgress(c.id, c.pos, c.stage = stage); // send on change only
                    if (c.age % 8 == 0) {
                        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), c.pos.getX() + 0.5,
                                c.pos.getY(), c.pos.getZ() + 0.5, 4, 0.3, 0.05, 0.3, 0.0);
                    }
                    continue;
                }
                int hangs = hanging(level, c.pos, state);
                if (hangs == LATER) continue; // out of budget: the crack stays, decided on a later tick
                it.remove();
                level.destroyBlockProgress(c.id, c.pos, -1);
                if (hangs != HANGING || !BombRules.mayEdit(level, c.pos, state, player, fake)) continue;
                if (level.getRandom().nextInt(3) == 0) { // V9 mix: some break up where they are
                    level.levelEvent(2001, c.pos, Block.getId(state));
                    BombRules.remove(level, c.pos, state, BombRules.RIM_FLAGS);
                } else {
                    FallingBlockEntity block = FallingBlockEntity.fall(level, c.pos, state);
                    block.dropItem = false;
                    block.disableDrop(); // vanishes on landing: never re-placed (possibly on protected land), no item
                    level.playSound(null, c.pos, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.0f, 0.7f);
                }
                falls++;
                // the blocks around lost a support: check them again
                queue(c.pos.above());
                for (Direction d : Direction.Plane.HORIZONTAL) queue(c.pos.relative(d));
            }
        }

        private void queue(BlockPos p) {
            int dx = p.getX() - center.getX(), dz = p.getZ() - center.getZ();
            if (dx * dx + dz * dz > (outer + 6) * (outer + 6) || p.getY() > center.getY() + up + 8) return;
            if (queued.add(p)) recheck.add(p);
        }
    }

    private static final class Crack {
        final BlockPos pos;
        final int id;
        int age, stage = -1;

        Crack(BlockPos pos, int age) {
            this.pos = pos;
            this.id = -1000 - (int) (pos.asLong() & 0x3FFFFFFF); // fake breaker id, never an entity's
            this.age = age;
        }
    }

    private Collapse() {}
}
