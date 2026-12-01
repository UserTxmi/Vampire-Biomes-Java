package com.vampirebiomes.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Paired placement and support for Eye Tall Plant and Soul Plant. */
public final class NativeAnimatedTallPlantFamily extends DoublePlantBlock {
    private static final Set<Identifier> COMMON_SOILS = Set.of(
            id("profane_grass"), id("profane_dirt"), id("profane_dirt_bones"),
            id("dead_grass"), id("dead_dirt"), id("dead_dirt_bones"));
    private static final Identifier PLASMATIC_GRASS = id("plasmatic_grass");
    private static final VoxelShape LOWER_SHAPE = box(5.25, 0, 5.25, 11, 12.75, 11);
    private static final VoxelShape UPPER_SHAPE = box(5.25, 3.25, 5.25, 11, 16, 11);
    private final boolean supportsPlasmaticGrass;

    public NativeAnimatedTallPlantFamily(Properties properties, boolean supportsPlasmaticGrass) {
        super(properties.noCollision().instabreak().replaceable().noLootTable());
        this.supportsPlasmaticGrass = supportsPlasmaticGrass;
    }

    @Override
    protected boolean mayPlaceOn(BlockState soil, BlockGetter level, BlockPos pos) {
        // Intersection of the source block filter and item use_on. The latter lists
        // logs not allowed by the former; tagged plants are not item supports.
        var id = BuiltInRegistries.BLOCK.getKey(soil.getBlock());
        return COMMON_SOILS.contains(id) || (supportsPlasmaticGrass && PLASMATIC_GRASS.equals(id))
                || soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT) || soil.is(Blocks.PODZOL)
                || soil.is(Blocks.COARSE_DIRT) || soil.is(Blocks.ROOTED_DIRT) || soil.is(Blocks.MYCELIUM);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        // This slice covers dry placement only. A replaceable plant is not empty headroom.
        if (context.getClickedFace() != Direction.UP || context.replacingClickedOnBlock()
                || level.getBlockState(pos).is(this) || !level.getFluidState(pos).isEmpty()
                || !level.getBlockState(pos.above()).isAir()) {
            return null;
        }
        return super.getStateForPlacement(context);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? UPPER_SHAPE : LOWER_SHAPE;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
