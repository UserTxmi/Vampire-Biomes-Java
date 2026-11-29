package com.vampirebiomes.content.logs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class BranchBlock extends Block {
    private static final EnumProperty<Direction> FACE = EnumProperty.create("block_face", Direction.class);
    private static final BooleanProperty NORTH = BooleanProperty.create("north_connected");
    private static final BooleanProperty SOUTH = BooleanProperty.create("south_connected");
    private static final BooleanProperty EAST = BooleanProperty.create("east_connected");
    private static final BooleanProperty WEST = BooleanProperty.create("west_connected");
    private static final BooleanProperty VERTICAL = BooleanProperty.create("vertical_connected");

    private static final VoxelShape UPRIGHT = box(4, 0, 4, 12, 16, 12);
    private static final VoxelShape ALONG_X = box(0, 8, 4, 16, 16, 12);
    private static final VoxelShape ALONG_Z = box(4, 8, 0, 12, 16, 16);
    private static final VoxelShape NORTH_JUNCTION = box(0, 8, 4, 16, 16, 16);
    private static final VoxelShape SOUTH_JUNCTION = box(0, 8, 0, 16, 16, 12);
    private static final VoxelShape EAST_JUNCTION = box(4, 8, 0, 16, 16, 16);
    private static final VoxelShape WEST_JUNCTION = box(0, 8, 0, 12, 16, 16);

    BranchBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACE, Direction.UP)
                .setValue(NORTH, false).setValue(SOUTH, false).setValue(EAST, false)
                .setValue(WEST, false).setValue(VERTICAL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE, NORTH, SOUTH, EAST, WEST, VERTICAL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState().setValue(FACE, context.getClickedFace());
        for (var direction : Direction.values()) {
            if (direction != Direction.DOWN) {
                state = updateConnection(state, direction,
                        context.getLevel().getBlockState(context.getClickedPos().relative(direction)));
            }
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                     BlockPos pos, Direction direction, BlockPos neighborPos,
                                     BlockState neighbor, RandomSource random) {
        return updateConnection(state, direction, neighbor);
    }

    private static BlockState updateConnection(BlockState state, Direction direction, BlockState neighbor) {
        var axis = state.getValue(FACE).getAxis();
        var neighborFace = neighbor.getBlock() instanceof BranchBlock ? neighbor.getValue(FACE) : null;
        if (direction == Direction.UP) {
            return state.setValue(VERTICAL, axis == Direction.Axis.Y && neighborFace != null
                    && neighborFace.getAxis().isHorizontal());
        }
        if (direction == Direction.DOWN) {
            return state;
        }
        if (axis == Direction.Axis.Y) {
            // The source names upright branches' lateral connections opposite the neighbor.
            return state.setValue(connection(direction.getOpposite()),
                    neighborFace != null && neighborFace.getAxis() == direction.getAxis());
        }
        return state.setValue(connection(direction), axis != direction.getAxis() && neighborFace == direction);
    }

    private static BooleanProperty connection(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> throw new IllegalArgumentException("Expected a horizontal direction: " + direction);
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var north = state.getValue(NORTH);
        var south = state.getValue(SOUTH);
        var east = state.getValue(EAST);
        var west = state.getValue(WEST);
        // Later source permutations override earlier ones when all four sides connect.
        if (west && south && north) return WEST_JUNCTION;
        if (east && south && north) return EAST_JUNCTION;
        if (south && west && east) return SOUTH_JUNCTION;
        if (north && west && east) return NORTH_JUNCTION;
        return switch (state.getValue(FACE).getAxis()) {
            case X -> ALONG_X;
            case Y -> UPRIGHT;
            case Z -> ALONG_Z;
        };
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getShape(state, level, pos, context);
    }
}
