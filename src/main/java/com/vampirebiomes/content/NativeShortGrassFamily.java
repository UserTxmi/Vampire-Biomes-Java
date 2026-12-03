package com.vampirebiomes.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Shared one-cell behavior for Dead and Profane Short Grass. */
public final class NativeShortGrassFamily extends VegetationBlock implements LiquidBlockContainer {
    private static final VoxelShape SELECTION = box(2, 0, 2, 14, 12, 14);
    private static final Set<Identifier> CUSTOM_SOILS = Set.of(
            soil("profane_grass"), soil("profane_dirt"), soil("profane_dirt_bones"),
            soil("dead_grass"), soil("dead_dirt"), soil("dead_dirt_bones"));

    public static NativeShortGrassFamily dead(Properties properties) {
        return new NativeShortGrassFamily(properties.mapColor(MapColor.TERRACOTTA_GRAY));
    }

    public static NativeShortGrassFamily profane(Properties properties) {
        return new NativeShortGrassFamily(properties.mapColor(MapColor.TERRACOTTA_BROWN));
    }

    private NativeShortGrassFamily(Properties properties) {
        super(properties.noCollision().noOcclusion().replaceable().instabreak().pushReaction(PushReaction.POPPED));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getClickedFace() == Direction.UP && !context.replacingClickedOnBlock()
                && context.getLevel().getFluidState(context.getClickedPos()).isEmpty()
                ? super.getStateForPlacement(context) : null;
    }

    @Override
    protected boolean mayPlaceOn(BlockState soil, BlockGetter level, BlockPos pos) {
        return soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT) || soil.is(Blocks.PODZOL)
                || soil.is(Blocks.COARSE_DIRT) || soil.is(Blocks.ROOTED_DIRT) || soil.is(Blocks.MYCELIUM)
                || CUSTOM_SOILS.contains(BuiltInRegistries.BLOCK.getKey(soil.getBlock()));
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

    private static Identifier soil(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
