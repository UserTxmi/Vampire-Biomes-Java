package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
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

public final class NativeAnimatedTallPlantTests implements ModInitializer {
    private static final BlockPos SOIL = new BlockPos(8, 3, 8);
    private static final BlockPos LOWER = SOIL.above();
    private static final BlockPos UPPER = LOWER.above();

    @Override
    public void onInitialize() {
        register("eye", "eye_tall_plant", false);
        register("soul", "soul_plant", true);
    }

    private static void register(String suffix, String name, boolean plasmaticSupport) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_animated_tall_plant_" + suffix),
                test -> placement(test, name, plasmaticSupport));
    }

    private static void placement(GameTestHelper test, String name, boolean plasmaticSupport) {
        var plant = block(test, name);
        var item = BuiltInRegistries.ITEM.getOptional(id(name))
                .orElseThrow(() -> test.assertionException("Missing " + name + " item"));
        test.assertTrue(item instanceof BlockItem placer && placer.getBlock() == plant && plant.asItem() == item,
                "expected same-ID BlockItem");
        test.assertValueEqual(new ItemStack(item).getMaxStackSize(), 64, "source stack limit");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(LOWER.west(2))));
            test.setBlock(SOIL, Blocks.DIRT);
            test.setBlock(UPPER, Blocks.SHORT_GRASS);
            reject(test, player, new ItemStack(item, 2), SOIL, Direction.UP, Blocks.SHORT_GRASS);
            test.setBlock(UPPER, Blocks.AIR);
            test.setBlock(LOWER.east(), Blocks.STONE);
            reject(test, player, new ItemStack(item, 2), LOWER.east(), Direction.WEST, Blocks.AIR);
            test.setBlock(LOWER.east(), Blocks.AIR);
            test.setBlock(SOIL, Blocks.FARMLAND);
            reject(test, player, new ItemStack(item, 2), SOIL, Direction.UP, Blocks.AIR);
            test.assertBlockPresent(Blocks.FARMLAND, SOIL);

            var profane = block(test, "profane_grass");
            test.setBlock(SOIL, profane);
            placePair(test, player, new ItemStack(item, 2), plant);
            var repeat = new ItemStack(item, 2);
            test.assertFalse(use(test, player, repeat, SOIL, Direction.UP), "no same-species replant");
            test.assertValueEqual(repeat.getCount(), 2, "rejected replant count");
            assertPair(test, plant);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(UPPER)), "could not mine the upper half");
            assertEmpty(test);
            test.assertBlockPresent(profane, SOIL);

            var plasmatic = block(test, "plasmatic_grass");
            test.setBlock(SOIL, plasmatic);
            if (plasmaticSupport) {
                placePair(test, player, new ItemStack(item, 2), plant);
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(LOWER)), "could not mine the lower half");
                assertEmpty(test);
            } else {
                reject(test, player, new ItemStack(item, 2), SOIL, Direction.UP, Blocks.AIR);
            }
            test.assertBlockPresent(plasmatic, SOIL);
            test.setBlock(SOIL, Blocks.ROOTED_DIRT);
            placePair(test, player, new ItemStack(item, 2), plant);
            level.setBlockAndUpdate(test.absolutePos(SOIL), Blocks.STONE.defaultBlockState());
            test.assertBlockPresent(Blocks.STONE, SOIL);
            assertEmpty(test);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void placePair(GameTestHelper test, ServerPlayer player, ItemStack stack, Block plant) {
        test.assertTrue(use(test, player, stack, SOIL, Direction.UP), "valid top-face placement rejected");
        test.assertValueEqual(stack.getCount(), 1, "one item consumed for two halves");
        assertPair(test, plant);
    }

    private static void assertPair(GameTestHelper test, Block plant) {
        test.assertBlockState(LOWER, plant.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        test.assertBlockState(UPPER, plant.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void assertEmpty(GameTestHelper test) {
        test.assertBlockPresent(Blocks.AIR, LOWER);
        test.assertBlockPresent(Blocks.AIR, UPPER);
    }

    private static void reject(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos target, Direction face,
                               Block upper) {
        test.assertFalse(use(test, player, stack, target, face), "unexpected placement at " + target + " on " + face);
        test.assertValueEqual(stack.getCount(), 2, "rejected placement should not consume");
        test.assertBlockPresent(Blocks.AIR, LOWER);
        test.assertBlockPresent(upper, UPPER);
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos target, Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var pos = test.absolutePos(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), stack, hand, hit).consumesAction();
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException("Missing " + name + " block"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
