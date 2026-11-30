package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class PlasmaSwordRepairTests implements ModInitializer {
    private static final BlockPos ANVIL = new BlockPos(8, 3, 8);
    private static final int RESULT = 2;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasma_sword_repair"),
                PlasmaSwordRepairTests::materialRepair);
    }

    private static void materialRepair(GameTestHelper test) {
        var sword = requireItem(test, "plasma_sword");
        var plasma = requireItem(test, "plasma_drop");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(ANVIL.north(2))));
            player.giveExperienceLevels(30);

            // Vanilla material repair uses a quarter of the tool's 250 maximum durability, rounded down.
            assertRepair(test, player, Items.IRON_SWORD, Items.IRON_INGOT, 1, 68, 0);
            assertRejected(test, player, sword, Items.IRON_INGOT);
            assertRepair(test, player, sword, plasma, 1, 80, 0);
            assertRepair(test, player, sword, plasma, 2, 30, 0);
            assertRepair(test, player, sword, plasma, 3, 0, 0);
            assertRepair(test, player, sword, plasma, 4, 0, 1);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertRepair(GameTestHelper test, Player player, Item tool, Item ingredient,
                                     int count, int expectedDamage, int remaining) {
        var menu = openAnvil(test, player, tool, ingredient, count);
        String label = tool + " with " + count + " " + ingredient;
        try {
            var preview = menu.getSlot(RESULT).getItem();
            test.assertTrue(preview.is(tool), label + " must offer a repaired result");
            test.assertValueEqual(preview.getCount(), 1, label + " result count");
            test.assertValueEqual(preview.getDamageValue(), expectedDamage, label + " preview damage");
            test.assertValueEqual(menu.getSlot(0).getItem().getDamageValue(), 130, label + " input damage before pickup");
            test.assertTrue(ItemStack.matches(menu.getSlot(1).getItem(), new ItemStack(ingredient, count)),
                    label + " materials before pickup");
            int cost = menu.getCost();
            int levels = player.experienceLevel;
            test.assertTrue(cost > 0 && cost <= levels, label + " must offer an affordable Survival repair");
            var expectedResult = preview.copy();

            menu.clicked(RESULT, 0, ContainerInput.PICKUP, player);

            test.assertTrue(ItemStack.matches(menu.getCarried(), expectedResult), label + " native result pickup");
            test.assertTrue(menu.getSlot(0).getItem().isEmpty(), label + " must consume the original tool");
            var leftover = remaining == 0 ? ItemStack.EMPTY : new ItemStack(ingredient, remaining);
            test.assertTrue(ItemStack.matches(menu.getSlot(1).getItem(), leftover), label + " leftover materials");
            test.assertTrue(menu.getSlot(RESULT).getItem().isEmpty(), label + " result slot after pickup");
            test.assertValueEqual(player.experienceLevel, levels - cost, label + " charged displayed level cost");
        } finally {
            clearMenu(menu, player);
        }
    }

    private static void assertRejected(GameTestHelper test, Player player, Item tool, Item unrelated) {
        var menu = openAnvil(test, player, tool, unrelated, 1);
        try {
            var original = menu.getSlot(0).getItem().copy();
            int levels = player.experienceLevel;
            test.assertTrue(menu.getSlot(RESULT).getItem().isEmpty(), "unrelated ingredient must not repair the Plasma Sword");
            menu.clicked(RESULT, 0, ContainerInput.PICKUP, player);
            test.assertTrue(menu.getCarried().isEmpty(), "rejected repair must not yield an item");
            test.assertTrue(ItemStack.matches(menu.getSlot(0).getItem(), original), "rejected repair changed the sword");
            test.assertTrue(ItemStack.matches(menu.getSlot(1).getItem(), new ItemStack(unrelated)),
                    "rejected repair changed the ingredient");
            test.assertValueEqual(player.experienceLevel, levels, "rejected repair charged levels");
        } finally {
            clearMenu(menu, player);
        }
    }

    private static AnvilMenu openAnvil(GameTestHelper test, Player player, Item tool, Item ingredient, int count) {
        test.setBlock(ANVIL, Blocks.ANVIL);
        var menu = new AnvilMenu(1, player.getInventory(), ContainerLevelAccess.create(test.getLevel(), test.absolutePos(ANVIL)));
        test.assertTrue(menu.stillValid(player), "native anvil menu must be valid for the nearby player");
        var damaged = new ItemStack(tool);
        damaged.setDamageValue(130);
        menu.getSlot(0).set(damaged);
        menu.getSlot(1).set(new ItemStack(ingredient, count));
        return menu;
    }

    private static void clearMenu(AnvilMenu menu, Player player) {
        menu.setCarried(ItemStack.EMPTY);
        menu.getSlot(0).set(ItemStack.EMPTY);
        menu.getSlot(1).set(ItemStack.EMPTY);
        menu.removed(player);
    }

    private static Item requireItem(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }
}
