package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.GameType;

public final class PlasmaticBeefGameTests implements ModInitializer {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "plasmatic_beef_consumption"),
                PlasmaticBeefGameTests::consumption);
    }

    private static void consumption(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_beef");
        var beef = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " is not registered"));
        for (boolean vampire : new boolean[]{false, true}) {
            ServerPlayer player = test.makeMockServerPlayerInLevel();
            try {
                GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
                if (vampire) {
                    player.addTag("isVampire");
                }
                ItemStack stack = new ItemStack(beef, 2);
                player.setItemInHand(HAND, stack);
                test.assertValueEqual(stack.getMaxStackSize(), 64, "Plasmatic Beef stack limit");
                test.assertValueEqual(stack.get(DataComponents.USE_EFFECTS).speedMultiplier(), 0.5F, "Movement while eating");
                test.assertValueEqual(stack.getUseAnimation(), ItemUseAnimation.EAT, "Eating animation");

                player.getFoodData().setFoodLevel(20);
                player.getFoodData().setSaturation(0.0F);
                test.assertFalse(stack.use(player.level(), player, HAND).consumesAction(), "Full player could eat Plasmatic Beef");
                checkNotConsumed(test, player, 20);

                player.getFoodData().setFoodLevel(11);
                startEating(test, player, stack);
                player.releaseUsingItem();
                checkNotConsumed(test, player, 11);

                startEating(test, player, stack);
                test.assertFalse(player.hasEffect(MobEffects.HUNGER), "Hunger applied before completion");
                player.setItemInHand(HAND, stack.finishUsingItem(player.level(), player));
                player.stopUsingItem();
                test.assertValueEqual(player.getItemInHand(HAND).getCount(), 1, "Plasmatic Beef remaining");
                test.assertValueEqual(player.getFoodData().getFoodLevel(), 15, "Food level after eating");
                test.assertValueEqual(player.getFoodData().getSaturationLevel(), 4.8F, "Saturation after eating");
                var hunger = player.getEffect(MobEffects.HUNGER);
                if (hunger == null) {
                    throw test.assertionException("Expected Hunger for eater with isVampire=" + vampire);
                }
                test.assertValueEqual(hunger.getDuration(), 600, "Hunger duration (ticks)");
                test.assertValueEqual(hunger.getAmplifier(), 0, "Hunger amplifier");
                test.assertFalse(player.hasEffect(MobEffects.POISON), "Plasmatic Beef applied Garlic's Poison");
            } finally {
                player.level().getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static void startEating(GameTestHelper test, ServerPlayer player, ItemStack stack) {
        test.assertTrue(stack.use(player.level(), player, HAND).consumesAction(), "Hungry player could not eat Plasmatic Beef");
        test.assertTrue(player.isUsingItem(), "Eating did not start");
        test.assertValueEqual(player.getUseItemRemainingTicks(), 40, "Eating duration (ticks)");
    }

    private static void checkNotConsumed(GameTestHelper test, ServerPlayer player, int foodLevel) {
        test.assertFalse(player.isUsingItem(), "Plasmatic Beef is still in use");
        test.assertValueEqual(player.getFoodData().getFoodLevel(), foodLevel, "Food level without completion");
        test.assertValueEqual(player.getFoodData().getSaturationLevel(), 0.0F, "Saturation without completion");
        test.assertValueEqual(player.getItemInHand(HAND).getCount(), 2, "Plasmatic Beef remaining without completion");
        test.assertFalse(player.hasEffect(MobEffects.HUNGER), "Hunger applied without completion");
        test.assertFalse(player.hasEffect(MobEffects.POISON), "Poison applied without completion");
    }
}
