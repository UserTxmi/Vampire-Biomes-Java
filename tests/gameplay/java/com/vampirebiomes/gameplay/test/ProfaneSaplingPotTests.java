package com.vampirebiomes.gameplay.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ProfaneSaplingPotTests {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final Identifier SAPLING = id("profane_sapling");
    private static final Identifier POTTED = id("potted_profane_sapling");

    private ProfaneSaplingPotTests() {
    }

    static void potting(GameTestHelper test) {
        potting(test, SAPLING, POTTED);
    }

    static void potting(GameTestHelper test, Identifier saplingId, Identifier pottedId) {
        var item = BuiltInRegistries.ITEM.getOptional(saplingId)
                .orElseThrow(() -> test.assertionException(saplingId + " item not registered"));
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var dropArea = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(dropArea), dropArea, "drop query inside fixture");
        test.setBlock(POS.below(), Blocks.STONE);
        test.setBlock(POS, Blocks.FLOWER_POT);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
            test.assertValueEqual(countItem(player, item), 2, "initial sapling count");
            usePot(test, player);
            var potted = BuiltInRegistries.BLOCK.getOptional(pottedId)
                    .orElseThrow(() -> test.assertionException(pottedId + " block not registered"));
            test.assertBlockPresent(potted, POS);
            test.assertTrue(BuiltInRegistries.ITEM.getOptional(pottedId).isEmpty(), "potted block has a registered item");
            test.assertValueEqual(potted.asItem(), Items.AIR, "potted block has an inventory form");
            test.assertTrue(player.getMainHandItem().is(item), "potting changed the held item type");
            test.assertValueEqual(player.getMainHandItem().getCount(), 1, "potting consumes exactly one sapling");
            test.assertValueEqual(countItem(player, item), 1, "potting did not duplicate saplings in inventory");
            test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, dropArea).isEmpty(), "potting spawned item drops");

            player.getInventory().setItem(9, player.getMainHandItem());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertTrue(player.getMainHandItem().isEmpty(), "removal requires an empty hand");
            int beforeRemoval = countItem(player, item);
            test.assertValueEqual(beforeRemoval, 1, "moving the remaining sapling preserves inventory");
            usePot(test, player);
            test.assertBlockPresent(Blocks.FLOWER_POT, POS);
            // Vanilla returns the plant through Player.addItem, which can merge it into another slot.
            test.assertValueEqual(countItem(player, item), beforeRemoval + 1, "removal returns exactly one sapling");
            test.assertValueEqual(countItem(player, Items.FLOWER_POT), 0, "removal duplicated the pot into inventory");
            test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, dropArea).isEmpty(), "removal spawned item drops");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void usePot(GameTestHelper test, ServerPlayer player) {
        var hand = InteractionHand.MAIN_HAND;
        var pos = test.absolutePos(POS);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(hand), hand, hit);
        test.assertTrue(result.consumesAction(), "using the pot did not succeed: " + result);
    }

    private static int countItem(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
