package com.vampirebiomes.content;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The shared placement filter for Dead and Profane Tall Grass. */
public final class TallGrassFamilyBlock extends DoublePlantBlock implements LiquidBlockContainer {
    private static final Set<Identifier> CUSTOM_SOILS = Set.of(
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_grass"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_dirt"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_dirt_bones"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_grass"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_dirt"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_dirt_bones"));
    private static final VoxelShape LOWER_SHAPE = box(5.25, 0, 5.25, 11, 12.75, 11);
    private static final VoxelShape UPPER_SHAPE = box(5.25, 3.25, 5.25, 11, 16, 11);
    private static final double SEED_CHANCE = 0.15;

    public TallGrassFamilyBlock(Properties properties) {
        super(properties.noCollision().instabreak().replaceable());
    }

    @Override
    protected boolean mayPlaceOn(BlockState soil, BlockGetter level, BlockPos pos) {
        return soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.DIRT) || soil.is(Blocks.PODZOL)
                || soil.is(Blocks.COARSE_DIRT) || soil.is(Blocks.ROOTED_DIRT) || soil.is(Blocks.MYCELIUM)
                || CUSTOM_SOILS.contains(BuiltInRegistries.BLOCK.getKey(soil.getBlock()));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var pos = context.getClickedPos();
        // Both source items can be used on the listed soils, not on a clicked replaceable block.
        if (context.getClickedFace() != Direction.UP || context.replacingClickedOnBlock()
                || level.getBlockState(pos).is(this) || !level.getFluidState(pos).isEmpty()) {
            return null;
        }
        var upper = level.getBlockState(pos.above());
        // Bedrock's before-place callback rejects even replaceable vegetation in the upper cell.
        return upper.isAir() || upper.getBlock() instanceof LiquidBlock ? super.getStateForPlacement(context) : null;
    }

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                || !level.getGameRules().get(GameRules.BLOCK_DROPS)) return;
        var silkTouch = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH);
        if (EnchantmentHelper.getItemEnchantmentLevel(silkTouch, tool) != 0) return;

        // Bedrock checks the same entry chance both when selecting candidates and when resolving
        // the selected entry (main.js:8177, 8213). The sole seed entry must pass both checks.
        var random = level.getRandom();
        if (random.nextDouble() < SEED_CHANCE && random.nextDouble() < SEED_CHANCE) {
            popResource(level, pos, new ItemStack(Items.WHEAT_SEEDS));
        }
        // Independent pool: Java supplies the pre-wear tool for the mined half only.
        if (tool.is(Items.SHEARS)) {
            popResource(level, pos, new ItemStack(asItem()));
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? UPPER_SHAPE : LOWER_SHAPE;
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
