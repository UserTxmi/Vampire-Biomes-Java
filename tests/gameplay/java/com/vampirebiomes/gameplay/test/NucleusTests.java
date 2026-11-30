package com.vampirebiomes.gameplay.test;

import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class NucleusTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_nucleus");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    static void placement(GameTestHelper test) {
        var item = nucleus(test);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(3))));
            test.setBlock(POS, Blocks.STONE);
            var absolute = test.absolutePos(POS);
            for (var face : Direction.values()) {
                var target = POS.relative(face);
                test.setBlock(target, Blocks.AIR);
                var held = new ItemStack(item, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
                var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
                test.assertTrue(player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit)
                        .consumesAction(), "nucleus placement on " + face);
                test.assertBlockPresent(item.getBlock(), target);
                test.assertBlockPresent(Blocks.STONE, POS);
                test.assertValueEqual(test.getBlockState(target).getValue(BlockStateProperties.AXIS), face.getAxis(),
                        "nucleus axis on " + face);
                test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(item)),
                        "Survival placement must consume exactly one nucleus on " + face);
                test.setBlock(target, Blocks.AIR);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void fuel(GameTestHelper test) {
        var item = nucleus(test);
        var furnace = furnace(test);
        furnace.setItem(0, new ItemStack(Items.IRON_ORE, 2));
        furnace.setItem(1, new ItemStack(item));
        var firstLit = new long[] {-1};
        test.succeedWhen(() -> {
            var now = test.getLevel().getGameTime();
            boolean lit = test.getBlockState(POS).getValue(BlockStateProperties.LIT);
            if (lit && firstLit[0] < 0) firstLit[0] = now;
            test.assertTrue(firstLit[0] >= 0 && !lit, "nucleus furnace has not completed one burn");
            test.assertValueEqual(now - firstLit[0], 300L, "one nucleus fuel burn duration");
            test.assertTrue(furnace.getItem(1).isEmpty(), "one nucleus must be consumed as fuel");
            test.assertTrue(ItemStack.matches(furnace.getItem(2), new ItemStack(Items.IRON_INGOT)),
                    "one nucleus burn should smelt one iron ore out of two");
        });
    }

    static void smelting(GameTestHelper test) {
        var item = nucleus(test);
        var dropId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop");
        var drop = BuiltInRegistries.ITEM.getOptional(dropId)
                .orElseThrow(() -> test.assertionException(dropId + " item not registered"));
        var level = test.getLevel();
        var input = new ItemStack(item);
        var recipe = level.getServer().getRecipeManager()
                .getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(input), level)
                .orElseThrow(() -> test.assertionException(ID + " furnace recipe not registered"));
        test.assertValueEqual(recipe.id().identifier(), ID, "source furnace recipe ID");
        var furnace = furnace(test);
        furnace.setItem(0, input);
        furnace.setItem(1, new ItemStack(Items.COAL));
        test.succeedWhen(() -> {
            test.assertTrue(ItemStack.matches(furnace.getItem(2), new ItemStack(drop, 16)),
                    "one nucleus with coal must smelt into exactly 16 registered Plasma Drops");
            test.assertTrue(furnace.getItem(0).isEmpty() && furnace.getItem(1).isEmpty(),
                    "nucleus and coal must be consumed in separate slots");
        });
    }

    static void unlock(GameTestHelper test) {
        var item = nucleus(test);
        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, ID);
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), "nucleus recipe starts locked");
            var wrong = new ItemStack(Items.OAK_LOG);
            inventory.setItem(0, wrong);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, wrong);
            test.assertFalse(player.getRecipeBook().contains(key), "ordinary log does not unlock nucleus smelting");
            var nucleus = new ItemStack(item);
            inventory.setItem(0, nucleus);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, nucleus);
            test.assertTrue(player.getRecipeBook().contains(key), "obtaining a nucleus unlocks its furnace recipe");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static BlockItem nucleus(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        if (!(item instanceof BlockItem blockItem) || blockItem.getBlock() != block || block.asItem() != item) {
            throw test.assertionException(ID + " item does not place its registered block");
        }
        test.assertValueEqual(new ItemStack(item).getMaxStackSize(), 64, "nucleus maximum stack size");
        return blockItem;
    }

    private static FurnaceBlockEntity furnace(GameTestHelper test) {
        test.setBlock(POS, Blocks.FURNACE);
        if (test.getLevel().getBlockEntity(test.absolutePos(POS)) instanceof FurnaceBlockEntity furnace) return furnace;
        throw test.assertionException("missing native nucleus test furnace");
    }
}
