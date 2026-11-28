package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

public final class GarlicGameTests implements ModInitializer {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, id("garlic_consumption"), GarlicGameTests::consumption);
    }

    private static void consumption(GameTestHelper test) {
        Item garlic = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", "garlic"))
                .orElseThrow(() -> test.assertionException("Garlic is not registered"));
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        try {
            // The built-in connected mock reports Creative; use Survival's eating and stack rules.
            GameType.SURVIVAL.updatePlayerAbilities(player.getAbilities());
            player.getFoodData().setFoodLevel(16);
            ItemStack stack = new ItemStack(garlic, 3);
            test.assertValueEqual(stack.getMaxStackSize(), 64, "Garlic stack limit");
            test.assertValueEqual(stack.get(DataComponents.USE_EFFECTS).speedMultiplier(), 0.5F, "Movement while eating");
            player.setItemInHand(HAND, stack);
            startEating(test, player, stack);
            player.releaseUsingItem();
            test.assertFalse(player.isUsingItem(), Component.literal("Garlic is still in use after release"));
            checkFood(test, player, 16, 3);
            test.assertFalse(player.hasEffect(MobEffects.POISON), Component.literal("Interrupted eating applied Poison"));

            startEating(test, player, stack);
            finishEating(player, stack);
            checkFood(test, player, 17, 2);
            test.assertFalse(player.hasEffect(MobEffects.POISON), Component.literal("Untagged eater was poisoned"));

            player.addTag("isVampire");
            player.setAttached(VampirePlayerData.IS_VAMPIRE, true);
            player.setAttached(VampirePlayerData.PLASMA, 2.0);
            player.getFoodData().setFoodLevel(20);
            test.assertFalse(stack.use(player.level(), player, HAND).consumesAction(), Component.literal("Full eater could eat Garlic"));
            test.assertFalse(player.isUsingItem(), Component.literal("Full eater started eating Garlic"));
            checkFood(test, player, 20, 2);
            test.assertFalse(player.hasEffect(MobEffects.POISON), Component.literal("Rejected use applied Poison"));

            player.getFoodData().setFoodLevel(17);
            startEating(test, player, stack);
            test.assertFalse(player.hasEffect(MobEffects.POISON), Component.literal("Poison applied before Garlic was eaten"));
            finishEating(player, stack);
            checkFood(test, player, 18, 1);
            MobEffectInstance poison = player.getEffect(MobEffects.POISON);
            if (poison == null) {
                throw test.assertionException("Eater with isVampire tag did not receive Poison");
            }
            test.assertValueEqual(poison.getDuration(), 300, "Poison duration (ticks)");
            test.assertValueEqual(poison.getAmplifier(), 0, "Poison amplifier");
            test.assertValueEqual(player.getAttachedOrElse(VampirePlayerData.PLASMA, 0.0), 2.0,
                    "Garlic must not restore plasma even for a vampire player");
        } finally {
            player.level().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void startEating(GameTestHelper test, ServerPlayer player, ItemStack stack) {
        test.assertTrue(stack.use(player.level(), player, HAND).consumesAction(), "Hungry player could not eat Garlic");
        test.assertTrue(player.isUsingItem(), "Eating did not start");
        test.assertValueEqual(player.getUseItemRemainingTicks(), 40, "Eating duration (ticks)");
    }

    private static void finishEating(ServerPlayer player, ItemStack stack) {
        // Exercise the public completion hook immediately so the effect has not ticked down.
        player.setItemInHand(HAND, stack.finishUsingItem(player.level(), player));
        player.stopUsingItem();
    }

    private static void checkFood(GameTestHelper test, ServerPlayer player, int foodLevel, int count) {
        test.assertValueEqual(player.getFoodData().getFoodLevel(), foodLevel, "Food level");
        test.assertValueEqual(player.getItemInHand(HAND).getCount(), count, "Garlic remaining");
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("vampirebiomes", path);
    }
}
