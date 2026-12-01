package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class NativeTrapdoorFuelTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final int SOURCE_BURN_TICKS = 15 * 20;
    private static final int OBSERVE_AT_TICK = 310;

    @Override
    public void onInitialize() {
        for (var family : List.of("dead", "profane", "plasmatic")) {
            var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", family + "_trapdoor");
            Registry.register(BuiltInRegistries.TEST_FUNCTION, testId(family), test -> assertBurn(test,
                    BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> test.assertionException("Missing " + id)),
                    SOURCE_BURN_TICKS));
        }
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("vanilla"),
                test -> assertBurn(test, Items.OAK_TRAPDOOR, 300));
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("nonfuel"), NativeTrapdoorFuelTests::assertNonfuel);
    }

    private static Identifier testId(String suffix) {
        return Identifier.fromNamespaceAndPath("vampirebiomes", "port_trapdoor_fuel_" + suffix);
    }

    private static void assertBurn(GameTestHelper test, Item fuel, int expectedTicks) {
        var furnace = furnace(test);
        var stack = new ItemStack(fuel);
        test.assertTrue(furnace.canPlaceItem(1, stack), "native fuel slot must accept " + stack);
        furnace.setItem(1, stack);
        var firstLit = new long[] {-1};
        var extinguished = new long[] {-1};
        test.onEachTick(() -> {
            var tick = test.getLevel().getGameTime();
            if (isLit(test)) {
                if (firstLit[0] < 0) firstLit[0] = tick;
            } else if (firstLit[0] >= 0 && extinguished[0] < 0) {
                extinguished[0] = tick;
            }
        });
        test.runAtTickTime(OBSERVE_AT_TICK, () -> {
            var id = BuiltInRegistries.ITEM.getKey(fuel);
            test.assertTrue(firstLit[0] >= 0, id + " did not ignite the furnace");
            test.assertTrue(extinguished[0] >= 0 && !isLit(test), id + " did not complete its burn");
            test.assertValueEqual(extinguished[0] - firstLit[0], (long) expectedTicks, id + " burn ticks");
            test.assertTrue(furnace.getItem(1).isEmpty(), id + " must be consumed with no remainder");
            test.assertTrue(ItemStack.matches(furnace.getItem(0), new ItemStack(Items.IRON_ORE)),
                    id + " must leave one ore unsmelted");
            test.assertTrue(ItemStack.matches(furnace.getItem(2), new ItemStack(Items.IRON_INGOT)),
                    id + " must produce exactly one ingot");
            test.succeed();
        });
    }

    private static void assertNonfuel(GameTestHelper test) {
        var furnace = furnace(test);
        var ironTrapdoor = new ItemStack(Items.IRON_TRAPDOOR);
        test.assertFalse(furnace.canPlaceItem(1, ironTrapdoor), "fuel slot must reject the vanilla iron trapdoor");
        furnace.setItem(1, ironTrapdoor.copy());
        test.onEachTick(() -> {
            if (isLit(test)) test.fail("Iron Trapdoor ignited the furnace");
        });
        test.runAtTickTime(OBSERVE_AT_TICK, () -> {
            test.assertFalse(isLit(test), "iron trapdoor must not light the furnace");
            test.assertTrue(ItemStack.matches(furnace.getItem(1), ironTrapdoor), "iron trapdoor must not be consumed");
            test.assertTrue(ItemStack.matches(furnace.getItem(0), new ItemStack(Items.IRON_ORE, 2)),
                    "without fuel both ore must remain");
            test.assertTrue(furnace.getItem(2).isEmpty(), "without fuel the result must remain empty");
            test.succeed();
        });
    }

    private static boolean isLit(GameTestHelper test) {
        return test.getBlockState(POS).getValue(BlockStateProperties.LIT);
    }

    private static FurnaceBlockEntity furnace(GameTestHelper test) {
        test.setBlock(POS, Blocks.FURNACE);
        if (test.getLevel().getBlockEntity(test.absolutePos(POS)) instanceof FurnaceBlockEntity furnace) {
            furnace.setItem(0, new ItemStack(Items.IRON_ORE, 2));
            return furnace;
        }
        throw test.assertionException("missing native test furnace");
    }
}
