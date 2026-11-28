package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;

public final class ContentGameTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "content_registration"),
                ContentGameTests::registration);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "plasmatic_bone_crafting"),
                ContentGameTests::plasmaticBoneCrafting);
    }

    private static void registration(GameTestHelper test) {
        for (String name : new String[]{"elder_vampire_heart", "hunter_heart", "plasmatic_bone",
                "vampiric_heart", "villager_heart"}) {
            test.assertValueEqual(requireItem(test, id(name)).getDefaultInstance().getMaxStackSize(), 64, name);
        }
        checkBlock(test, "mossy_rocks", BlockTags.MINEABLE_WITH_PICKAXE);
        checkBlock(test, "rocks", BlockTags.MINEABLE_WITH_PICKAXE);
        checkBlock(test, "skull_block", BlockTags.MINEABLE_WITH_SHOVEL);
        test.succeed();
    }

    private static void plasmaticBoneCrafting(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var drop = requireItem(test, id("plasma_drop"));
        var output = requireItem(test, id("plasmatic_bone"));
        ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE, id("plasmatic_bone"));
        test.assertTrue(manager.byKey(key).isPresent(), "Plasmatic Bone crafting recipe did not load");

        var grid = new ArrayList<ItemStack>();
        for (int slot = 0; slot < 9; slot++) {
            grid.add(new ItemStack(slot == 4 ? Items.BONE : drop));
        }
        var input = CraftingInput.of(3, 3, grid);
        var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Plasma Drop ring with a Bone did not match"));
        test.assertValueEqual(match.id(), key, "Matched recipe");
        var crafted = match.value().assemble(input);
        test.assertValueEqual(crafted.getItem(), output, "Crafted item");
        test.assertValueEqual(crafted.getCount(), 1, "Crafted count");

        grid.set(0, ItemStack.EMPTY);
        test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, grid), level).isPresent(),
                "Incomplete ring matched a recipe");
        grid.set(0, new ItemStack(Items.BONE));
        grid.set(4, new ItemStack(drop));
        test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, grid), level).isPresent(),
                "Off-center Bone matched a recipe");
        grid.set(0, new ItemStack(drop));
        grid.set(4, new ItemStack(Items.ROTTEN_FLESH));
        var beef = manager.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, grid), level)
                .orElseThrow(() -> test.assertionException("Rotten Flesh no longer matches Plasmatic Beef"));
        test.assertValueEqual(beef.id().identifier(), id("plasmatic_beef"), "Matched recipe with Rotten Flesh");

        for (Item ingredient : new Item[]{drop, Items.BONE}) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                var inventory = player.getInventory();
                test.assertFalse(player.getRecipeBook().contains(key), "Recipe known before acquiring an ingredient");
                var unrelated = new ItemStack(Items.ROTTEN_FLESH);
                inventory.setItem(0, unrelated);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, unrelated);
                test.assertFalse(player.getRecipeBook().contains(key), "Rotten Flesh unlocked Plasmatic Bone");
                var acquired = new ItemStack(ingredient);
                inventory.setItem(0, acquired);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, acquired);
                test.assertTrue(player.getRecipeBook().contains(key), BuiltInRegistries.ITEM.getKey(ingredient) + " did not unlock Plasmatic Bone");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static void checkBlock(GameTestHelper test, String name, TagKey<Block> tool) {
        Identifier id = id(name);
        Block block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block is not registered"));
        var state = block.defaultBlockState();
        test.assertValueEqual(Block.stateById(Block.getId(state)), state, name + " block state ID");
        test.assertValueEqual(block.asItem(), requireItem(test, id), name + " block-to-item mapping");
        test.assertTrue(state.is(tool), name + " is missing its mining tool tag");
    }

    private static Item requireItem(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item is not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
