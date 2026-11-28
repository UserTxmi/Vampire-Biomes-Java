package com.vampirebiomes.content.moss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class DeadHangingMossBlock extends Block implements LiquidBlockContainer {
    private static final EnumProperty<Bit> BLOCK_BIT = EnumProperty.create("block_bit", Bit.class);
    private static final VoxelShape SELECTION = Block.column(12, 0, 16);

    DeadHangingMossBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BLOCK_BIT, Bit.TIP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BLOCK_BIT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SELECTION;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getClickedFace() == Direction.DOWN && context.getLevel().getFluidState(context.getClickedPos()).isEmpty()
                ? defaultBlockState() : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var above = pos.above();
        var support = level.getBlockState(above);
        return support.is(this) || MultifaceBlock.canAttachTo(level, Direction.UP, above, support);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction face, BlockPos neighbor, BlockState neighborState, RandomSource random) {
        if (face == Direction.UP && !canSurvive(state, level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level instanceof ServerLevel server && placer instanceof Player) {
            setBit(server, pos.above(), Bit.MIDDLE);
        }
    }

    void makeTip(Level level, BlockPos pos) {
        setBit(level, pos, Bit.TIP);
    }

    private void setBit(Level level, BlockPos pos, Bit bit) {
        var state = level.getBlockState(pos);
        if (state.is(this) && state.getValue(BLOCK_BIT) != bit) {
            level.setBlock(pos, state.setValue(BLOCK_BIT, bit), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public boolean canPlaceLiquid(LivingEntity placer, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        return fluid.is(FluidTags.WATER);
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        // Water replaces the block outright; there is no waterlogged variant or shears loot.
        return fluid.is(FluidTags.WATER) && level.setBlock(pos, fluid.createLegacyBlock(), Block.UPDATE_ALL);
    }

    private enum Bit implements StringRepresentable {
        TIP("tip"), MIDDLE("middle");

        private final String name;

        Bit(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
