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

public final class RitualFountainRecipeTests implements ModInitializer {
    private static final ResourceKey<Recipe<?>> KEY = ResourceKey.create(Registries.RECIPE,
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_fountain"));
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_recipe"),
                RitualFountainRecipeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_recipe_unlock"),
                RitualFountainRecipeTests::unlock);
    }

    private static void crafting(GameTestHelper test) {
        var fountain = requireItem(test, "ritual_fountain");
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        // BP/recipes/vp/blocks/ritual_fountain.json: ["BBB", "BAB", "BBB"].
        var ring = grid(Items.GLASS, Items.POLISHED_TUFF, Items.POLISHED_TUFF);
        var input = CraftingInput.of(3, 3, ring);
        var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Ritual Fountain ring did not match a native crafting recipe"));
        test.assertValueEqual(match.id(), KEY, "Ritual Fountain recipe ID");
        var expected = new ItemStack(fountain);
        test.assertTrue(ItemStack.matches(match.value().assemble(input), expected), "recipe must assemble exactly one Ritual Fountain");

        test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "native crafting menu must be valid for the nearby player");
                setGrid(menu, ring);
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "native result slot must offer one Ritual Fountain");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "native pickup must yield exactly one Ritual Fountain");
                test.assertTrue(menu.getInputGridSlots().stream().allMatch(slot -> slot.getItem().isEmpty()),
                        "pickup must consume the eight Polished Tuff blocks and one Glass block, with no remainder");
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "result must clear after consuming all ingredients");
                menu.setCarried(ItemStack.EMPTY);

                assertRejected(test, menu, player, grid(Items.POLISHED_TUFF, Items.GLASS, Items.POLISHED_TUFF),
                        "glass outside center");
                assertRejected(test, menu, player, grid(Items.GLASS, Items.POLISHED_TUFF, Items.TUFF),
                        "ordinary tuff in ring");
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
                .filter(match -> match.id().equals(KEY)).isEmpty(), label + " must not match the Ritual Fountain recipe");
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

    private static List<ItemStack> grid(Item center, Item corner, Item edge) {
        return List.of(new ItemStack(corner), new ItemStack(edge), new ItemStack(Items.POLISHED_TUFF),
                new ItemStack(Items.POLISHED_TUFF), new ItemStack(center), new ItemStack(Items.POLISHED_TUFF),
                new ItemStack(Items.POLISHED_TUFF), new ItemStack(Items.POLISHED_TUFF), new ItemStack(Items.POLISHED_TUFF));
    }

    private static void unlock(GameTestHelper test) {
        // Same two-item Bedrock unlock array as Plasmatic Bone's established independent triggers.
        var level = test.getLevel();
        for (var ingredient : List.of(Items.GLASS, Items.POLISHED_TUFF)) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                var inventory = player.getInventory();
                test.assertFalse(player.getRecipeBook().contains(KEY), "Ritual Fountain recipe starts locked");
                var unrelated = new ItemStack(Items.STICK);
                inventory.setItem(0, unrelated);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, unrelated);
                test.assertFalse(player.getRecipeBook().contains(KEY), "Stick must not unlock the recipe");
                var acquired = new ItemStack(ingredient);
                inventory.setItem(0, acquired);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, acquired);
                test.assertTrue(player.getRecipeBook().contains(KEY), ingredient + " alone must unlock the recipe");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static Item requireItem(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }
}
