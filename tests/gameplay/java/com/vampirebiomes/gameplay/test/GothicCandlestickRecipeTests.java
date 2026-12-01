package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class GothicCandlestickRecipeTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final ResourceKey<Recipe<?>> RECIPE = ResourceKey.create(Registries.RECIPE, ID);
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_recipe_crafting"),
                GothicCandlestickRecipeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_recipe_unlock"),
                GothicCandlestickRecipeTests::unlock);
    }

    private static void crafting(GameTestHelper test) {
        var expected = new ItemStack(BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered")));
        test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "player must reach the crafting table");
                var candle = new ItemStack(Items.CANDLE, 2);
                var iron = new ItemStack(Items.IRON_INGOT, 2);
                var stick = new ItemStack(Items.STICK, 2);
                var empty = ItemStack.EMPTY;
                assertRejected(test, menu, player, List.of(candle, empty, empty, stick, empty, empty, iron, empty, empty),
                        "ingredients in wrong vertical order");
                assertRejected(test, menu, player, List.of(candle, iron, stick, empty, empty, empty, empty, empty, empty),
                        "rotated horizontal pattern");
                assertRejected(test, menu, player, List.of(new ItemStack(Items.DYED_CANDLE.red(), 2), empty, empty,
                        iron, empty, empty, stick, empty, empty), "dyed candle substitution");
                var grid = List.of(empty, candle, empty, empty, iron, empty, empty, stick, empty);
                setGrid(menu, grid);
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "vertical pattern offers exactly one candlestick");
                pickup(menu, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "result pickup yields exactly one candlestick");
                for (int i = 0; i < grid.size(); i++) {
                    var remaining = grid.get(i);
                    test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(),
                            remaining.isEmpty() ? empty : remaining.copyWithCount(1)), "pickup consumes one from input slot " + i);
                }
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "remaining ingredients still offer one candlestick");
                test.assertTrue(player.getRecipeBook().contains(RECIPE), "pickup awards the named recipe");
            } finally {
                menu.setCarried(ItemStack.EMPTY);
                menu.getInputGridSlots().forEach(slot -> slot.set(ItemStack.EMPTY));
                menu.removed(player);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player, List<ItemStack> grid, String label) {
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + ": no offered result");
        pickup(menu, player);
        test.assertTrue(menu.getCarried().isEmpty() && menu.getResultSlot().getItem().isEmpty(), label + ": no pickup or result");
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)), label + ": unchanged input slot " + i);
        }
        test.assertFalse(player.getRecipeBook().contains(RECIPE), label + ": recipe remains locked");
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static void pickup(CraftingMenu menu, ServerPlayer player) {
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
    }

    private static void unlock(GameTestHelper test) {
        var level = test.getLevel();
        for (var item : List.of(Items.CANDLE, Items.STICK, Items.IRON_INGOT)) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                test.assertFalse(player.getRecipeBook().contains(RECIPE), "recipe starts locked");
                var inventory = player.getInventory();
                var stack = new ItemStack(item);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertValueEqual(player.getRecipeBook().contains(RECIPE), item == Items.IRON_INGOT,
                        "recipe book after obtaining only " + BuiltInRegistries.ITEM.getKey(item));
                test.assertTrue(ItemStack.matches(inventory.getItem(0), new ItemStack(item)), "unlock must not consume the item");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }
}
