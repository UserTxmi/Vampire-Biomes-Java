package com.vampirebiomes.content.logs;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class ProfaneSaplingBlock extends Block implements LiquidBlockContainer {
    private static final VoxelShape SELECTION = box(2, 0, 2, 14, 12, 14);
    private static final Set<Identifier> SOILS = Set.of(
            Identifier.withDefaultNamespace("grass_block"), Identifier.withDefaultNamespace("dirt"),
            Identifier.withDefaultNamespace("podzol"), Identifier.withDefaultNamespace("coarse_dirt"),
            Identifier.withDefaultNamespace("rooted_dirt"), Identifier.withDefaultNamespace("mycelium"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_grass"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_dirt"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_dirt_bones"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_grass"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_dirt"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_dirt_bones"));

    ProfaneSaplingBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getClickedFace() == Direction.UP && context.getLevel().getFluidState(context.getClickedPos()).isEmpty()
                ? defaultBlockState() : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return SOILS.contains(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.below()).getBlock()));
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction direction, BlockPos neighborPos, BlockState neighbor, RandomSource random) {
        return direction == Direction.DOWN && !canSurvive(state, level, pos)
                ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, level, ticks, pos, direction, neighborPos, neighbor, random);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SELECTION;
    }

    @Override
    public boolean canPlaceLiquid(LivingEntity placer, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        return fluid.is(FluidTags.WATER);
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return fluid.is(FluidTags.WATER) && level.setBlock(pos, fluid.createLegacyBlock(), Block.UPDATE_ALL);
    }
}
