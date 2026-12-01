package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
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

public final class MessyBushDyeTests implements ModInitializer {
    private static final ResourceKey<Recipe<?>> KEY = ResourceKey.create(Registries.RECIPE,
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "red_dye_from_messy_profane_bush"));
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_messy_bush_dye_crafting"),
                MessyBushDyeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_messy_bush_dye_unlock"),
                MessyBushDyeTests::unlock);
    }

    private static void crafting(GameTestHelper test) {
        var bushId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "messy_profane_bush");
        var bush = requireItem(test, bushId.toString());
        test.assertTrue(bush instanceof BlockItem blockItem
                && BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).equals(bushId),
                "the recipe input must be the registered Messy Profane Bush block item");
        var redDye = requireItem(test, "minecraft:red_dye");

        var level = test.getLevel();
        test.setBlock(TABLE, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(TABLE.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(TABLE)));
            try {
                test.assertTrue(menu.stillValid(player), "the crafting table must be reachable in Survival");
                var slots = menu.getInputGridSlots();
                var dye = new ItemStack(redDye);
                var extra = new ItemStack(Items.STICK);
                var bushes = new ItemStack(bush, 2);
                slots.get(0).set(bushes.copy());
                slots.get(8).set(extra.copy());
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "a bush plus an extra ingredient must not craft");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(menu.getCarried().isEmpty(), "an invalid grid must not yield an item");
                for (int i = 0; i < slots.size(); i++) {
                    var expected = i == 0 ? bushes : i == 8 ? extra : ItemStack.EMPTY;
                    test.assertTrue(ItemStack.matches(slots.get(i).getItem(), expected),
                            "a rejected pickup must leave slot " + i + " unchanged");
                }
                var plainBush = new ItemStack(requireItem(test, "bg_vampirebiome:profane_bush"));
                slots.get(0).set(plainBush.copy());
                slots.get(8).set(ItemStack.EMPTY);
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "a plain Profane Bush cannot substitute");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(menu.getCarried().isEmpty(), "the plain Profane Bush must not yield an item");
                for (int i = 0; i < slots.size(); i++) {
                    var expected = i == 0 ? plainBush : ItemStack.EMPTY;
                    test.assertTrue(ItemStack.matches(slots.get(i).getItem(), expected),
                            "a rejected plain-bush pickup must leave slot " + i + " unchanged");
                }

                slots.get(0).set(ItemStack.EMPTY);
                slots.get(4).set(bushes.copy());
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), dye),
                        "one Messy Profane Bush must offer one Red Dye");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), dye), "native pickup must yield exactly one Red Dye");
                test.assertTrue(player.getRecipeBook().contains(KEY), "pickup must award the named bush recipe");
                for (int i = 0; i < slots.size(); i++) {
                    var expected = i == 4 ? new ItemStack(bush) : ItemStack.EMPTY;
                    test.assertTrue(ItemStack.matches(slots.get(i).getItem(), expected),
                            "pickup must consume one bush and leave no byproduct in slot " + i);
                }
                menu.setCarried(ItemStack.EMPTY);
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), dye), "the remaining bush must craft one more dye");
                test.assertTrue(slots.stream().allMatch(slot -> slot.getItem().isEmpty())
                        && menu.getResultSlot().getItem().isEmpty(), "the exhausted grid must have no remainder or result");

                menu.setCarried(ItemStack.EMPTY);
                slots.get(0).set(new ItemStack(Items.POPPY));
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), dye),
                        "the existing vanilla Poppy recipe must still offer one Red Dye");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), dye) && slots.get(0).getItem().isEmpty(),
                        "the Poppy must still be consumed to yield one Red Dye");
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

    private static void unlock(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(KEY), "the new recipe starts locked");
            var bush = requireItem(test, "bg_vampirebiome:messy_profane_bush");
            var plainBush = requireItem(test, "bg_vampirebiome:profane_bush");
            var redDye = requireItem(test, "minecraft:red_dye");
            for (var item : new Item[]{plainBush, redDye, bush}) {
                var stack = new ItemStack(item);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertValueEqual(player.getRecipeBook().contains(KEY), item == bush,
                        "recipe book state after obtaining " + item);
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Item requireItem(GameTestHelper test, String name) {
        var id = Identifier.parse(name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }
}
