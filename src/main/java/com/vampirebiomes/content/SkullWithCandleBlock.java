package com.vampirebiomes.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

final class SkullWithCandleBlock extends Block {
    private static final BooleanProperty IS_LIT = BooleanProperty.create("is_lit");

    SkullWithCandleBlock(Properties properties) {
        super(properties.lightLevel(state -> state.getValue(IS_LIT) ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(IS_LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, IS_LIT);
    }
}
