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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class DecorativeBookshelfRecipeTests implements ModInitializer {
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_recipe_aged_crafting"),
                test -> crafting(test, "aged_bookshelf", false));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_recipe_old_crafting"),
                test -> crafting(test, "old_bookshelf", true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_recipe_aged_unlock"),
                test -> unlock(test, "aged_bookshelf", true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_recipe_old_unlock"),
                test -> unlock(test, "old_bookshelf", false));
    }

    private static void crafting(GameTestHelper test, String shelf, boolean old) {
        var planks = requireItem(test, "dead_planks");
        var expected = new ItemStack(requireItem(test, shelf));
        // The source upper-right slot is empty for Aged and contains String for Old.
        var corner = old ? Items.STRING : Items.AIR;
        var level = test.getLevel();
        test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "the Survival player must reach the crafting table");
                assertRejected(test, menu, player, grid(planks, Items.OAK_PLANKS, planks, corner), "oak plank substitution");
                assertRejected(test, menu, player, grid(planks, planks, corner, planks), "corner moved to top center");

                setGrid(menu, grid(planks, planks, planks, corner));
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected),
                        "native result slot must offer exactly one " + shelf);
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "native pickup must yield exactly one " + shelf);
                test.assertTrue(menu.getInputGridSlots().stream().allMatch(slot -> slot.getItem().isEmpty()),
                        "pickup must consume every ingredient with no remainder");
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "the exhausted grid must have no result");
                test.assertTrue(player.getRecipeBook().contains(recipe(shelf)), "pickup must award the named recipe");

                if (!old) {
                    menu.setCarried(ItemStack.EMPTY);
                    setGrid(menu, grid(Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS));
                    var vanilla = new ItemStack(Items.BOOKSHELF);
                    test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), vanilla),
                            "six Oak Planks and three Books must still offer one vanilla Bookshelf");
                    menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                    test.assertTrue(ItemStack.matches(menu.getCarried(), vanilla)
                                    && menu.getInputGridSlots().stream().allMatch(slot -> slot.getItem().isEmpty())
                                    && menu.getResultSlot().getItem().isEmpty(),
                            "vanilla Bookshelf pickup must still consume the whole grid and yield one Bookshelf");
                }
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

    private static List<ItemStack> grid(Item bottom, Item topLeft, Item topCenter, Item topRight) {
        return List.of(new ItemStack(topLeft), new ItemStack(topCenter), new ItemStack(topRight),
                new ItemStack(Items.BOOK), new ItemStack(Items.BOOK), new ItemStack(Items.BOOK),
                new ItemStack(bottom),
                new ItemStack(bottom),
                new ItemStack(bottom));
    }

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player,
                                       List<ItemStack> grid, String label) {
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + " must not offer a result");
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getCarried().isEmpty(), label + " must not yield an item");
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + " must still have no result after pickup");
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)),
                    label + " must not change input slot " + i);
        }
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static void unlock(GameTestHelper test, String shelf, boolean bookUnlocks) {
        // Bedrock's Torch sample has multiple unlock entries, and the 26.20 history records
        // that acquiring any one is enough: https://minecraft.wiki/w/Torch#Bedrock_Edition
        // The source shelves list Book or Dead Planks for Aged, and only Dead Planks for Old.
        var planks = requireItem(test, "dead_planks");
        var key = recipe(shelf);
        var level = test.getLevel();
        for (var item : List.of(Items.OAK_PLANKS, Items.STRING, Items.BOOK, planks)) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                test.assertFalse(player.getRecipeBook().contains(key), shelf + " recipe starts locked");
                var inventory = player.getInventory();
                var stack = new ItemStack(item);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertValueEqual(player.getRecipeBook().contains(key), item == planks || (bookUnlocks && item == Items.BOOK),
                        shelf + " recipe book state after obtaining only " + BuiltInRegistries.ITEM.getKey(item));
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static ResourceKey<Recipe<?>> recipe(String shelf) {
        return ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("bg_vampirebiome", shelf));
    }

    private static Item requireItem(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }
}
