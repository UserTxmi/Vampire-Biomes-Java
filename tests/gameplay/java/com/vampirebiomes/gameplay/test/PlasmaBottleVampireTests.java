package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import java.util.Objects;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class PlasmaBottleVampireTests implements ModInitializer {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final int DRINK_TICKS = 40;

    @Override
    public void onInitialize() {
        register("port_plasma_bottle_vampire_intake", PlasmaBottleVampireTests::intake);
        register("port_plasma_bottle_vampire_gate", PlasmaBottleVampireTests::gate);
    }

    private static void register(String name, java.util.function.Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static void intake(GameTestHelper test) {
        // BP/scripts/vb/main.js:14380–14383,14732–14743: cap = 5 + vampire level;
        // floor the initial plasma at zero, then add the Bottle's plasma_food nutrition of four.
        drink(test, true, false, null, -2.0, 4.0, "negative starting plasma is floored");
        drink(test, true, false, null, 0.5, 4.5, "adds exactly four below cap without an entity tag");
        drink(test, true, false, null, 3.0, 5.0, "default level caps at five");
        drink(test, true, false, 4, 6.5, 9.0, "upgraded level caps at nine");
        drink(test, true, false, 4, 9.0, 9.0, "already at upgraded cap");
        test.succeed();
    }

    private static void gate(GameTestHelper test) {
        drink(test, false, false, 4, 2.0, 2.0, "explicit non-vampire state");
        drink(test, null, true, 4, 2.0, 2.0, "entity tag without persistent vampire state");
        test.succeed();
    }

    private static void drink(GameTestHelper test, Boolean vampire, boolean tagged, Integer vampireLevel,
                              double initial, double expected, String label) {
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
            if (vampire != null) player.setAttached(VampirePlayerData.IS_VAMPIRE, vampire);
            if (vampireLevel != null) player.setAttached(VampirePlayerData.LEVEL, vampireLevel);
            player.setAttached(VampirePlayerData.PLASMA, initial);
            if (tagged) player.addTag("isVampire");
            player.getFoodData().setFoodLevel(20);
            player.setItemInHand(HAND, new ItemStack(bottle));
            for (boolean cancel : new boolean[]{true, false}) {
                test.assertTrue(player.getMainHandItem().use(level, player, HAND).consumesAction(), label + ": native use did not start");
                test.assertTrue(player.isUsingItem(), label + ": not drinking");
                test.assertValueEqual(player.getUseItemRemainingTicks(), DRINK_TICKS, label + ": drink duration");
                // The fixture has no live client tick packets; advance the normal ServerPlayer use path.
                for (int tick = 0; tick < DRINK_TICKS - 1; tick++) player.doTick();
                test.assertTrue(player.isUsingItem(), label + ": drink ended before tick 40");
                test.assertValueEqual(player.getAttached(VampirePlayerData.PLASMA), initial, label + ": plasma before completion");
                if (cancel) player.releaseUsingItem();
                player.doTick();
                test.assertFalse(player.isUsingItem(), label + ": drinking did not stop");
                test.assertValueEqual(player.getAttached(VampirePlayerData.PLASMA), cancel ? initial : expected,
                        label + (cancel ? ": plasma after cancellation" : ": plasma after completed use"));
                test.assertValueEqual(player.getMainHandItem().is(bottle), cancel, label + ": input consumption");
            }
            test.assertTrue(Objects.equals(player.getAttached(VampirePlayerData.IS_VAMPIRE), vampire), label + ": vampire flag changed");
            test.assertTrue(Objects.equals(player.getAttached(VampirePlayerData.LEVEL), vampireLevel), label + ": vampire level changed");
            test.assertValueEqual(player.entityTags().contains("isVampire"), tagged, label + ": entity tag changed");
            // Source has both a native remainder and a vampire-only scripted bottle grant.
            // Their combined Bedrock runtime result is not an oracle for this test.
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }
}
