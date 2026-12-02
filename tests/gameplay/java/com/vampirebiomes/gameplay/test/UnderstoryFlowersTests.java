package com.vampirebiomes.gameplay.test;

import java.util.List;
import com.vampirebiomes.content.DespairFlowerBlock;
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

public final class UnderstoryFlowersTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 4, 8);
    private static final List<String> FLOWERS = List.of("dead_flower", "despair_flower", "midnight_flower");

    @Override
    public void onInitialize() {
        for (var name : FLOWERS) {
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_understory_" + name),
                    test -> placement(test, name));
        }
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_understory_water"),
                UnderstoryFlowersTests::water);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_understory_despair_proximity"),
                UnderstoryFlowersTests::despairProximity);
    }

    private static void despairProximity(GameTestHelper test) {
        var flower = block(test, "despair_flower");
        var player = test.makeMockServerPlayerInLevel();
        var center = Vec3.atCenterOf(test.absolutePos(POS));
        var control = POS.east(3);
        var server = test.getLevel().getServer();
        test.setBlock(POS.below(), Blocks.DIRT);
        test.setBlock(control.below(), Blocks.DIRT);
        test.setBlock(control, flower);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setNoGravity(true); // Hold exact feet-to-flower-center distances during polling.
        player.snapTo(center.add(0, 0, -1.01));
        attempt(test, player, flower.asItem(), POS.below(), Direction.UP, true);
        test.assertBlockPresent(flower, POS);
        test.assertTrue(test.getBlockState(POS).getValue(DespairFlowerBlock.ACTIVE), "placement starts active");
        // Wait at least one full poll with the player just outside the radius.
        test.runAtTickTime(11, () -> {
            test.assertTrue(test.getBlockState(POS).getValue(DespairFlowerBlock.ACTIVE), "1.01 blocks is outside");
            player.snapTo(center.add(0, 0, -1));
        });
        test.runAtTickTime(22, () -> {
            test.assertFalse(test.getBlockState(POS).getValue(DespairFlowerBlock.ACTIVE), "exactly one block is inside");
            test.assertTrue(test.getBlockState(control).getValue(DespairFlowerBlock.ACTIVE), "distant flower remains active");
            player.snapTo(center.add(0.75, 0.75, 0));
        });
        test.runAtTickTime(33, () -> {
            try {
                test.assertBlockPresent(flower, POS);
                test.assertTrue(test.getBlockState(POS).getValue(DespairFlowerBlock.ACTIVE),
                        "diagonal distance greater than one reactivates the flower");
                test.assertBlockPresent(Blocks.DIRT, POS.below());
            } finally {
                server.getPlayerList().remove(player);
            }
            test.succeed();
        });
    }

    private record Channel(BlockPos target, Block initial, Block soil, boolean flooded, Block expected) {}

    private static void water(GameTestHelper test) {
        var dead = block(test, FLOWERS.get(0));
        var despair = block(test, FLOWERS.get(1));
        var midnight = block(test, FLOWERS.get(2));
        var channels = List.of(
                new Channel(POS.north(6), dead, Blocks.DIRT, true, Blocks.WATER),
                new Channel(POS.north(2), despair, block(test, "profane_grass"), true, Blocks.WATER),
                new Channel(POS.south(2), midnight, Blocks.DIRT, true, Blocks.WATER),
                new Channel(POS.south(6), midnight, Blocks.DIRT, false, midnight));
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

    private static void placement(GameTestHelper test, String name) {
        var flower = block(test, name);
        var item = BuiltInRegistries.ITEM.getOptional(id(name))
                .orElseThrow(() -> test.assertionException("Missing flower item"));
        test.assertTrue(item instanceof BlockItem placer && placer.getBlock() == flower && flower.asItem() == item,
                "expected a same-ID BlockItem");
        var itemStack = new ItemStack(item);
        test.assertValueEqual(itemStack.getMaxStackSize(), 64, "source stack limit");
        test.assertTrue(flower.getName().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("block.bg_vampirebiome." + name), "source block label key");
        test.assertTrue(itemStack.getHoverName().getContents() instanceof TranslatableContents translated
                && translated.getKey().equals("item.bg_vampirebiome." + name), "source item label key");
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
