package com.vampirebiomes.content.logs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class DeadSideFlowerBlock extends Block {
    private static final EnumProperty<Direction> FACE = EnumProperty.create(
            "block_face", Direction.class, direction -> direction.getAxis().isHorizontal());
    private static final VoxelShape NORTH = box(0, 0, 6, 16, 16, 16);
    private static final VoxelShape SOUTH = box(0, 0, 0, 16, 16, 10);
    private static final VoxelShape EAST = box(0, 0, 0, 10, 16, 16);
    private static final VoxelShape WEST = box(6, 0, 0, 16, 16, 16);

    DeadSideFlowerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACE, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face = context.getClickedFace();
        return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACE, face) : null;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACE, rotation.rotate(state.getValue(FACE)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACE)) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> throw new IllegalStateException("Dead side flower must face horizontally");
        };
    }
}
