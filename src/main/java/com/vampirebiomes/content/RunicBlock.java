package com.vampirebiomes.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

class RunicBlock extends Block {
    RunicBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }

    static final class Activated extends RunicBlock {
        private static final BooleanProperty IS_BREAKABLE = BooleanProperty.create("is_breakable");

        Activated(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(IS_BREAKABLE, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(IS_BREAKABLE);
        }
    }
}
