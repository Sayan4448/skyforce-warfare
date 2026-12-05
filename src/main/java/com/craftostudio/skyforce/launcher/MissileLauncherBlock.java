package com.craftostudio.skyforce.launcher;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;

/**
 * Missile launcher, 2 blocks on the ground x 3 high: a tower column (parts 0-2, part 0 holds the block entity and the
 * ammo) and, on its {@link #FACING} side, the plate (part 3) with the free space of the standing missile above it
 * (parts 4-5, no shape). A V8 launcher is a lone part 0: it keeps working and fires from the block above it.
 * Opens {@link LauncherMenu} from any part; breaking one part removes all; drops its ammo when broken.
 */
public class MissileLauncherBlock extends BaseEntityBlock {
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, 5);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING; // tower -> plate
    private static final VoxelShape PLATE = Block.box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0);

    public MissileLauncherBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, 0).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, FACING);
    }

    /** Position of part 0 (the block entity) from any part. */
    public static BlockPos base(BlockPos pos, BlockState state) {
        int p = state.getValue(PART);
        return p < 3 ? pos.below(p) : pos.below(p - 3).relative(state.getValue(FACING).getOpposite());
    }

    private static BlockPos part(BlockPos base, Direction facing, int p) {
        return p < 3 ? base.above(p) : base.relative(facing).above(p - 3);
    }

    /** The plate of the launcher whose part 0 is at {@code base}, or null for a V8 launcher (no plate). */
    @Nullable
    public static BlockPos plate(BlockGetter level, BlockPos base, BlockState state) {
        if (!(state.getBlock() instanceof MissileLauncherBlock) || state.getValue(PART) != 0) return null;
        BlockPos p = base.relative(state.getValue(FACING));
        BlockState s = level.getBlockState(p);
        return s.is(state.getBlock()) && s.getValue(PART) == 3 && s.getValue(FACING) == state.getValue(FACING) ? p : null;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == 0 ? new LauncherBlockEntity(pos, state) : null;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return state.getValue(PART) >= 4 ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @SuppressWarnings("deprecation")
    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int p = state.getValue(PART);
        return p < 3 ? Shapes.block() : p == 3 ? PLATE : Shapes.empty();
    }

    @SuppressWarnings("deprecation")
    @Override
    public PushReaction getPistonPushReaction(BlockState state) {
        return PushReaction.BLOCK; // a piston must not split the parts
    }

    /** Needs the 5 other blocks free and editable by the player; the plate goes on the first free side (right first). */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction f = ctx.getHorizontalDirection().getClockWise();
        for (int k = 0; k < 4; k++, f = f.getClockWise()) {
            if (free(ctx, f)) return defaultBlockState().setValue(FACING, f);
        }
        return null;
    }

    private static boolean free(BlockPlaceContext ctx, Direction facing) {
        Level level = ctx.getLevel();
        Player player = ctx.getPlayer();
        for (int p = 1; p <= 5; p++) {
            BlockPos q = part(ctx.getClickedPos(), facing, p);
            if (level.isOutsideBuildHeight(q) || !level.getWorldBorder().isWithinBounds(q) || !level.getBlockState(q).canBeReplaced(ctx)) return false;
            if (player != null && (!level.mayInteract(player, q) || !player.mayUseItemAt(q, ctx.getClickedFace(), ctx.getItemInHand()))) return false;
        }
        return true;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide) return;
        for (int p = 1; p <= 5; p++) level.setBlock(part(pos, state.getValue(FACING), p), state.setValue(PART, p), 3);
    }

    @SuppressWarnings("deprecation")
    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        BlockPos base = base(pos, state);
        if (player instanceof ServerPlayer sp && LauncherFire.mayUse(sp, base)
                && level.getBlockEntity(base) instanceof LauncherBlockEntity be) {
            NetworkHooks.openScreen(sp, be, base);
        }
        return InteractionResult.CONSUME;
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (level.getBlockEntity(pos) instanceof LauncherBlockEntity be) Containers.dropContents(level, pos, be.items);
            // the other parts of this launcher only (same facing, expected part): a neighbour launcher is never touched
            BlockPos base = base(pos, state);
            Direction f = state.getValue(FACING);
            for (int p = 0; p <= 5; p++) {
                BlockPos q = part(base, f, p);
                BlockState s = level.getBlockState(q);
                if (!q.equals(pos) && s.is(this) && s.getValue(PART) == p && s.getValue(FACING) == f) {
                    level.setBlock(q, Blocks.AIR.defaultBlockState(), 35);
                }
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }
}
