package com.vampirebiomes.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Dry placement and support for the source Red Spider Lilly. */
public final class NativeSpiderLillyBlock extends VegetationBlock {
    private static final VoxelShape SELECTION = box(2, 0, 2, 14, 12, 14);
    private static final Set<Identifier> CUSTOM_SOILS = Set.of(
            soil("profane_grass"), soil("profane_dirt"), soil("profane_dirt_bones"),
            soil("dead_grass"), soil("dead_dirt"), soil("dead_dirt_bones"));

    public NativeSpiderLillyBlock(Properties properties) {
        super(properties.noCollision().instabreak().replaceable().noLootTable());
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getClickedFace() == Direction.UP && !context.replacingClickedOnBlock()
                && context.getLevel().getFluidState(context.getClickedPos()).isEmpty()
                ? super.getStateForPlacement(context) : null;
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL)
                || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.MYCELIUM)
                || CUSTOM_SOILS.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SELECTION;
    }

    private static Identifier soil(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
