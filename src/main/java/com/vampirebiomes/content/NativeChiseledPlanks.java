package com.vampirebiomes.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class NativeChiseledPlanks extends Block {
    public NativeChiseledPlanks(Properties properties) {
        super(properties.noOcclusion());
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 4;
    }
}
