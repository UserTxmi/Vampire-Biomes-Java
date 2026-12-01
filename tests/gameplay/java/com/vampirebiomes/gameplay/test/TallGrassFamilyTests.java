package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class TallGrassFamilyTests {
    private static final BlockPos SOIL = new BlockPos(8, 3, 8);
    private static final BlockPos LOWER = SOIL.above();
    private static final BlockPos UPPER = LOWER.above();

    private TallGrassFamilyTests() {
    }

    static void deadTallGrass(GameTestHelper test) {
        pairedGrass(test, "dead_tall_grass", "dead_grass");
    }

    static void profaneTallGrass(GameTestHelper test) {
        pairedGrass(test, "profane_tall_grass", "profane_grass");
    }

    private static void pairedGrass(GameTestHelper test, String name, String nativeSoil) {
        var plant = block(test, name);
        var soil = block(test, nativeSoil);
        var item = BuiltInRegistries.ITEM.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(name + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == plant,
                name + " item must place its matching block");
        var label = "block.vampirebiomes_tall_grass." + name;
        var stack = new ItemStack(item);
        test.assertValueEqual(stack.getMaxStackSize(), 64, "source stack limit");
        for (var displayName : List.of(plant.getName(), stack.getHoverName())) {
            test.assertTrue(displayName.getContents() instanceof TranslatableContents translated
                    && translated.getKey().equals(label), "unexpected translation key: " + displayName.getContents());
        }
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(SOIL.west(2))));
            test.setBlock(SOIL, soil);
            for (var obstruction : List.of(Blocks.STONE, Blocks.SHORT_GRASS)) {
                test.setBlock(UPPER, obstruction);
                reject(test, player, new ItemStack(item, 2), SOIL, Direction.UP, obstruction);
            }
            test.setBlock(UPPER, Blocks.AIR);
            test.setBlock(LOWER, Blocks.SHORT_GRASS);
            var onPlant = new ItemStack(item, 2);
            test.assertFalse(use(test, player, onPlant, LOWER, Direction.UP), "clicked vegetation is not source soil");
            test.assertValueEqual(onPlant.getCount(), 2, "rejected placement on vegetation stack");
            test.assertBlockPresent(Blocks.SHORT_GRASS, LOWER);
            test.assertBlockPresent(Blocks.AIR, UPPER);
            test.setBlock(LOWER, Blocks.AIR);
            test.setBlock(LOWER.east(), Blocks.STONE);
            reject(test, player, new ItemStack(item, 2), LOWER.east(), Direction.WEST, Blocks.AIR);
            test.setBlock(LOWER.east(), Blocks.AIR);
            for (var invalid : List.of(Blocks.STONE, Blocks.FARMLAND, block(test, "plasmatic_grass"))) {
                test.setBlock(SOIL, invalid);
                reject(test, player, new ItemStack(item, 2), SOIL, Direction.UP, Blocks.AIR);
                test.assertBlockPresent(invalid, SOIL);
            }

            test.setBlock(SOIL, soil);
            placePair(test, player, new ItemStack(item, 2), plant);
            test.assertBlockPresent(soil, SOIL);
            var replant = new ItemStack(item, 2);
            test.assertFalse(use(test, player, replant, SOIL, Direction.UP), "already planted pair must not consume an item");
            test.assertValueEqual(replant.getCount(), 2, "replant stack");
            assertPair(test, plant);
            breakAndCheck(test, player, UPPER);

            test.setBlock(SOIL, Blocks.ROOTED_DIRT);
            placePair(test, player, new ItemStack(item, 2), plant);
            breakAndCheck(test, player, LOWER);

            test.setBlock(SOIL, Blocks.DIRT);
            test.setBlock(UPPER, Blocks.WATER);
            placePair(test, player, new ItemStack(item, 2), plant);
            level.setBlockAndUpdate(test.absolutePos(SOIL), Blocks.STONE.defaultBlockState());
            test.assertBlockPresent(Blocks.STONE, SOIL);
            assertEmptyPair(test);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void placePair(GameTestHelper test, ServerPlayer player, ItemStack stack, Block plant) {
        test.assertTrue(use(test, player, stack, SOIL, Direction.UP), "valid Survival placement must succeed");
        test.assertValueEqual(stack.getCount(), 1, "placement consumes one item for both halves");
        assertPair(test, plant);
    }

    private static void assertPair(GameTestHelper test, Block plant) {
        test.assertBlockState(LOWER, plant.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        test.assertBlockState(UPPER, plant.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void breakAndCheck(GameTestHelper test, ServerPlayer player, BlockPos half) {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(half)), "Survival player could not break " + half);
        assertEmptyPair(test);
    }

    private static void assertEmptyPair(GameTestHelper test) {
        test.assertBlockPresent(Blocks.AIR, LOWER);
        test.assertBlockPresent(Blocks.AIR, UPPER);
    }

    private static void reject(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face,
                               Block expectedUpper) {
        test.assertFalse(use(test, player, stack, pos, face), "invalid placement succeeded at " + pos + " on " + face);
        test.assertValueEqual(stack.getCount(), 2, "rejected placement must not consume items");
        test.assertBlockPresent(Blocks.AIR, LOWER);
        test.assertBlockPresent(expectedUpper, UPPER);
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos target,
                               Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var absolute = test.absolutePos(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), stack, hand, hit).consumesAction();
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(name + " block not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
