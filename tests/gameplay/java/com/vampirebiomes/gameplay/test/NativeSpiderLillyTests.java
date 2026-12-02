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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class NativeSpiderLillyTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 4, 8);
    private static final String NAME = "red_spider_lilly";

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_spider_lilly_placement"),
                NativeSpiderLillyTests::placement);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_spider_lilly_water"),
                NativeSpiderLillyTests::water);
    }

    private record Channel(BlockPos target, Block initial, Block soil, boolean flooded, Block expected) {}

    private static void water(GameTestHelper test) {
        var flower = block(test, NAME);
        var channels = List.of(
                new Channel(POS.north(3), flower, Blocks.DIRT, true, Blocks.WATER),
                new Channel(POS, flower, block(test, "profane_grass"), true, Blocks.WATER),
                new Channel(POS.south(3), flower, Blocks.DIRT, false, flower));
        for (var channel : channels) {
            var target = channel.target();
            var source = target.east();
            test.setBlock(target.below(), channel.soil());
            test.setBlock(source.below(), Blocks.STONE);
            for (var cell : List.of(target, source)) {
                test.setBlock(cell.north(), Blocks.STONE);
                test.setBlock(cell.south(), Blocks.STONE);
            }
            test.setBlock(target.west(), Blocks.STONE);
            test.setBlock(source.east(), Blocks.STONE);
            test.setBlock(source, Blocks.AIR);
            test.setBlock(target, channel.initial());
        }
        test.runAtTickTime(6, () -> {
            for (var channel : channels) {
                test.assertBlockPresent(channel.initial(), channel.target());
                if (channel.flooded()) test.setBlock(channel.target().east(), Blocks.WATER);
            }
        });
        test.runAtTickTime(18, () -> {
            for (var channel : channels) {
                var target = channel.target();
                test.assertBlockPresent(channel.expected(), target);
                test.assertBlockPresent(channel.soil(), target.below());
                var fluid = test.getLevel().getFluidState(test.absolutePos(target));
                var source = test.getLevel().getFluidState(test.absolutePos(target.east()));
                if (channel.flooded()) {
                    test.assertTrue(fluid.is(FluidTags.WATER) && !fluid.isSource(), "expected flowing water at " + target);
                    test.assertTrue(source.is(FluidTags.WATER) && source.isSource(), "adjacent source must remain at " + target.east());
                } else {
                    test.assertTrue(fluid.isEmpty() && source.isEmpty(), "dry control must stay dry at " + target);
                }
            }
            test.succeed();
        });
    }

    private static void placement(GameTestHelper test) {
        var flower = block(test, NAME);
        var item = BuiltInRegistries.ITEM.getOptional(id(NAME))
                .orElseThrow(() -> test.assertionException("Missing Spider Lilly item"));
        test.assertTrue(item instanceof BlockItem placer && placer.getBlock() == flower && flower.asItem() == item,
                "expected a same-ID BlockItem");
        var itemStack = new ItemStack(item);
        test.assertValueEqual(itemStack.getMaxStackSize(), 64, "source stack limit");
        test.assertTrue(flower.getName().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("block.bg_vampirebiome." + NAME), "source block label key");
        test.assertTrue(itemStack.getHoverName().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("item.bg_vampirebiome." + NAME), "source item label key");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            var soil = POS.below();
            for (var support : List.of(Blocks.STONE, Blocks.FARMLAND, block(test, "plasmatic_grass"))) {
                test.setBlock(soil, support);
                attempt(test, player, item, soil, Direction.UP, false);
                test.assertBlockPresent(support, soil);
                test.assertBlockPresent(Blocks.AIR, POS);
            }
            test.setBlock(soil, Blocks.DIRT);
            var side = POS.east();
            test.setBlock(side, Blocks.DIRT);
            attempt(test, player, item, side, Direction.WEST, false);
            test.assertBlockPresent(Blocks.AIR, POS);
            test.assertBlockPresent(Blocks.DIRT, side);
            test.setBlock(side, Blocks.AIR);
            test.setBlock(POS, Blocks.STONE);
            attempt(test, player, item, soil, Direction.UP, false);
            test.assertBlockPresent(Blocks.STONE, POS);
            test.setBlock(POS, Blocks.AIR);

            for (var support : List.of(Blocks.ROOTED_DIRT, block(test, "profane_grass"), block(test, "dead_dirt"))) {
                test.setBlock(soil, support);
                attempt(test, player, item, soil, Direction.UP, true);
                test.assertBlockPresent(flower, POS);
                test.assertBlockPresent(support, soil);
                var state = test.getBlockState(POS);
                var pos = test.absolutePos(POS);
                test.assertTrue(state.getCollisionShape(level, pos).isEmpty(), "source has no collision");
                test.assertValueEqual(state.getShape(level, pos).bounds(), new AABB(0.125, 0, 0.125, 0.875, 0.75, 0.875),
                        "source 12x12x12 selection");
                level.setBlockAndUpdate(test.absolutePos(soil), Blocks.STONE.defaultBlockState());
                test.assertBlockPresent(Blocks.AIR, POS);
            }
            // The existing vanilla flower remains placeable on grass through the same item-use path.
            test.setBlock(soil, Blocks.GRASS_BLOCK);
            attempt(test, player, Items.POPPY, soil, Direction.UP, true);
            test.assertBlockPresent(Blocks.POPPY, POS);
            test.assertBlockPresent(Blocks.GRASS_BLOCK, soil);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void attempt(GameTestHelper test, ServerPlayer player, Item item, BlockPos target,
                                Direction face, boolean accepted) {
        var hand = InteractionHand.MAIN_HAND;
        var stack = new ItemStack(item, 2);
        player.setItemInHand(hand, stack);
        var pos = test.absolutePos(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        test.assertValueEqual(player.gameMode.useItemOn(player, test.getLevel(), stack, hand, hit).consumesAction(),
                accepted, "item-use result on " + target + " " + face);
        test.assertValueEqual(stack.getCount(), accepted ? 1 : 2, "exact held item count");
    }

    private static Block block(GameTestHelper test, String path) {
        return BuiltInRegistries.BLOCK.getOptional(id(path)).orElseThrow(() -> test.assertionException("Missing block " + path));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
