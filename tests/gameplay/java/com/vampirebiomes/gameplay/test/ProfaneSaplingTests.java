package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ProfaneSaplingTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_sapling");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private ProfaneSaplingTests() {
    }

    static void placement(GameTestHelper test) {
        placement(test, ID);
    }

    static void placement(GameTestHelper test, Identifier id, Block... additionalSoils) {
        var sapling = sapling(test, id);
        var soils = new ArrayList<>(List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.PODZOL,
                Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.MYCELIUM));
        soils.addAll(List.of(additionalSoils));
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var soil : soils) {
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(POS.below(), soil);
                var held = new ItemStack(sapling, 2);
                test.assertTrue(useOn(test, player, POS.below(), Direction.UP, held), "placement on " + soil);
                test.assertBlockPresent(sapling.getBlock(), POS);
                test.assertValueEqual(held.getCount(), 1, "placement on " + soil + " consumes one sapling");
                test.assertTrue(test.getBlockState(POS).getCollisionShape(level, test.absolutePos(POS)).isEmpty(),
                        "sapling collides on " + soil);
            }

            test.setBlock(POS, Blocks.AIR);
            test.setBlock(POS.below(), Blocks.STONE);
            reject(test, player, sapling, POS.below(), Direction.UP, "stone");

            // Give the destination valid soil below so rejection proves the clicked underside is invalid.
            test.setBlock(POS.below(), Blocks.DIRT);
            test.setBlock(POS.above(), Blocks.DIRT);
            reject(test, player, sapling, POS.above(), Direction.DOWN, "underside");
            test.assertBlockPresent(Blocks.DIRT, POS.below());
            test.assertBlockPresent(Blocks.DIRT, POS.above());
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void water(GameTestHelper test) {
        var sapling = sapling(test, ID);
        var level = test.getLevel();
        var source = POS.east();
        test.setBlock(POS.below(), Blocks.DIRT);
        test.setBlock(source.below(), Blocks.STONE);
        for (var cell : List.of(POS, source)) {
            test.setBlock(cell.north(), Blocks.STONE);
            test.setBlock(cell.south(), Blocks.STONE);
        }
        test.setBlock(POS.west(), Blocks.STONE);
        test.setBlock(source.east(), Blocks.STONE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            test.assertTrue(useOn(test, player, POS.below(), Direction.UP, new ItemStack(sapling)),
                    "sapling did not place before water flow");
            test.assertBlockPresent(sapling.getBlock(), POS);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.setBlock(source, Blocks.WATER);
        test.succeedWhen(() -> {
            var fluid = level.getFluidState(test.absolutePos(POS));
            test.assertTrue(fluid.is(FluidTags.WATER) && !fluid.isSource(), "flowing water did not reach the sapling");
            test.assertBlockPresent(Blocks.WATER, POS);
            test.assertBlockPresent(Blocks.DIRT, POS.below());
        });
    }

    private static BlockItem sapling(GameTestHelper test, Identifier id) {
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        if (!(item instanceof BlockItem blockItem) || blockItem.getBlock() != block || block.asItem() != item) {
            throw test.assertionException(id + " block/item mapping does not match");
        }
        return blockItem;
    }

    private static void reject(GameTestHelper test, ServerPlayer player, BlockItem sapling, BlockPos support,
                               Direction face, String label) {
        var held = new ItemStack(sapling, 2);
        test.assertFalse(useOn(test, player, support, face, held), "sapling accepted " + label);
        test.assertBlockPresent(Blocks.AIR, POS);
        test.assertValueEqual(held.getCount(), 2, "rejected " + label + " preserves the stack");
    }

    private static boolean useOn(GameTestHelper test, ServerPlayer player, BlockPos support, Direction face,
                                 ItemStack held) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, held);
        var absolute = test.absolutePos(support);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), held, hand, hit).consumesAction();
    }
}
