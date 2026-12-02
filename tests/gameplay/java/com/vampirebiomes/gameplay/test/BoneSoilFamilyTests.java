package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class BoneSoilFamilyTests implements ModInitializer {
    private static final BlockPos SOIL = new BlockPos(8, 4, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_soil_family"),
                BoneSoilFamilyTests::testFamily);
    }

    private static void testFamily(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(SOIL.west(2))));
            player.setOnGround(true);
            test.setBlock(SOIL.below(), Blocks.STONE);
            for (var name : List.of("dead_dirt_bones", "profane_dirt_bones")) {
                var block = BuiltInRegistries.BLOCK.getOptional(id(name))
                        .orElseThrow(() -> test.assertionException("Missing bone soil " + name));
                var item = BuiltInRegistries.ITEM.getOptional(id(name))
                        .orElseThrow(() -> test.assertionException("Missing bone-soil item " + name));
                test.assertTrue(item instanceof BlockItem placer && placer.getBlock() == block && block.asItem() == item,
                        name + ": same-ID BlockItem");
                var held = new ItemStack(item, 2);
                String key = "block.vampirebiomes_ground." + name;
                for (var display : List.of(block.getName(), held.getHoverName())) {
                    test.assertTrue(display.getContents() instanceof TranslatableContents contents
                            && contents.getKey().equals(key), name + ": ground label key");
                }
                test.setBlock(SOIL, Blocks.AIR);
                test.setBlock(SOIL.above(), Blocks.AIR);
                var hand = InteractionHand.MAIN_HAND;
                player.setItemInHand(hand, held);
                var support = test.absolutePos(SOIL.below());
                var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5), Direction.UP, support, false);
                test.assertTrue(player.gameMode.useItemOn(player, level, held, hand, hit).consumesAction(), name + ": place soil");
                test.assertValueEqual(held.getCount(), 1, name + ": consumes one soil");
                test.assertBlockPresent(block, SOIL);
                var state = test.getBlockState(SOIL);
                var pos = test.absolutePos(SOIL);
                var cube = new AABB(0, 0, 0, 1, 1, 1);
                test.assertValueEqual(state.getShape(level, pos).bounds(), cube, name + ": full selection");
                test.assertValueEqual(state.getCollisionShape(level, pos).bounds(), cube, name + ": full collision");
                test.assertValueEqual(state.getLightDampening(), 4, name + ": source light dampening");
                test.assertValueEqual(block.getExplosionResistance(), 0.65F, name + ": source resistance");
                test.assertTrue(state.is(BlockTags.MINEABLE_WITH_SHOVEL), name + ": shovel tag");
                player.setItemInHand(hand, ItemStack.EMPTY);
                assertProgress(test, state.getDestroyProgress(player, level, pos), 1 / 13F, name + ": bare hand");
                for (var shovel : List.of(Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
                        Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL, Items.GOLDEN_SHOVEL)) {
                    player.setItemInHand(hand, new ItemStack(shovel));
                    assertProgress(test, state.getDestroyProgress(player, level, pos),
                            shovel == Items.STONE_SHOVEL ? 1 / 3F : 1 / 4F, name + ": " + shovel);
                }
                // The archived Red Spider Lilly item and block both explicitly list both soils.
                var flower = BuiltInRegistries.ITEM.getOptional(id("red_spider_lilly")).orElseThrow();
                var plant = new ItemStack(flower, 2);
                player.setItemInHand(hand, plant);
                var top = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
                test.assertTrue(player.gameMode.useItemOn(player, level, plant, hand, top).consumesAction(), name + ": support Lilly");
                test.assertValueEqual(plant.getCount(), 1, name + ": consumes one plant");
                test.assertBlockPresent(((BlockItem) flower).getBlock(), SOIL.above());
                test.assertBlockPresent(block, SOIL);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertProgress(GameTestHelper test, float actual, float expected, String label) {
        test.assertTrue(Math.abs(actual - expected) < 0.00001F, label + ": expected " + expected + " got " + actual);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
