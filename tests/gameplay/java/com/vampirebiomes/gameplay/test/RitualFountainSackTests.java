package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RitualFountainSackTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final double INITIAL_PLASMA = 1.0;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_sack"),
                RitualFountainSackTests::filling);
    }

    private record Pour(String label, Item input, BlockState before, BlockState after,
                        boolean accepted, int sacks, int bundles, int glass) {
    }

    private static void filling(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_fountain");
        var fountain = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
        var sack = requireItem(test, "plasma_sack");
        var bottle = requireItem(test, "plasma_bottle");
        if (!(fountain.getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty liquid)
                || !(fountain.getStateDefinition().getProperty("half_level") instanceof BooleanProperty half)) {
            throw test.assertionException("Ritual Fountain must expose liquid_level and half_level");
        }
        var empty = fountain.defaultBlockState().setValue(liquid, 0).setValue(half, false);
        var one = empty.setValue(liquid, 1);
        var oneAndHalf = one.setValue(half, true);
        var twoAndHalf = oneAndHalf.setValue(liquid, 2);
        var three = empty.setValue(liquid, 3);
        var full = empty.setValue(liquid, 4);
        var fullAndHalf = full.setValue(half, true);
        // BP/scripts/vb/main.js:13951–13974. Seed the full states rather than triggering onFillUp.
        var pours = List.of(
                new Pour("Sack into empty fountain", sack, empty, one, true, 0, 1, 0),
                new Pour("Bottle after Sack", bottle, one, oneAndHalf, true, 0, 1, 1),
                new Pour("Sack preserves an existing half level", sack, oneAndHalf, twoAndHalf, true, 0, 2, 1),
                new Pour("Bottle completes the preserved half level", bottle, twoAndHalf, three, true, 0, 2, 2),
                new Pour("full fountain", sack, full, full, false, 1, 2, 2),
                new Pour("full fountain with half flag", sack, fullAndHalf, fullAndHalf, false, 2, 2, 2));
        test.setBlock(POS.below(), Blocks.STONE);
        test.setBlock(POS, empty);
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
            player.getFoodData().setFoodLevel(20);
            // A completed accidental eat would grant plasma; the player is well below the cap.
            player.setAttached(VampirePlayerData.IS_VAMPIRE, true);
            player.setAttached(VampirePlayerData.LEVEL, 5);
            player.setAttached(VampirePlayerData.PLASMA, INITIAL_PLASMA);
            pour(test, player, sack, bottle, pours, 0);
            scheduled = true;
        } finally {
            if (!scheduled) remove(test, player);
        }
    }

    private static void pour(GameTestHelper test, ServerPlayer player, Item sack, Item bottle,
                             List<Pour> pours, int index) {
        var pour = pours.get(index);
        if (!pour.accepted()) test.setBlock(POS, pour.before());
        test.assertBlockState(POS, pour.before());
        selectEmptyHotbarSlot(test, player);
        var held = new ItemStack(pour.input());
        player.setItemInHand(HAND, held);
        var pos = test.absolutePos(POS);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), held, HAND, hit);
        test.assertValueEqual(result.consumesAction(), pour.accepted(), pour.label() + ": block interaction");
        assertNotEating(test, player, pour.label());

        // Observe after the same two-tick window used by the Bottle fixture.
        test.runAtTickTime(test.getTick() + 2, () -> {
            boolean scheduled = false;
            try {
                test.assertBlockState(POS, pour.after());
                assertNotEating(test, player, pour.label());
                assertCount(test, player, sack, pour.sacks(), pour.label());
                assertCount(test, player, bottle, 0, pour.label());
                assertCount(test, player, Items.BUNDLE, pour.bundles(), pour.label());
                assertCount(test, player, Items.GLASS_BOTTLE, pour.glass(), pour.label());
                if (!pour.accepted()) {
                    test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(sack)),
                            pour.label() + ": held Sack must stay unchanged");
                }
                if (index + 1 == pours.size()) {
                    test.succeed();
                } else {
                    pour(test, player, sack, bottle, pours, index + 1);
                    scheduled = true;
                }
            } finally {
                if (!scheduled) remove(test, player);
            }
        });
    }

    private static void selectEmptyHotbarSlot(GameTestHelper test, ServerPlayer player) {
        var inventory = player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                inventory.setSelectedSlot(slot);
                return;
            }
        }
        throw test.assertionException("fountain fixture needs an empty hotbar slot for the next pour");
    }

    private static void assertNotEating(GameTestHelper test, ServerPlayer player, String label) {
        test.assertFalse(player.isUsingItem(), label + ": must not start eating or drinking");
        test.assertValueEqual(player.getAttached(VampirePlayerData.PLASMA), INITIAL_PLASMA, label + ": player plasma");
    }

    private static void assertCount(GameTestHelper test, ServerPlayer player, Item item, int expected, String label) {
        var inventory = player.getInventory();
        int count = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        test.assertValueEqual(count, expected, label + ": inventory count for " + item);
        test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, test.getBounds(),
                entity -> entity.getItem().is(item)).isEmpty(), label + ": unexpected dropped " + item);
    }

    private static Item requireItem(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }

    private static void remove(GameTestHelper test, ServerPlayer player) {
        test.getLevel().getServer().getPlayerList().remove(player);
    }
}
