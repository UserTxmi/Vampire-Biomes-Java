package com.vampirebiomes.gameplay.test;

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

public final class DecorativeBookshelfFuelTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_fuel_aged"),
                test -> assertBurn(test, shelf(test, "aged_bookshelf")));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_fuel_old"),
                test -> assertBurn(test, shelf(test, "old_bookshelf")));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_fuel_vanilla"),
                test -> assertBurn(test, Items.BOOKSHELF));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_fuel_nonfuel"),
                DecorativeBookshelfFuelTests::assertNonfuel);
    }

    private static void assertBurn(GameTestHelper test, Item fuel) {
        var furnace = furnace(test);
        furnace.setItem(1, new ItemStack(fuel));
        var firstLit = new long[] {-1};
        var extinguished = new long[] {-1};
        test.onEachTick(() -> {
            var tick = test.getLevel().getGameTime();
            var lit = isLit(test);
            if (lit && firstLit[0] < 0) {
                firstLit[0] = tick;
            } else if (!lit && firstLit[0] >= 0 && extinguished[0] < 0) {
                extinguished[0] = tick;
            }
        });
        test.runAtTickTime(310, () -> {
            var id = BuiltInRegistries.ITEM.getKey(fuel);
            test.assertTrue(firstLit[0] >= 0, id + " did not ignite the furnace");
            test.assertTrue(extinguished[0] >= 0, id + " did not extinguish after one burn");
            test.assertValueEqual(extinguished[0] - firstLit[0], 300L, id + " burn ticks");
            test.assertTrue(furnace.getItem(1).isEmpty(), id + " must be consumed with no fuel remainder");
            test.assertTrue(ItemStack.matches(furnace.getItem(0), new ItemStack(Items.IRON_ORE)),
                    id + " must leave one of the two Iron Ore unsmelted");
            test.assertTrue(ItemStack.matches(furnace.getItem(2), new ItemStack(Items.IRON_INGOT)),
                    id + " must produce exactly one Iron Ingot");
            test.succeed();
        });
    }

    private static void assertNonfuel(GameTestHelper test) {
        var furnace = furnace(test);
        var cobblestone = new ItemStack(Items.COBBLESTONE);
        test.assertFalse(furnace.canPlaceItem(1, cobblestone), "fuel slot must reject Cobblestone");
        // Force the stack into the inventory to check that native ticking also rejects it.
        furnace.setItem(1, cobblestone.copy());
        test.onEachTick(() -> {
            if (isLit(test)) test.fail("Cobblestone ignited the furnace");
        });
        test.runAtTickTime(310, () -> {
            test.assertTrue(ItemStack.matches(furnace.getItem(1), cobblestone), "Cobblestone must not be consumed");
            test.assertTrue(ItemStack.matches(furnace.getItem(0), new ItemStack(Items.IRON_ORE, 2)),
                    "without fuel both Iron Ore must remain");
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

    private static Item shelf(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
    }
}
