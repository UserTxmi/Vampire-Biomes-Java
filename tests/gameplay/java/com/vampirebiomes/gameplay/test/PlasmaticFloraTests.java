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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PlasmaticFloraTests implements ModInitializer {
    private static final List<Plant> PLANTS = List.of(new Plant("lost", false), new Plant("tear", true));
    private static final BlockPos TARGET = new BlockPos(8, 4, 8);

    private record Plant(String name, boolean paired) {
        String path() { return name + "_plant"; }
    }

    @Override
    public void onInitialize() {
        for (var plant : PLANTS) {
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasmatic_flora_" + plant.name()),
                    test -> placementAndWater(test, plant));
        }
    }

    private static void placementAndWater(GameTestHelper test, Plant plant) {
        var flower = block(test, plant.path());
        var item = BuiltInRegistries.ITEM.getOptional(id(plant.path()))
                .orElseThrow(() -> test.assertionException("Missing item " + plant.path()));
        test.assertTrue(item instanceof BlockItem placer && placer.getBlock() == flower && flower.asItem() == item,
                "same-ID BlockItem");
        test.assertValueEqual(new ItemStack(item).getMaxStackSize(), 64, "source stack limit");
        test.assertTrue(flower.getName().getContents() instanceof TranslatableContents blockName
                && blockName.getKey().equals("block.bg_vampirebiome." + plant.path()), "block display key");
        test.assertTrue(new ItemStack(item).getHoverName().getContents() instanceof TranslatableContents itemName
                && itemName.getKey().equals("item.bg_vampirebiome." + plant.path()), "item display key");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        var dirt = block(test, "plasmatic_grass");
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TARGET.west(2))));
            for (var invalid : List.of(Blocks.FARMLAND, block(test, "profane_log"))) {
                test.setBlock(TARGET.below(), invalid);
                use(test, player, new ItemStack(item, 2), TARGET.below(), Direction.UP, false);
                test.assertBlockPresent(invalid, TARGET.below());
                test.assertBlockPresent(Blocks.AIR, TARGET);
                test.assertBlockPresent(Blocks.AIR, TARGET.above());
            }
            test.setBlock(TARGET.below(), dirt);
            test.setBlock(TARGET.east(), Blocks.STONE);
            use(test, player, new ItemStack(item, 2), TARGET.east(), Direction.WEST, false);
            test.assertBlockPresent(Blocks.AIR, TARGET);
            test.assertBlockPresent(Blocks.AIR, TARGET.above());
            test.assertBlockPresent(Blocks.STONE, TARGET.east());
            test.setBlock(TARGET.east(), Blocks.AIR);
            if (plant.paired()) {
                test.setBlock(TARGET.above(), Blocks.SHORT_GRASS);
                use(test, player, new ItemStack(item, 2), TARGET.below(), Direction.UP, false);
                test.assertBlockPresent(Blocks.AIR, TARGET);
                test.assertBlockPresent(Blocks.SHORT_GRASS, TARGET.above());
                test.setBlock(TARGET.above(), Blocks.AIR);
            }
            use(test, player, new ItemStack(item, 2), TARGET.below(), Direction.UP, true);
            assertPlant(test, flower, plant, TARGET);
            test.assertBlockPresent(dirt, TARGET.below());
            if (plant.paired()) {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(TARGET.above())), "mine upper half");
                test.assertBlockPresent(Blocks.AIR, TARGET);
                test.assertBlockPresent(Blocks.AIR, TARGET.above());
            } else {
                test.setBlock(TARGET.below(), Blocks.STONE);
                test.assertBlockPresent(Blocks.AIR, TARGET);
            }
            test.setBlock(TARGET.below(), dirt);
            use(test, player, new ItemStack(item, 2), TARGET.below(), Direction.UP, true);
            assertPlant(test, flower, plant, TARGET);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        var source = TARGET.east();
        test.setBlock(source.below(), Blocks.STONE);
        for (var cell : List.of(TARGET, source)) {
            test.setBlock(cell.north(), Blocks.STONE);
            test.setBlock(cell.south(), Blocks.STONE);
        }
        test.setBlock(TARGET.west(), Blocks.STONE);
        test.setBlock(source.east(), Blocks.STONE);
        test.runAtTickTime(6, () -> {
            assertPlant(test, flower, plant, TARGET);
            test.setBlock(source, Blocks.WATER);
        });
        test.runAtTickTime(18, () -> {
            test.assertBlockPresent(Blocks.WATER, TARGET);
            var fluid = level.getFluidState(test.absolutePos(TARGET));
            test.assertTrue(fluid.is(FluidTags.WATER) && !fluid.isSource(), "flow replaces the plant without waterlogging");
            test.assertBlockPresent(Blocks.AIR, TARGET.above());
            test.assertBlockPresent(dirt, TARGET.below());
            test.assertTrue(level.getFluidState(test.absolutePos(source)).isSource(), "water source preserved");
            test.succeed();
        });
    }

    private static void assertPlant(GameTestHelper test, Block flower, Plant plant, BlockPos pos) {
        var state = flower.defaultBlockState();
        if (plant.paired()) {
            test.assertBlockState(pos, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
            test.assertBlockState(pos.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
            assertShape(test, pos, new AABB(5.25 / 16, 0, 5.25 / 16, 11 / 16.0, 12.75 / 16, 11 / 16.0));
            assertShape(test, pos.above(), new AABB(5.25 / 16, 3.25 / 16, 5.25 / 16, 11 / 16.0, 1, 11 / 16.0));
        } else {
            test.assertBlockState(pos, state);
            test.assertBlockPresent(Blocks.AIR, pos.above());
            assertShape(test, pos, new AABB(0.125, 0, 0.125, 0.875, 0.75, 0.875));
        }
    }

    private static void assertShape(GameTestHelper test, BlockPos pos, AABB expected) {
        var level = test.getLevel();
        var absolute = test.absolutePos(pos);
        var state = test.getBlockState(pos);
        test.assertTrue(state.getCollisionShape(level, absolute).isEmpty(), "no source collision");
        test.assertValueEqual(state.getShape(level, absolute).bounds(), expected, "source selection box");
    }

    private static void use(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos target,
                            Direction face, boolean accepted) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var pos = test.absolutePos(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        test.assertValueEqual(player.gameMode.useItemOn(player, test.getLevel(), stack, hand, hit).consumesAction(),
                accepted, "placement on " + target + " " + face);
        test.assertValueEqual(stack.getCount(), accepted ? 1 : 2, "exact held count");
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name)).orElseThrow(() -> test.assertionException("Missing block " + name));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
