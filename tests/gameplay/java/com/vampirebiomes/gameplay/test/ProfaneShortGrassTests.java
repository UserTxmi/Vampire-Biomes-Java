package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ProfaneShortGrassTests {
    private static final Identifier ID = id("profane_short_grass");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private ProfaneShortGrassTests() {
    }

    static void placement(GameTestHelper test) {
        placement(test, ID);
    }

    static void placement(GameTestHelper test, Identifier id) {
        placement(test, id, List.of());
    }

    static void placement(GameTestHelper test, Identifier id, List<Identifier> additionalSoils) {
        var grass = grass(test, id);
        test.assertValueEqual(new ItemStack(grass).getMaxStackSize(), 64, "plant item stack limit");
        var soils = new ArrayList<>(List.of(Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.PODZOL,
                Blocks.COARSE_DIRT, Blocks.ROOTED_DIRT, Blocks.MYCELIUM, block(test, id("profane_dirt")),
                block(test, id("profane_dirt_bones"))));
        for (var soil : additionalSoils) {
            soils.add(block(test, soil));
        }
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            for (var soil : soils) {
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(POS.below(), soil);
                var held = new ItemStack(grass, 2);
                test.assertTrue(useOn(test, player, held, POS.below(), Direction.UP), "grass rejected " + soil);
                test.assertBlockPresent(grass, POS);
                test.assertBlockPresent(soil, POS.below());
                test.assertValueEqual(held.getCount(), 1, "placement consumes one grass on " + soil);
            }

            var state = test.getBlockState(POS);
            var absolute = test.absolutePos(POS);
            test.assertTrue(state.getCollisionShape(level, absolute).isEmpty(), id + " has collision");
            test.assertValueEqual(state.getShape(level, absolute).bounds(),
                    new AABB(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 12 / 16.0, 14 / 16.0), "selection box");
            test.assertValueEqual(state.getDestroySpeed(level, absolute), 0F, "instant mining hardness");
            test.assertValueEqual(grass.getExplosionResistance(), 0F, "explosion resistance");
            test.assertValueEqual(state.getPistonPushReaction(), PushReaction.POPPED, "pistons pop " + id);

            var stone = new ItemStack(Blocks.STONE, 2);
            test.assertTrue(useOn(test, player, stone, POS.below(), Direction.UP), "stone could not replace grass");
            test.assertBlockPresent(Blocks.STONE, POS);
            test.assertValueEqual(stone.getCount(), 1, "replacement consumes one stone");
            test.setBlock(POS, Blocks.AIR);
            test.setBlock(POS.below(), Blocks.STONE);
            reject(test, player, grass, Blocks.STONE, POS.below(), Direction.UP);

            // Leave valid soil under the destination to isolate the clicked-face requirement.
            test.setBlock(POS.below(), Blocks.DIRT);
            test.setBlock(POS.above(), Blocks.DIRT);
            reject(test, player, grass, Blocks.DIRT, POS.above(), Direction.DOWN);
            test.setBlock(POS.east(), Blocks.DIRT);
            reject(test, player, grass, Blocks.DIRT, POS.east(), Direction.WEST);
            test.assertBlockPresent(Blocks.DIRT, POS.below());
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void water(GameTestHelper test) {
        water(test, ID);
    }

    static void water(GameTestHelper test, Identifier id) {
        var grass = grass(test, id);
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
            prepare(test, player);
            test.assertTrue(useOn(test, player, new ItemStack(grass), POS.below(), Direction.UP),
                    "grass did not place before flow");
            test.assertBlockPresent(grass, POS);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.setBlock(source, Blocks.WATER);
        test.succeedWhen(() -> {
            var fluid = level.getFluidState(test.absolutePos(POS));
            test.assertTrue(fluid.is(FluidTags.WATER) && !fluid.isSource(), "flowing water did not replace grass");
            test.assertBlockPresent(Blocks.WATER, POS);
            test.assertBlockPresent(Blocks.DIRT, POS.below());
        });
    }

    static void loot(GameTestHelper test) {
        loot(test, ID);
    }

    static void loot(GameTestHelper test, Identifier id) {
        var grass = grass(test, id);
        var level = test.getLevel();
        // The short- and long-grass loot predicates require a ServerPlayer.
        boolean longGrass = id.equals(id("profane_long_grass")) || id.equals(id("dead_long_grass"));
        var player = longGrass || id.equals(ID) || id.equals(id("dead_short_grass"))
                ? test.makeMockServerPlayer(GameType.SURVIVAL) : test.makeMockPlayer(GameType.SURVIVAL);
        test.setBlock(POS.below(), Blocks.DIRT);
        test.setBlock(POS, grass);
        var state = test.getBlockState(POS);
        for (var tool : List.of(ItemStack.EMPTY, new ItemStack(Items.SHEARS))) {
            var drops = Block.getDrops(state, level, test.absolutePos(POS), null, player, tool);
            int grassCount = 0;
            int seedCount = 0;
            for (var drop : drops) {
                if (drop.is(grass.asItem())) {
                    grassCount += drop.getCount();
                } else if (drop.is(Items.WHEAT_SEEDS)) {
                    seedCount += drop.getCount();
                } else {
                    throw test.assertionException("unexpected " + id + " drop for " + tool + ": " + drop);
                }
            }
            test.assertValueEqual(grassCount, tool.is(Items.SHEARS) ? 1 : 0, id + " drop count for " + tool);
            // WHEAT_LOOT is a separate chance pool, so both seed outcomes are valid with either tool.
            test.assertTrue(seedCount == 0 || seedCount == 1, "wheat seed count for " + tool + ": " + seedCount);
        }
        if (longGrass) {
            var absolute = test.absolutePos(POS);
            var silkShears = new ItemStack(Items.SHEARS);
            silkShears.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SILK_TOUCH), 1);
            test.assertTrue(Block.getDrops(state, level, absolute, null, player, silkShears).isEmpty(),
                    "Silk Touch suppresses the scripted loot pools");
            var creative = test.makeMockServerPlayer(GameType.CREATIVE);
            test.assertTrue(Block.getDrops(state, level, absolute, null, creative, new ItemStack(Items.SHEARS)).isEmpty(),
                    "Creative does not produce scripted drops");
            test.assertTrue(Block.getDrops(state, level, absolute, null, null, new ItemStack(Items.SHEARS)).isEmpty(),
                    "No player context does not produce scripted player-break drops");
        }
        test.succeed();
    }

    private static void reject(GameTestHelper test, ServerPlayer player, Block grass, Block base,
                               BlockPos support, Direction face) {
        var held = new ItemStack(grass, 2);
        test.assertFalse(useOn(test, player, held, support, face), "grass accepted " + face + " on " + base);
        test.assertBlockPresent(Blocks.AIR, POS);
        test.assertBlockPresent(base, support);
        test.assertValueEqual(held.getCount(), 2, "rejection preserves grass stack");
    }

    private static void prepare(GameTestHelper test, ServerPlayer player) {
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
    }

    private static boolean useOn(GameTestHelper test, ServerPlayer player, ItemStack held, BlockPos support,
                                 Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, held);
        var pos = test.absolutePos(support);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), held, hand, hit).consumesAction();
    }

    private static Block grass(GameTestHelper test, Identifier id) {
        var grass = block(test, id);
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == grass && grass.asItem() == item,
                id + " block/item mapping");
        return grass;
    }

    private static Block block(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
