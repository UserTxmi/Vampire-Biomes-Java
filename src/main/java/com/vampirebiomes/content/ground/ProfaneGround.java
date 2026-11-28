package com.vampirebiomes.content.ground;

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
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

public final class ProfaneGround {
    private static final String NAMESPACE = "bg_vampirebiome";

    private ProfaneGround() {
    }

    public static void initialize() {
        var dirt = register("profane_dirt");
        var bones = register("profane_dirt_bones");
        var natural = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("natural_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(natural).register(output -> {
            output.accept(dirt);
            output.accept(bones);
        });
    }

    private static BlockItem register(String name) {
        var id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
        var description = "block.vampirebiomes_ground." + name;
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        // Java's fixed map palette has no exact match for either Profane Dirt shade.
        var properties = Block.Properties.of().mapColor(MapColor.COLOR_GRAY).sound(SoundType.GRAVEL)
                .strength(13F / 30F, 0.65F).noOcclusion().setId(blockKey).overrideDescription(description);
        var block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new GroundBlock(properties));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).overrideDescription(description)));
    }

    private static final class GroundBlock extends Block {
        private GroundBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected int getLightDampening(BlockState state) {
            return 4;
        }

        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
            var stack = player.getMainHandItem();
            var item = stack.getItem();
            float vanilla = super.getDestroyProgress(state, player, level, pos);
            // 20 ticks/sec: 0.65 s by hand, 0.15 s with stone, 0.20 s with the other source shovels.
            // Keep vanilla's situational modifiers and replace only the item's base contribution.
            int ticks = switch (item) {
                case Item shovel when shovel == Items.STONE_SHOVEL -> 3;
                case Item shovel when shovel == Items.WOODEN_SHOVEL || shovel == Items.IRON_SHOVEL
                        || shovel == Items.DIAMOND_SHOVEL || shovel == Items.NETHERITE_SHOVEL
                        || shovel == Items.GOLDEN_SHOVEL -> 4;
                default -> 0;
            };
            if (ticks == 0) {
                return vanilla;
            }
            float baseSpeed = stack.getDestroySpeed(state);
            // Vanilla adds Mining Efficiency before the multiplicative penalties, but only for base speeds > 1.
            float efficiency = baseSpeed > 1F ? (float) player.getAttributeValue(Attributes.MINING_EFFICIENCY) : 0F;
            return vanilla / (baseSpeed + efficiency) * (13F / ticks + efficiency);
        }
    }
}
