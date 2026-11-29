package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class TorchiereTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "torchiere");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private TorchiereTests() {
    }

    static void placement(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                ID + " block/item mapping");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            test.setBlock(POS.below(), Blocks.STONE);
            var held = new ItemStack(item, 2);
            test.assertValueEqual(held.getMaxStackSize(), 64, "torchiere stack size");
            test.assertTrue(use(test, player, held, POS.below(), Direction.UP), "torchiere did not place on top of stone");
            test.assertBlockState(POS, block.defaultBlockState());
            test.assertValueEqual(held.getCount(), 1, "Survival placement consumes exactly one torchiere");
            var state = test.getBlockState(POS);
            var absolute = test.absolutePos(POS);
            var shape = new AABB(5 / 16.0, 0, 5 / 16.0, 11 / 16.0, 1, 11 / 16.0);
            test.assertValueEqual(state.getShape(level, absolute).bounds(), shape, "torchiere selection bounds");
            test.assertValueEqual(state.getCollisionShape(level, absolute).bounds(), shape, "torchiere collision bounds");
            test.assertValueEqual(state.getLightEmission(), 14, "torchiere emission");
            test.assertValueEqual(state.getLightDampening(), 0, "torchiere light dampening");
            test.assertValueEqual(state.getDestroySpeed(level, absolute), 0F, "torchiere instant mining hardness");
            test.assertValueEqual(block.getExplosionResistance(), 0F, "torchiere blast resistance");

            // A torchiere itself carries the source custom_torch tag and cannot support another one.
            reject(test, player, held, POS, Direction.UP, block);
            test.setBlock(POS, Blocks.AIR);
            // Keep a valid block below the destination so only the clicked face is invalid.
            test.setBlock(POS.east(), Blocks.STONE);
            reject(test, player, held, POS.east(), Direction.WEST, Blocks.STONE);
            test.setBlock(POS.above(), Blocks.STONE);
            reject(test, player, held, POS.above(), Direction.DOWN, Blocks.STONE);
            test.assertBlockPresent(Blocks.STONE, POS.below());
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void recipe(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var coal = new ItemStack(Items.COAL);
        var charcoal = new ItemStack(Items.CHARCOAL);
        var stick = new ItemStack(Items.STICK);
        for (var input : List.of(input(coal, coal, stick), input(charcoal, charcoal, stick),
                input(coal, charcoal, stick))) {
            var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                    .orElseThrow(() -> test.assertionException(ID + " recipe not found for " + input.items()));
            test.assertValueEqual(match.id().identifier(), ID, "torchiere recipe ID");
            var output = match.value().assemble(input);
            test.assertValueEqual(BuiltInRegistries.ITEM.getKey(output.getItem()), ID, "torchiere recipe output");
            test.assertValueEqual(output.getCount(), 4, "torchiere recipe yield");
        }
        for (var invalid : List.of(input(coal, ItemStack.EMPTY, stick),
                input(coal, new ItemStack(Items.FLINT), stick),
                CraftingInput.of(2, 3, List.of(stick, stick, coal, coal, stick, stick)))) {
            test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, invalid, level)
                    .filter(match -> match.id().identifier().equals(ID)).isPresent(),
                    "torchiere recipe accepts a wrong ingredient or pattern");
        }

        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, ID);
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), "torchiere recipe starts unlocked");
            for (var rejected : List.of(stick, charcoal)) {
                inventory.setItem(0, rejected);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rejected);
                test.assertFalse(player.getRecipeBook().contains(key), "torchiere recipe unlocked by " + rejected);
            }
            inventory.setItem(0, coal);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, coal);
            test.assertTrue(player.getRecipeBook().contains(key), "coal did not unlock the torchiere recipe");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static CraftingInput input(ItemStack first, ItemStack second, ItemStack stick) {
        return CraftingInput.of(2, 3, List.of(first, second, stick, stick, stick, stick));
    }

    private static void reject(GameTestHelper test, ServerPlayer player, ItemStack held, BlockPos support,
                               Direction face, Block original) {
        int count = held.getCount();
        test.assertFalse(use(test, player, held, support, face), "torchiere accepted " + face + " on " + original);
        test.assertBlockPresent(original, support);
        test.assertBlockPresent(Blocks.AIR, support.relative(face));
        test.assertValueEqual(held.getCount(), count, "rejected placement preserves the torchiere stack");
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, ItemStack held, BlockPos support,
                                 Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, held);
        var absolute = test.absolutePos(support);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), held, hand, hit).consumesAction();
    }
}
