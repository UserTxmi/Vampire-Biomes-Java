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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Factories for the single-cell Lost Plant and paired Tear Plant. */
public final class NativePlasmaticFlora {
    private NativePlasmaticFlora() {}

    public static Block lost(Block.Properties properties) {
        return new LostPlant(properties);
    }

    public static Block tear(Block.Properties properties) {
        // Same dry item-placement intersection, paired removal and water-pop
        // rule as Soul Plant. Do not attach a loot handler to this shared block.
        return new NativeAnimatedTallPlantFamily(properties, true);
    }

    private static final class LostPlant extends VegetationBlock implements LiquidBlockContainer {
        private static final VoxelShape SELECTION = box(2, 0, 2, 14, 12, 14);
        private static final Set<Identifier> SOILS = Set.of(
                soil("profane_grass"), soil("profane_dirt"), soil("profane_dirt_bones"),
                soil("dead_grass"), soil("dead_dirt"), soil("dead_dirt_bones"), soil("plasmatic_grass"));

        private LostPlant(Properties properties) {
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
            // Logs appear only in the item list, not the block's placement filter.
            return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.PODZOL)
                    || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.ROOTED_DIRT) || state.is(Blocks.MYCELIUM)
                    || SOILS.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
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

        private static Identifier soil(String path) {
            return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
        }
    }
}
