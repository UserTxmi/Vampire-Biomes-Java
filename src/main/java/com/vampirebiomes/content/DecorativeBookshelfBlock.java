package com.vampirebiomes.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

final class DecorativeBookshelfBlock extends Block {
    DecorativeBookshelfBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 4;
    }
}
