package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RunicBlockMiningTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_block_mining"),
                test -> mining(test, false));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_block_mining_controls"),
                test -> mining(test, true));
    }

    private static void mining(GameTestHelper test, boolean controls) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        test.assertValueEqual(block.asItem(), item, "base Runic Block loot identity");
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var pos = test.absolutePos(POS);
        var area = new AABB(pos).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var chunk = ChunkPos.containing(pos);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "mining chunk not ready: " + chunk);
        boolean originalDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var stand = POS.north(3);
            test.setBlock(stand.below(), Blocks.STONE);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.setOnGround(true);
            // main.js:8305–8327, 11006–11025, 12322: one scripted self-drop for Survival
            // with tile drops enabled and a non-Silk pickaxe. Zero is the scripted self-drop
            // expectation for these controls, not a claim about Bedrock's missing native table.
            if (controls) {
                mine(test, player, block, area, ItemStack.EMPTY, 0, "Survival empty hand");
                mine(test, player, block, area, new ItemStack(Items.IRON_AXE), 0, "Survival iron axe");
                var silk = new ItemStack(Items.IRON_PICKAXE);
                silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.SILK_TOUCH), 1);
                mine(test, player, block, area, silk, 0, "Survival Silk Touch pickaxe (script skipped)");
                player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                mine(test, player, block, area, new ItemStack(Items.IRON_PICKAXE), 0, "Creative iron pickaxe");
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                rules.set(GameRules.BLOCK_DROPS, false, server);
                mine(test, player, block, area, new ItemStack(Items.IRON_PICKAXE), 0, "Survival with block drops disabled");
            } else {
                for (var pickaxe : List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
                        Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE, Items.GOLDEN_PICKAXE)) {
                    mine(test, player, block, area, new ItemStack(pickaxe), 1, "Survival " + pickaxe);
                }
            }
        } finally {
            rules.set(GameRules.BLOCK_DROPS, originalDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, Block block, AABB area,
                             ItemStack tool, int expected, String label) {
        var level = test.getLevel();
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
        test.setBlock(POS, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        try {
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(POS)), label + ": player break must succeed");
            test.assertBlockPresent(Blocks.AIR, POS);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area, entity -> entity.getItem().is(block.asItem()));
            test.assertValueEqual(drops.size(), expected, label + ": base Runic Block drop entities");
            if (expected != 0) {
                test.assertValueEqual(drops.getFirst().getItem().getCount(), expected, label + ": base Runic Block item count");
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }
}
