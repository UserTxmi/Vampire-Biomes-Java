package com.vampirebiomes.content;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

class RunicBlock extends Block {
    RunicBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.FACING);
    }

    static final class Cloth extends RunicBlock {
        private static final BooleanProperty ACCEPTS_OFFERS = BooleanProperty.create("accepts_offers");
        private static final IntegerProperty ITEM_INDEX = IntegerProperty.create("item_index", 0, 3);
        private static final BooleanProperty UNDESTROYABLE = BooleanProperty.create("undestroyable");

        Cloth(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(ACCEPTS_OFFERS, false)
                    .setValue(ITEM_INDEX, 0).setValue(UNDESTROYABLE, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(ACCEPTS_OFFERS, ITEM_INDEX, UNDESTROYABLE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace());
        }

        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
            return state.getValue(UNDESTROYABLE) ? 0.0F : super.getDestroyProgress(state, player, level, pos);
        }

        @Override
        protected void onExplosionHit(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion,
                                      BiConsumer<ItemStack, BlockPos> dropConsumer) {
            if (!state.getValue(UNDESTROYABLE)) {
                super.onExplosionHit(state, level, pos, explosion, dropConsumer);
            }
        }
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
