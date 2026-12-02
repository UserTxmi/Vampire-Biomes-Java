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
import net.minecraft.world.phys.Vec3;

public final class SpiderLillyDyeTests implements ModInitializer {
    private static final Identifier FLOWER = Identifier.fromNamespaceAndPath("bg_vampirebiome", "red_spider_lilly");
    private static final ResourceKey<Recipe<?>> RECIPE = ResourceKey.create(Registries.RECIPE,
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "red_dye_from_spider_lilly"));
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_spider_lilly_dye_crafting"),
                SpiderLillyDyeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_spider_lilly_dye_unlock"),
                SpiderLillyDyeTests::unlock);
    }

    private static void crafting(GameTestHelper test) {
        var flower = flower(test);
        test.assertTrue(flower instanceof BlockItem blockItem && BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).equals(FLOWER),
                "expected the same-ID Spider Lilly BlockItem");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "Survival player must reach the table");
                var slots = menu.getInputGridSlots();
                var two = new ItemStack(flower, 2);
                var dye = new ItemStack(requireItem(test, Identifier.withDefaultNamespace("red_dye")));
                for (var extra : List.of(new ItemStack(Items.STICK), new ItemStack(flower))) {
                    slots.get(0).set(two.copy());
                    slots.get(8).set(extra.copy());
                    test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "extra ingredient must not craft: " + extra);
                    pickup(menu, player);
                    test.assertTrue(menu.getCarried().isEmpty(), "invalid grid must not yield a pickup");
                    assertGrid(test, menu, two, 0, extra, 8);
                    test.assertFalse(player.getRecipeBook().contains(RECIPE), "invalid pickup must not award the recipe");
                }

                slots.get(8).set(ItemStack.EMPTY);
                // Poppy is not a substitute for this recipe, but it has its own valid red dye recipe.
                slots.get(0).set(new ItemStack(Items.POPPY));
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), dye), "vanilla Poppy offers one Red Dye");
                pickup(menu, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), dye), "vanilla pickup yields one Red Dye");
                assertGrid(test, menu, ItemStack.EMPTY, 0, ItemStack.EMPTY, 8);
                test.assertFalse(player.getRecipeBook().contains(RECIPE), "vanilla pickup must not award the Spider Lilly recipe");
                menu.setCarried(ItemStack.EMPTY);

                slots.get(4).set(two.copy());
                for (int left : new int[]{1, 0}) {
                    test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), dye), "one Spider Lilly offers one Red Dye");
                    pickup(menu, player);
                    test.assertTrue(ItemStack.matches(menu.getCarried(), dye), "pickup yields exactly one Red Dye");
                    assertGrid(test, menu, left == 0 ? ItemStack.EMPTY : new ItemStack(flower), 4, ItemStack.EMPTY, 8);
                    test.assertTrue(player.getRecipeBook().contains(RECIPE), "pickup must award the exact Spider Lilly recipe");
                    menu.setCarried(ItemStack.EMPTY);
                }
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "exhausted grid must not offer another result");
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

    private static void assertGrid(GameTestHelper test, CraftingMenu menu, ItemStack first, int firstSlot,
                                   ItemStack second, int secondSlot) {
        var slots = menu.getInputGridSlots();
        for (int i = 0; i < slots.size(); i++) {
            var expected = i == firstSlot ? first : i == secondSlot ? second : ItemStack.EMPTY;
            test.assertTrue(ItemStack.matches(slots.get(i).getItem(), expected), "unexpected contents of grid slot " + i);
        }
    }

    private static void pickup(CraftingMenu menu, ServerPlayer player) {
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
    }

    private static void unlock(GameTestHelper test) {
        var plant = flower(test);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertFalse(player.getRecipeBook().contains(RECIPE), "recipe starts locked");
            var inventory = player.getInventory();
            for (var item : List.of(Items.POPPY, requireItem(test, Identifier.withDefaultNamespace("red_dye")), plant)) {
                var stack = new ItemStack(item);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertValueEqual(player.getRecipeBook().contains(RECIPE), item == plant, "unlock after obtaining " + item);
                test.assertTrue(ItemStack.matches(inventory.getItem(0), new ItemStack(item)), "unlock does not consume inventory");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Item flower(GameTestHelper test) {
        return requireItem(test, FLOWER);
    }

    private static Item requireItem(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> test.assertionException("Missing item " + id));
    }
}
