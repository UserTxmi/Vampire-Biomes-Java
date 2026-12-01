package com.vampirebiomes.gameplay.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class TallGrassShearsTests {
    static final BlockPos LOWER = new BlockPos(8, 4, 8);
    static final BlockPos UPPER = LOWER.above();

    private TallGrassShearsTests() {
    }

    static void deadTallGrass(GameTestHelper test) {
        shearsDrops(test, "dead_tall_grass");
    }

    static void profaneTallGrass(GameTestHelper test) {
        shearsDrops(test, "profane_tall_grass");
    }

    private static void shearsDrops(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException("Missing tall grass " + id));
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var initialDrops = rules.get(GameRules.BLOCK_DROPS);
        var area = new AABB(test.absolutePos(LOWER)).minmax(new AABB(test.absolutePos(UPPER))).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(LOWER.west(2))));
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            rules.set(GameRules.BLOCK_DROPS, true, server);
            // Breaking with a last-use tool must use the pre-wear stack, not the current hand.
            var lastUse = new ItemStack(Items.SHEARS);
            lastUse.setDamageValue(lastUse.getMaxDamage() - 1);
            mine(test, player, block, area, LOWER, lastUse, true, "last-use shears on lower");
            mine(test, player, block, area, UPPER, new ItemStack(Items.SHEARS), true, "shears on upper");
            mine(test, player, block, area, UPPER, ItemStack.EMPTY, false, "bare hand");

            var silk = new ItemStack(Items.SHEARS);
            silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SILK_TOUCH), 1);
            mine(test, player, block, area, LOWER, silk, false, "Silk Touch shears");

            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            mine(test, player, block, area, UPPER, new ItemStack(Items.SHEARS), false, "Creative shears");
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            rules.set(GameRules.BLOCK_DROPS, false, server);
            mine(test, player, block, area, LOWER, new ItemStack(Items.SHEARS), false, "block drops disabled");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, initialDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, Block block, AABB area, BlockPos broken,
                             ItemStack tool, boolean expectDrop, String label) {
        // 7813 starts above 0.15; keep the original exact no-seeds assertions.
        mine(test, player, block, area, broken, tool, 7813L, expectDrop, false, label);
    }

    static void mine(GameTestHelper test, ServerPlayer player, Block block, AABB area, BlockPos broken,
                     ItemStack tool, long seed, boolean expectGrass, boolean expectSeeds, String label) {
        var level = test.getLevel();
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": drop area not empty");
        test.setBlock(LOWER.below(), Blocks.DIRT);
        DoublePlantBlock.placeAt(level, block.defaultBlockState(), test.absolutePos(LOWER), Block.UPDATE_ALL);
        test.assertBlockState(LOWER, block.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        test.assertBlockState(UPPER, block.defaultBlockState().setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        try {
            level.getRandom().setSeed(seed);
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(broken)), label + ": break rejected");
            test.assertBlockPresent(Blocks.AIR, LOWER);
            test.assertBlockPresent(Blocks.AIR, UPPER);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), (expectGrass ? 1 : 0) + (expectSeeds ? 1 : 0),
                    label + ": total drop entities for both halves");
            test.assertValueEqual((int) drops.stream().filter(drop -> drop.getItem().is(block.asItem())).count(),
                    expectGrass ? 1 : 0, label + ": grass drop entities");
            test.assertValueEqual((int) drops.stream().filter(drop -> drop.getItem().is(Items.WHEAT_SEEDS)).count(),
                    expectSeeds ? 1 : 0, label + ": seed drop entities");
            for (var drop : drops) {
                test.assertValueEqual(drop.getItem().getCount(), 1, label + ": drop stack count");
                test.assertValueEqual(drop.blockPosition(), test.absolutePos(broken), label + ": drop belongs to broken half");
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }
}
