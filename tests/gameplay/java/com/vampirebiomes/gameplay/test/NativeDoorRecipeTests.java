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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

public final class NativeDoorRecipeTests implements ModInitializer {
    private static final List<String> FAMILIES = List.of("dead", "profane", "plasmatic");
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        for (String family : FAMILIES) {
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_" + family + "_door_recipe_crafting"),
                    test -> crafting(test, family));
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_" + family + "_door_recipe_unlock"),
                    test -> unlock(test, family));
        }
    }

    private static void crafting(GameTestHelper test, String family) {
        var door = item(test, family + "_door");
        test.assertTrue(door instanceof BlockItem blockItem && blockItem.getBlock() instanceof DoorBlock
                        && BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).equals(id(family + "_door")),
                "recipe result must be the registered native door BlockItem");
        var recipe = recipe(family);
        var expected = new ItemStack(door);
        var plank = new ItemStack(item(test, family + "_planks"), 2);
        var foreign = new ItemStack(item(test, otherFamily(family) + "_planks"), 2);
        var empty = ItemStack.EMPTY;
        test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "player must reach the crafting table");
                assertRejected(test, menu, player, recipe, List.of(plank, plank, empty, plank, plank, empty, plank, empty, empty),
                        "one plank missing");
                // The transposed rectangle is valid for the other product, not this recipe.
                var rotated = List.of(plank, plank, plank, plank, plank, plank, empty, empty, empty);
                setGrid(menu, rotated);
                var preview = menu.getResultSlot().getItem();
                test.assertFalse(preview.is(door), "rotated rectangle must not offer the door");
                test.assertTrue(ItemStack.matches(preview, new ItemStack(item(test, family + "_trapdoor"))),
                        "rotated rectangle offers exactly one " + family + " trapdoor");
                test.assertTrue(menu.getCarried().isEmpty(), "preview does not pick up the result");
                assertGridUnchanged(test, menu, rotated, "rotated rectangle preview");
                assertRejected(test, menu, player, recipe, List.of(empty, plank, plank, empty, plank, plank, empty, plank, foreign),
                        "plank from a different custom wood family");
                var grid = List.of(empty, plank, plank, empty, plank, plank, empty, plank, plank);
                setGrid(menu, grid);
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "offers exactly one " + family + " door");
                pickup(menu, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "result pickup yields exactly one " + family + " door");
                for (int i = 0; i < grid.size(); i++) {
                    var remaining = grid.get(i).isEmpty() ? empty : plank.copyWithCount(1);
                    test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), remaining),
                            "pickup consumes exactly one plank from each used slot: " + i);
                }
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "remaining six planks offer one more door");
                test.assertTrue(player.getRecipeBook().contains(recipe), "pickup awards the named recipe");
                for (var other : FAMILIES) {
                    if (!other.equals(family)) test.assertFalse(player.getRecipeBook().contains(recipe(other)), "pickup must not unlock " + other);
                }
            } finally {
                menu.setCarried(empty);
                menu.getInputGridSlots().forEach(slot -> slot.set(empty));
                menu.removed(player);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void unlock(GameTestHelper test, String family) {
        var recipe = recipe(family);
        var matchingPlanks = item(test, family + "_planks");
        var level = test.getLevel();
        for (var control : List.of(item(test, otherFamily(family) + "_planks"), Items.OAK_PLANKS,
                item(test, family + "_door"), matchingPlanks)) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                test.assertFalse(player.getRecipeBook().contains(recipe), "recipe starts locked");
                var inventory = player.getInventory();
                var stack = new ItemStack(control);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertValueEqual(player.getRecipeBook().contains(recipe), control == matchingPlanks,
                        "recipe book after obtaining only " + BuiltInRegistries.ITEM.getKey(control));
                test.assertTrue(ItemStack.matches(inventory.getItem(0), new ItemStack(control)), "unlock must not consume the item");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player,
                                       ResourceKey<Recipe<?>> recipe, List<ItemStack> grid, String label) {
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + ": no result offered");
        pickup(menu, player);
        test.assertTrue(menu.getCarried().isEmpty() && menu.getResultSlot().getItem().isEmpty(), label + ": no pickup or result");
        assertGridUnchanged(test, menu, grid, label);
        test.assertFalse(player.getRecipeBook().contains(recipe), label + ": recipe remains locked");
    }

    private static void assertGridUnchanged(GameTestHelper test, CraftingMenu menu, List<ItemStack> grid, String label) {
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)), label + ": unchanged slot " + i);
        }
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static void pickup(CraftingMenu menu, ServerPlayer player) {
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
    }

    private static String otherFamily(String family) {
        return FAMILIES.get((FAMILIES.indexOf(family) + 1) % FAMILIES.size());
    }

    private static Item item(GameTestHelper test, String name) {
        var id = id(name);
        return BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> test.assertionException("Missing item " + id));
    }

    private static ResourceKey<Recipe<?>> recipe(String family) {
        return ResourceKey.create(Registries.RECIPE, id(family + "_door"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
