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

public final class BoneRibsRecipeTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "bone_ribs");
    private static final ResourceKey<Recipe<?>> RECIPE = ResourceKey.create(Registries.RECIPE, ID);
    private static final BlockPos TABLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_recipe_crafting"),
                BoneRibsRecipeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_recipe_unlock"),
                BoneRibsRecipeTests::unlock);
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
                var bone = new ItemStack(Items.BONE, 2);
                var empty = ItemStack.EMPTY;
                assertRejected(test, menu, player, List.of(bone, bone, empty, bone, bone, empty, bone, bone, empty),
                        "rotated two-column grid");
                assertRejected(test, menu, player, List.of(bone, bone, bone, bone, bone, empty, empty, empty, empty),
                        "missing bone");
                assertRejected(test, menu, player, List.of(bone, bone, bone, bone, bone,
                        new ItemStack(Items.STICK, 2), empty, empty, empty), "substituted ingredient");
                var grid = List.of(bone, bone, bone, bone, bone, bone, empty, empty, empty);
                setGrid(menu, grid);
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "grid offers exactly one Bone Ribs");
                pickup(menu, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "pickup yields exactly one Bone Ribs");
                for (int i = 0; i < grid.size(); i++) {
                    var remaining = i < 6 ? new ItemStack(Items.BONE) : empty;
                    test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), remaining),
                            "pickup consumes exactly one from each occupied slot: " + i);
                }
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "remaining bones offer one more Bone Ribs");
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

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player, List<ItemStack> grid, String reason) {
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), reason + ": no result offered");
        pickup(menu, player);
        test.assertTrue(menu.getCarried().isEmpty() && menu.getResultSlot().getItem().isEmpty(), reason + ": no pickup or result");
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)), reason + ": unchanged input " + i);
        }
        test.assertFalse(player.getRecipeBook().contains(RECIPE), reason + ": recipe remains locked");
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static void pickup(CraftingMenu menu, ServerPlayer player) {
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
    }

    private static void unlock(GameTestHelper test) {
        var level = test.getLevel();
        for (var item : List.of(Items.BONE_MEAL, Items.BONE)) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                test.assertFalse(player.getRecipeBook().contains(RECIPE), "recipe starts locked");
                var inventory = player.getInventory();
                var obtained = new ItemStack(item);
                inventory.setItem(0, obtained);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, obtained);
                test.assertValueEqual(player.getRecipeBook().contains(RECIPE), item == Items.BONE,
                        "recipe book after obtaining only " + BuiltInRegistries.ITEM.getKey(item));
                test.assertTrue(ItemStack.matches(inventory.getItem(0), new ItemStack(item)), "unlock does not consume the item");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }
}
