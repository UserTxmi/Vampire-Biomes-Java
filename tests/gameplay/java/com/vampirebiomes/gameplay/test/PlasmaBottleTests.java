package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class PlasmaBottleTests implements ModInitializer {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final int DRINK_TICKS = 40;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasma_bottle_drinking"),
                PlasmaBottleTests::drinking);
    }

    private static void drinking(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_bottle");
        var bottle = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        var level = test.getLevel();
        test.setBlock(POS.below(), Blocks.STONE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS)));
            player.setOnGround(true);
            player.setAttached(VampirePlayerData.IS_VAMPIRE, false);
            player.getFoodData().setFoodLevel(20);
            player.setItemInHand(HAND, new ItemStack(bottle));
            test.assertValueEqual(player.getMainHandItem().getMaxStackSize(), 1, "Plasma Bottle stack limit");
            test.assertValueEqual(player.getMainHandItem().getUseAnimation(), ItemUseAnimation.DRINK, "Plasma Bottle use animation");
            assertInventory(test, player, bottle, 1, 0, "before use");

            startDrinking(test, player);
            tickDrinking(test, player, DRINK_TICKS - 1);
            test.assertTrue(player.isUsingItem(), "drink must not finish before tick 40");
            test.assertValueEqual(player.getUseItemRemainingTicks(), 1, "remaining drink ticks before release");
            assertInventory(test, player, bottle, 1, 0, "one tick before completion");
            player.releaseUsingItem();
            test.assertFalse(player.isUsingItem(), "release must cancel drinking");
            player.doTick();
            assertInventory(test, player, bottle, 1, 0, "after cancellation and the next player tick");

            startDrinking(test, player);
            tickDrinking(test, player, DRINK_TICKS);
            test.assertFalse(player.isUsingItem(), "drink must finish on tick 40");
            assertInventory(test, player, bottle, 0, 1, "after completion");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void startDrinking(GameTestHelper test, ServerPlayer player) {
        test.assertValueEqual(player.getFoodData().getFoodLevel(), 20, "full-hunger fixture");
        test.assertTrue(player.getMainHandItem().use(player.level(), player, HAND).consumesAction(),
                "Plasma Bottle must start at full hunger");
        test.assertTrue(player.isUsingItem(), "native drinking did not start");
        test.assertValueEqual(player.getUseItemRemainingTicks(), DRINK_TICKS, "Plasma Bottle drink duration");
    }

    private static void tickDrinking(GameTestHelper test, ServerPlayer player, int ticks) {
        // The fixture connection does not drive the normal player tick. Run that native path,
        // not finishUsingItem directly, so both use duration and completion are exercised.
        for (int i = 0; i < ticks; i++) {
            test.assertTrue(player.isUsingItem(), "drink ended before native tick " + (i + 1));
            player.doTick();
        }
    }

    private static void assertInventory(GameTestHelper test, ServerPlayer player, Item bottle,
                                        int full, int empty, String phase) {
        var inventory = player.getInventory();
        int fullCount = 0;
        int emptyCount = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(bottle)) fullCount += stack.getCount();
            if (stack.is(Items.GLASS_BOTTLE)) emptyCount += stack.getCount();
        }
        test.assertValueEqual(fullCount, full, "Plasma Bottle count " + phase);
        test.assertValueEqual(emptyCount, empty, "Glass Bottle count " + phase);
        test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, test.getBounds(),
                entity -> entity.getItem().is(bottle) || entity.getItem().is(Items.GLASS_BOTTLE)).isEmpty(),
                "unexpected dropped bottle " + phase);
    }
}
