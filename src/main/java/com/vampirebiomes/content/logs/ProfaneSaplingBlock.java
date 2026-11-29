package com.vampirebiomes.content.logs;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;

final class ProfaneSaplingBlock extends SoilPlantBlock implements BonemealableBlock {
    private final ProfaneTreeGrowth.Family family;

    ProfaneSaplingBlock(Properties properties, ProfaneTreeGrowth.Family family) {
        super(properties);
        this.family = family;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        var above = pos.above();
        if (!level.isOutsideBuildHeight(above) && level.isLoaded(above)
                && ProfaneTreeGrowth.isAirOrWater(level.getBlockState(above)) && random.nextFloat() < 0.125F) {
            ProfaneTreeGrowth.grow(level, pos, random, family);
        }
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, BonemealSource source) {
        // The source consumes bone meal even when the roll or volume check fails.
        return true;
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state,
                                     BonemealSource source) {
        return random.nextFloat() < 0.45F;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state,
                                BonemealSource source) {
        ProfaneTreeGrowth.grow(level, pos, random, family);
    }

}
