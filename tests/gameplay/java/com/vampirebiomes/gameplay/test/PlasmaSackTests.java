package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import java.util.function.Consumer;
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

public final class PlasmaSackTests implements ModInitializer {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final Identifier SACK = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_sack");
    private static final int EAT_TICKS = 40;

    @Override
    public void onInitialize() {
        register("port_plasma_sack_eating", test -> {
            eat(test, false, false, 5, 1.0, 1.0, "non-vampire");
            eat(test, null, true, 5, 1.0, 1.0, "entity tag without persistent vampire status");
            test.succeed();
        });
        register("port_plasma_sack_vampire_intake", test -> {
            // BP/scripts/vb/main.js:14380–14383,14732–14743: floor at zero, add eight, cap at 5 + level.
            eat(test, true, false, 5, -2.0, 8.0, "negative starting plasma");
            eat(test, true, false, 5, 0.5, 8.5, "exact +8 without an entity tag");
            eat(test, true, false, 5, 3.0, 10.0, "upgraded cap");
            eat(test, true, false, 5, 10.0, 10.0, "already at cap");
            eat(test, true, false, null, 0.0, 5.0, "default cap");
            test.succeed();
        });
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static void eat(GameTestHelper test, Boolean vampire, boolean tagged, Integer vampireLevel,
                            double initial, double expected, String label) {
        var sack = BuiltInRegistries.ITEM.getOptional(SACK)
                .orElseThrow(() -> test.assertionException(SACK + " item not registered"));
        var level = test.getLevel();
        test.setBlock(POS.below(), Blocks.STONE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS)));
            player.setOnGround(true);
            if (vampire != null) player.setAttached(VampirePlayerData.IS_VAMPIRE, vampire);
            if (vampireLevel != null) player.setAttached(VampirePlayerData.LEVEL, vampireLevel);
            if (tagged) player.addTag("isVampire");
            player.setAttached(VampirePlayerData.PLASMA, initial);
            player.getFoodData().setFoodLevel(20);
            player.setItemInHand(HAND, new ItemStack(sack));
            test.assertValueEqual(player.getMainHandItem().getMaxStackSize(), 1, "Plasma Sack stack limit");
            test.assertValueEqual(player.getMainHandItem().getUseAnimation(), ItemUseAnimation.EAT, "Plasma Sack animation");
            assertItems(test, player, sack, 1, 0, label + ": before use");

            for (boolean cancel : new boolean[]{true, false}) {
                test.assertValueEqual(player.getFoodData().getFoodLevel(), 20, label + ": full-hunger fixture");
                test.assertTrue(player.getMainHandItem().use(level, player, HAND).consumesAction(), label + ": eating did not start");
                test.assertTrue(player.isUsingItem(), label + ": not eating");
                test.assertValueEqual(player.getUseItemRemainingTicks(), EAT_TICKS, label + ": eating duration");
                // Advance the normal ServerPlayer use path, not finishUsingItem directly.
                for (int tick = 1; tick < EAT_TICKS; tick++) player.doTick();
                test.assertTrue(player.isUsingItem(), label + ": eating ended before tick 40");
                test.assertValueEqual(player.getUseItemRemainingTicks(), 1, label + ": ticks before completion");
                test.assertValueEqual(player.getAttached(VampirePlayerData.PLASMA), initial, label + ": plasma before completion");
                assertItems(test, player, sack, 1, 0, label + ": one tick before completion");

                if (cancel) {
                    player.releaseUsingItem();
                    test.assertFalse(player.isUsingItem(), label + ": release did not cancel eating");
                }
                player.doTick();
                test.assertFalse(player.isUsingItem(), label + ": eating did not end");
                var phase = label + (cancel ? ": after release and next tick" : ": after tick 40");
                test.assertValueEqual(player.getAttached(VampirePlayerData.PLASMA), cancel ? initial : expected, phase);
                // Only the non-vampire path has an unambiguous bundle return oracle.
                Integer bundles = cancel ? Integer.valueOf(0) : Boolean.TRUE.equals(vampire) ? null : Integer.valueOf(1);
                assertItems(test, player, sack, cancel ? 1 : 0, bundles, phase);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static void assertItems(GameTestHelper test, ServerPlayer player, Item sack, int sacks,
                                    Integer bundles, String phase) {
        var inventory = player.getInventory();
        int sackCount = 0;
        int bundleCount = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(sack)) sackCount += stack.getCount();
            if (stack.is(Items.BUNDLE)) bundleCount += stack.getCount();
        }
        test.assertValueEqual(sackCount, sacks, phase + ": sack inventory count");
        if (bundles != null) test.assertValueEqual(bundleCount, bundles, phase + ": bundle inventory count");
        test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, test.getBounds(),
                entity -> entity.getItem().is(sack) || (bundles != null && entity.getItem().is(Items.BUNDLE))).isEmpty(),
                phase + ": unexpected dropped item");
    }
}
