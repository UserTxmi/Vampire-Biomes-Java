package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Both source blocks declare a water-contact pop rule, independent of scripted loot. */
public final class NativeAnimatedPlantBreakTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_animated_plant_break_water"),
                NativeAnimatedPlantBreakTests::water);
    }

    private static void water(GameTestHelper test) {
        var eye = new BlockPos(6, 4, 8);
        var soul = new BlockPos(10, 4, 8);
        var columns = List.of(eye, soul);
        prepare(test, eye, "eye_tall_plant");
        prepare(test, soul, "soul_plant");
        // Leave the isolated columns dry long enough to show that neither pair falls by itself.
        test.runAtTickTime(6, () -> {
            assertPair(test, eye, plant(test, "eye_tall_plant"));
            assertPair(test, soul, plant(test, "soul_plant"));
            columns.forEach(lower -> test.setBlock(lower.east(), Blocks.WATER));
        });
        test.runAtTickTime(18, () -> {
            for (var lower : columns) {
                var fluid = test.getLevel().getFluidState(test.absolutePos(lower));
                test.assertTrue(fluid.is(FluidTags.WATER) && !fluid.isSource(),
                        "flowing water must replace the lower half at " + lower);
                test.assertBlockPresent(Blocks.WATER, lower);
                test.assertBlockPresent(Blocks.AIR, lower.above());
                test.assertBlockPresent(Blocks.DIRT, lower.below());
                test.assertBlockPresent(Blocks.WATER, lower.east());
            }
            test.succeed();
        });
    }

    private static void prepare(GameTestHelper test, BlockPos lower, String name) {
        var source = lower.east();
        test.setBlock(lower.below(), Blocks.DIRT);
        test.setBlock(source.below(), Blocks.STONE);
        for (var cell : List.of(lower, source)) {
            test.setBlock(cell.north(), Blocks.STONE);
            test.setBlock(cell.south(), Blocks.STONE);
        }
        test.setBlock(lower.west(), Blocks.STONE);
        test.setBlock(source.east(), Blocks.STONE);
        test.setBlock(source, Blocks.AIR);
        var plant = plant(test, name);
        DoublePlantBlock.placeAt(test.getLevel(), plant.defaultBlockState(), test.absolutePos(lower), Block.UPDATE_ALL);
        assertPair(test, lower, plant);
    }

    private static void assertPair(GameTestHelper test, BlockPos lower, Block plant) {
        var state = plant.defaultBlockState();
        test.assertBlockState(lower, state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        test.assertBlockState(lower.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static Block plant(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", name))
                .orElseThrow(() -> test.assertionException("Missing block " + name));
    }
}
