package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import java.util.ArrayList;
import java.util.Objects;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;

public final class PlasmaDropGameTests implements ModInitializer {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final Identifier DROP = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop");
    private static final Identifier BEEF = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_beef");
    private static final ResourceKey<Recipe<?>> BEEF_RECIPE = ResourceKey.create(Registries.RECIPE, BEEF);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "plasma_drop_consumption"),
                PlasmaDropGameTests::consumption);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "plasmatic_beef_crafting"),
                PlasmaDropGameTests::crafting);
    }

    private static void consumption(GameTestHelper test) {
        Item drop = requireDrop(test);
        checkConsumption(test, drop, 20, true, false, null, null, 1.0);
        checkConsumption(test, drop, 11, true, false, 4, 8.5, 9.0);
        checkConsumption(test, drop, 20, null, true, null, null, null);
        checkConsumption(test, drop, 11, false, false, 4, 3.5, 3.5);
        test.succeed();
    }

    private static void checkConsumption(GameTestHelper test, Item drop, int food, Boolean vampire,
                                         boolean tagged, Integer level, Double plasma, Double expectedPlasma) {
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        try {
            GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
            if (tagged) {
                player.addTag("isVampire");
            }
            if (vampire != null) {
                player.setAttached(VampirePlayerData.IS_VAMPIRE, vampire);
            }
            if (level != null) {
                player.setAttached(VampirePlayerData.LEVEL, level);
            }
            if (plasma != null) {
                player.setAttached(VampirePlayerData.PLASMA, plasma);
            }
            player.getFoodData().setFoodLevel(food);
            player.getFoodData().setSaturation(3.0F);
            ItemStack stack = new ItemStack(drop, 2);
            player.setItemInHand(HAND, stack);
            test.assertValueEqual(stack.getMaxStackSize(), 64, "Plasma Drop stack limit");
            test.assertValueEqual(stack.getUseAnimation(), ItemUseAnimation.EAT, "Plasma Drop use animation");
            test.assertValueEqual(stack.get(DataComponents.USE_EFFECTS).speedMultiplier(), 0.5F, "Movement while eating");

            startEating(test, player, stack);
            checkOutcome(test, player, food, 2, plasma, "before completion");
            player.releaseUsingItem();
            test.assertFalse(player.isUsingItem(), "Plasma Drop still in use after release");
            checkOutcome(test, player, food, 2, plasma, "after release");

            startEating(test, player, stack);
            player.setItemInHand(HAND, stack.finishUsingItem(player.level(), player));
            player.stopUsingItem();
            checkOutcome(test, player, food, 1, expectedPlasma, "after completion");
            test.assertTrue(Objects.equals(player.getAttached(VampirePlayerData.IS_VAMPIRE), vampire), "Vampire flag changed");
            test.assertTrue(Objects.equals(player.getAttached(VampirePlayerData.LEVEL), level), "Vampire level changed");
            test.assertValueEqual(player.entityTags().contains("isVampire"), tagged, "Entity tag presence");
        } finally {
            player.level().getServer().getPlayerList().remove(player);
        }
    }

    private static void startEating(GameTestHelper test, ServerPlayer player, ItemStack stack) {
        test.assertTrue(stack.use(player.level(), player, HAND).consumesAction(), "Player could not eat Plasma Drop");
        test.assertTrue(player.isUsingItem(), "Plasma Drop use did not start");
        test.assertValueEqual(player.getUseItemRemainingTicks(), 40, "Plasma Drop use duration (ticks)");
    }

    private static void checkOutcome(GameTestHelper test, ServerPlayer player, int food, int count,
                                     Double plasma, String phase) {
        test.assertValueEqual(player.getItemInHand(HAND).getCount(), count, "Drop count " + phase);
        test.assertValueEqual(player.getFoodData().getFoodLevel(), food, "Food level " + phase);
        test.assertValueEqual(player.getFoodData().getSaturationLevel(), 3.0F, "Saturation " + phase);
        Double actual = player.getAttached(VampirePlayerData.PLASMA);
        test.assertTrue(Objects.equals(actual, plasma), "Expected plasma " + plasma + ", got " + actual + " " + phase);
        test.assertFalse(player.hasEffect(MobEffects.HUNGER), "Plasma Drop applied Hunger " + phase);
        test.assertFalse(player.hasEffect(MobEffects.POISON), "Plasma Drop applied Poison " + phase);
    }

    private static void crafting(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var key = BEEF_RECIPE;
        test.assertTrue(manager.byKey(key).isPresent(), BEEF + " crafting recipe did not load");
        Item drop = requireDrop(test);
        var grid = new ArrayList<ItemStack>();
        for (int slot = 0; slot < 9; slot++) {
            grid.add(new ItemStack(slot == 4 ? Items.ROTTEN_FLESH : drop));
        }
        CraftingInput input = CraftingInput.of(3, 3, grid);
        var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Plasma Drop ring did not match any crafting recipe"));
        test.assertValueEqual(match.id(), key, "Recipe matched by Plasma Drop ring");
        ItemStack result = match.value().assemble(input);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(result.getItem()), BEEF, "Crafted item");
        test.assertValueEqual(result.getCount(), 1, "Crafted count");
        grid.set(0, ItemStack.EMPTY);
        test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, grid), level, key)
                .filter(recipe -> recipe.id().equals(key)).isPresent(), "Recipe accepted a missing Plasma Drop");
        grid.set(0, new ItemStack(Items.ROTTEN_FLESH));
        grid.set(4, new ItemStack(drop));
        test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, CraftingInput.of(3, 3, grid), level, key)
                .filter(recipe -> recipe.id().equals(key)).isPresent(), "Recipe accepted Rotten Flesh outside the center");

        for (Item ingredient : new Item[]{drop, Items.ROTTEN_FLESH}) {
            ServerPlayer player = test.makeMockServerPlayerInLevel();
            try {
                var inventory = player.getInventory();
                test.assertFalse(player.getRecipeBook().contains(key), "Recipe known before acquiring an ingredient");
                ItemStack unrelated = new ItemStack(Items.STICK);
                inventory.setItem(0, unrelated);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, unrelated);
                test.assertFalse(player.getRecipeBook().contains(key), "Unrelated item unlocked the recipe");
                ItemStack acquired = new ItemStack(ingredient);
                inventory.setItem(0, acquired);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, acquired);
                test.assertTrue(player.getRecipeBook().contains(key), BuiltInRegistries.ITEM.getKey(ingredient) + " did not unlock the recipe");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static Item requireDrop(GameTestHelper test) {
        return BuiltInRegistries.ITEM.getOptional(DROP)
                .orElseThrow(() -> test.assertionException(DROP + " is not registered"));
    }
}
