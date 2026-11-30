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
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class PlasmaBottleRecipeTests implements ModInitializer {
    private static final ResourceKey<Recipe<?>> KEY = ResourceKey.create(Registries.RECIPE,
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_bottle"));
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasma_bottle_recipe"),
                PlasmaBottleRecipeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasma_bottle_recipe_unlock"),
                PlasmaBottleRecipeTests::unlock);
    }

    private static void crafting(GameTestHelper test) {
        var drop = requireItem(test, "plasma_drop");
        var bottle = requireItem(test, "plasma_bottle");
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        // BP/recipes/vp/blocks/plasma_bottle.json: [" A ", "ABA", " A "].
        var cross = List.of(ItemStack.EMPTY, new ItemStack(drop), ItemStack.EMPTY,
                new ItemStack(drop), new ItemStack(Items.GLASS_BOTTLE), new ItemStack(drop),
                ItemStack.EMPTY, new ItemStack(drop), ItemStack.EMPTY);
        var input = CraftingInput.of(3, 3, cross);
        var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Plasma Bottle cross did not match a native crafting recipe"));
        test.assertValueEqual(match.id(), KEY, "Plasma Bottle recipe ID");
        var expected = new ItemStack(bottle);
        test.assertTrue(ItemStack.matches(match.value().assemble(input), expected), "recipe must assemble exactly one Plasma Bottle");

        test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "native crafting menu must be valid for the nearby player");
                setGrid(menu, cross);
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "native result slot must offer one Plasma Bottle");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "native pickup must yield exactly one Plasma Bottle");
                test.assertTrue(menu.getInputGridSlots().stream().allMatch(slot -> slot.getItem().isEmpty()),
                        "pickup must consume the four Plasma Drops and Glass Bottle, with no remainder");
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "result must clear after consuming all ingredients");
                menu.setCarried(ItemStack.EMPTY);

                assertRejected(test, menu, player, List.of(ItemStack.EMPTY, new ItemStack(Items.GLASS_BOTTLE), ItemStack.EMPTY,
                        new ItemStack(drop), new ItemStack(drop), new ItemStack(drop), ItemStack.EMPTY, new ItemStack(drop),
                        ItemStack.EMPTY), "glass bottle outside center");
                assertRejected(test, menu, player, List.of(ItemStack.EMPTY, new ItemStack(drop), ItemStack.EMPTY,
                        new ItemStack(drop), new ItemStack(Items.GLASS_BOTTLE), new ItemStack(Items.REDSTONE),
                        ItemStack.EMPTY, new ItemStack(drop), ItemStack.EMPTY), "wrong cross ingredient");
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

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player,
                                       List<ItemStack> grid, String label) {
        var level = test.getLevel();
        var input = CraftingInput.of(3, 3, grid);
        test.assertTrue(level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level, KEY)
                .filter(match -> match.id().equals(KEY)).isEmpty(), label + " must not match the Plasma Bottle recipe");
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + " must not offer a result");
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getCarried().isEmpty(), label + " must not yield an item");
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)),
                    label + " must not consume slot " + i);
        }
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static void unlock(GameTestHelper test) {
        var drop = requireItem(test, "plasma_drop");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(KEY), "Plasma Bottle recipe starts locked");
            var glass = new ItemStack(Items.GLASS_BOTTLE);
            inventory.setItem(0, glass);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, glass);
            test.assertFalse(player.getRecipeBook().contains(KEY), "Glass Bottle alone must not unlock the recipe");
            var plasma = new ItemStack(drop);
            inventory.setItem(0, plasma);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, plasma);
            test.assertTrue(player.getRecipeBook().contains(KEY), "Plasma Drop alone must unlock the recipe");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Item requireItem(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }
}
