package com.vampirebiomes.gameplay.test;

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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class DecorativeBookshelfDropTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_drop_aged"),
                test -> shelfDrops(test, "aged_bookshelf"));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_drop_old"),
                test -> shelfDrops(test, "old_bookshelf"));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_drop_controls"),
                DecorativeBookshelfDropTests::vanillaDrops);
    }

    private static void shelfDrops(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var originalDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            standNearShelf(test, player);
            rules.set(GameRules.BLOCK_DROPS, true, server);
            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            assertDrop(test, player, block, new ItemStack(Items.IRON_AXE), ItemStack.EMPTY, "Creative");

            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var silk = new ItemStack(Items.IRON_AXE);
            silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SILK_TOUCH), 1);
            // The source script skips Silk Touch; it does not establish the native loot fallback.
            assertDrop(test, player, block, silk, ItemStack.EMPTY, "Silk Touch");
            rules.set(GameRules.BLOCK_DROPS, false, server);
            assertDrop(test, player, block, new ItemStack(Items.IRON_AXE), ItemStack.EMPTY, "block drops disabled");

            rules.set(GameRules.BLOCK_DROPS, true, server);
            var books = new ItemStack(Items.BOOK, 3);
            assertDrop(test, player, block, new ItemStack(Items.IRON_AXE), books, "Survival plain axe");
            assertDrop(test, player, block, ItemStack.EMPTY, books, "Survival empty hand");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, originalDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void vanillaDrops(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var originalDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            standNearShelf(test, player);
            rules.set(GameRules.BLOCK_DROPS, true, server);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            assertDrop(test, player, Blocks.BOOKSHELF, new ItemStack(Items.IRON_AXE),
                    new ItemStack(Items.BOOK, 3), "vanilla Bookshelf");
            assertDrop(test, player, Blocks.OAK_PLANKS, new ItemStack(Items.IRON_AXE),
                    new ItemStack(Items.OAK_PLANKS), "unrelated Oak Planks");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, originalDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void standNearShelf(GameTestHelper test, ServerPlayer player) {
        var stand = POS.north(3);
        test.setBlock(stand.below(), Blocks.STONE);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
        player.setOnGround(true);
    }

    private static void assertDrop(GameTestHelper test, ServerPlayer player, Block block, ItemStack tool,
                                   ItemStack expected, String scenario) {
        var level = test.getLevel();
        var pos = test.absolutePos(POS);
        var area = new AABB(pos).inflate(1);
        var label = BuiltInRegistries.BLOCK.getKey(block) + ": " + scenario;
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query stays inside the fixture");
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
        test.setBlock(POS, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        try {
            test.assertTrue(player.gameMode.destroyBlock(pos), label + ": player break must succeed");
            test.assertBlockPresent(Blocks.AIR, POS);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), expected.isEmpty() ? 0 : 1, label + ": number of drop entities");
            if (!expected.isEmpty()) {
                test.assertTrue(ItemStack.matches(drops.getFirst().getItem(), expected), label + ": expected " + expected);
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }
}
