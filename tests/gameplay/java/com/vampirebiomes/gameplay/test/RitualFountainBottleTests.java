package com.vampirebiomes.gameplay.test;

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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RitualFountainBottleTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_bottle"),
                RitualFountainBottleTests::filling);
    }

    private static void filling(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_fountain");
        var fountain = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
        var bottleId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_bottle");
        var bottle = BuiltInRegistries.ITEM.getOptional(bottleId)
                .orElseThrow(() -> test.assertionException(bottleId + " item not registered"));
        if (!(fountain.getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty liquid)
                || !(fountain.getStateDefinition().getProperty("half_level") instanceof BooleanProperty half)) {
            throw test.assertionException("Ritual Fountain must expose liquid_level and half_level");
        }
        var empty = fountain.defaultBlockState();
        test.assertValueEqual(empty.getValue(liquid), 0, "default liquid level");
        test.assertFalse(empty.getValue(half), "default half level");
        test.setBlock(POS.below(), Blocks.STONE);
        test.setBlock(POS, empty);
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
            assertInventory(test, player, bottle, 0, 0, "fresh player");
            use(test, player, new ItemStack(Items.STICK, 3), false, "unrelated item");
            // The source defers the fill and then defers hand removal. Allow both ticks without
            // requiring the Java port to reproduce internal script scheduling.
            afterUse(test, player, List.of(
                    () -> {
                        test.assertBlockState(POS, empty);
                        test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(Items.STICK, 3)),
                                "unrelated hand unchanged after the observation window");
                        assertInventory(test, player, bottle, 0, 0, "after unrelated use");
                        use(test, player, new ItemStack(bottle), true, "first pour");
                    },
                    () -> {
                        test.assertBlockState(POS, empty.setValue(half, true));
                        assertInventory(test, player, bottle, 0, 1, "first pour");
                        // Native exchange may put the Glass Bottle in the selected slot.
                        // Select an empty slot before equipping the next input, rather than overwriting it.
                        selectEmptyHotbarSlot(test, player);
                        use(test, player, new ItemStack(bottle), true, "second pour");
                    },
                    () -> {
                        test.assertBlockState(POS, empty.setValue(liquid, 1));
                        assertInventory(test, player, bottle, 0, 2, "second pour");
                        // Seed the full state without exercising the separate onFillUp ritual handler.
                        test.setBlock(POS, empty.setValue(liquid, 4));
                        selectEmptyHotbarSlot(test, player);
                        use(test, player, new ItemStack(bottle), false, "full fountain");
                    },
                    () -> {
                        test.assertBlockState(POS, empty.setValue(liquid, 4));
                        test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(bottle)),
                                "a full fountain must leave the held bottle untouched");
                        assertInventory(test, player, bottle, 1, 2, "full fountain rejection");
                    }), 0);
            scheduled = true;
        } finally {
            if (!scheduled) remove(test, player);
        }
    }

    private static void afterUse(GameTestHelper test, ServerPlayer player, List<Runnable> steps, int index) {
        test.runAtTickTime(test.getTick() + 2, () -> {
            boolean scheduled = false;
            try {
                steps.get(index).run();
                if (index + 1 == steps.size()) {
                    test.succeed();
                } else {
                    afterUse(test, player, steps, index + 1);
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
        throw test.assertionException("fountain fixture needs an empty hotbar slot for the next Plasma Bottle");
    }

    private static void use(GameTestHelper test, ServerPlayer player, ItemStack held, boolean accepted, String label) {
        player.setItemInHand(HAND, held);
        var pos = test.absolutePos(POS);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), held, HAND, hit);
        test.assertValueEqual(result.consumesAction(), accepted, label + " block interaction");
        test.assertFalse(player.isUsingItem(), label + " must not start drinking");
    }

    private static void assertInventory(GameTestHelper test, ServerPlayer player, Item bottle,
                                        int full, int empty, String label) {
        var inventory = player.getInventory();
        int fullCount = 0;
        int emptyCount = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (stack.is(bottle)) fullCount += stack.getCount();
            if (stack.is(Items.GLASS_BOTTLE)) emptyCount += stack.getCount();
        }
        test.assertValueEqual(fullCount, full, label + " Plasma Bottle count");
        test.assertValueEqual(emptyCount, empty, label + " Glass Bottle count");
        test.assertFalse(player.isUsingItem(), label + " must not be drinking after the scheduled window");
        test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, test.getBounds(),
                entity -> entity.getItem().is(bottle) || entity.getItem().is(Items.GLASS_BOTTLE)).isEmpty(),
                label + " must not drop duplicate bottles");
    }

    private static void remove(GameTestHelper test, ServerPlayer player) {
        test.getLevel().getServer().getPlayerList().remove(player);
    }
}
