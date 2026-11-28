package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class ProfaneRocksGameTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "profane_rocks_placement"),
                ProfaneRocksGameTests::verifyPlacement);
    }

    private static void verifyPlacement(GameTestHelper test) {
        // Source Profane Rocks 1/1 is 3 x 3 x 3 and contains no explicit air.
        var origin = new BlockPos(1, 1, 1);
        var dirt = origin;
        var dirtBones = origin.offset(0, 0, 1);
        var omitted = origin.offset(0, 0, 2);
        test.setBlock(dirt, Blocks.AIR);
        test.setBlock(dirtBones, Blocks.AIR);
        test.setBlock(omitted, Blocks.STONE);

        var level = test.getLevel();
        var server = level.getServer();
        var source = server.createCommandSourceStack().withLevel(level)
                .withPosition(Vec3.atLowerCornerOf(test.absolutePos(origin)));
        server.getCommands().performPrefixedCommand(source, "place template bg_vampirebiome:profane/rocks/1/1 ~ ~ ~");

        assertSoilState(test, dirt, "profane_dirt");
        assertSoilState(test, dirtBones, "profane_dirt_bones");
        test.assertBlockPresent(Blocks.STONE, omitted);
        test.succeed();
    }

    private static void assertSoilState(GameTestHelper test, BlockPos pos, String name) {
        var state = test.getBlockState(pos);
        test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(state.getBlock()),
                Identifier.fromNamespaceAndPath("bg_vampirebiome", name), "placed soil ID at " + pos);
        test.assertValueEqual(state, state.getBlock().defaultBlockState(), "placed soil state at " + pos);
    }
}
