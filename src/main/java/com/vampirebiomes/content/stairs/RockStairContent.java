package com.vampirebiomes.content.stairs;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class RockStairContent implements ModInitializer {
    @Override
    public void onInitialize() {
        register("rocks");
        register("mossy_rocks");
        register("plasmatic_bricks");
    }

    private static void register(String baseName) {
        var name = baseName + "_stair";
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var description = "block.vampirebiomes_stairs." + name;
        var base = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", baseName))
                .orElseThrow();
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        var properties = Block.Properties.ofLegacyCopy(base).strength(TimedStairBlock.HARDNESS, 6.63F)
                .setId(blockKey).overrideDescription(description);
        var baseState = base.defaultBlockState();
        var stair = Registry.register(BuiltInRegistries.BLOCK, blockKey, baseName.equals("plasmatic_bricks")
                ? new TimedStairBlock(baseState, properties)
                : new RockStairBlock(baseState, properties));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        var item = Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(stair, new Item.Properties().setId(itemKey).overrideDescription(description)));
        var building = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("building_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(building).register(output -> output.accept(item));
    }

    private static class TimedStairBlock extends StairBlock {
        // Java divides hand progress by 100 for a block that requires the correct tool.
        private static final float HARDNESS = 133F / 100F;

        private TimedStairBlock(BlockState base, Properties properties) {
            super(base, properties);
        }

        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
            var stack = player.getMainHandItem();
            int ticks = switch (stack.getItem()) {
                case Item tool when tool == Items.WOODEN_PICKAXE -> 39;
                case Item tool when tool == Items.IRON_PICKAXE -> 37;
                case Item tool when tool == Items.STONE_PICKAXE || tool == Items.DIAMOND_PICKAXE
                        || tool == Items.NETHERITE_PICKAXE || tool == Items.GOLDEN_PICKAXE -> 38;
                default -> 0;
            };
            float vanilla = super.getDestroyProgress(state, player, level, pos);
            if (ticks == 0) return vanilla;

            // Replace the base tool contribution with the source timing, leaving vanilla mining modifiers intact.
            float baseSpeed = stack.getDestroySpeed(state);
            float efficiency = baseSpeed > 1F ? (float) player.getAttributeValue(Attributes.MINING_EFFICIENCY) : 0F;
            return vanilla / (baseSpeed + efficiency) * (HARDNESS * 30F / ticks + efficiency);
        }
    }

    private static final class RockStairBlock extends TimedStairBlock {
        private static final VoxelShape BOTTOM_COLLISION = Block.box(0, 0, 0, 16, 8, 16);
        private static final VoxelShape TOP_COLLISION = Block.box(0, 8, 0, 16, 16, 16);

        private RockStairBlock(BlockState base, Properties properties) {
            super(base, properties);
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                               CollisionContext context) {
            return state.getValue(HALF) == Half.BOTTOM ? BOTTOM_COLLISION : TOP_COLLISION;
        }
    }
}
