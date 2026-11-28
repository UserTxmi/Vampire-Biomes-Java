package com.vampirebiomes.gameplay.test;

import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

public final class BlackRootsGameTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "black_roots_placement"),
                BlackRootsGameTests::verifyPlacement);
    }

    private static void verifyPlacement(GameTestHelper test) {
        // Local offsets are from the checked-in Black Roots 1/1 template (7 x 3 x 6).
        var origin = new BlockPos(1, 1, 1);
        var blackstone = origin.offset(1, 0, 4);
        var leaf = origin.offset(3, 0, 2);
        var explicitAir = origin.offset(5, 1, 0);
        var omitted = origin;
        // The vanilla fossil fixture bounds the test; clear its contents in the placement area.
        for (var pos : BlockPos.betweenClosed(origin, origin.offset(6, 2, 5))) {
            test.setBlock(pos, Blocks.AIR);
        }
        test.setBlock(explicitAir, Blocks.STONE);
        test.setBlock(omitted, Blocks.STONE);
        test.assertBlockPresent(Blocks.AIR, blackstone);
        test.assertBlockPresent(Blocks.AIR, leaf);
        test.assertBlockPresent(Blocks.STONE, explicitAir);
        test.assertBlockPresent(Blocks.STONE, omitted);

        placeTemplate(test, origin, "bg_vampirebiome:profane/black_roots/1/1");

        test.assertBlockPresent(Blocks.BLACKSTONE, blackstone);
        var leafState = test.getBlockState(leaf);
        test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(leafState.getBlock()),
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_leaves"), "placed leaf ID");
        test.assertValueEqual(leafState.getProperties().stream()
                        .collect(Collectors.toMap(Property::getName, leafState::getValue)),
                Map.of("persistent_bit", false, "placed", false, "updated_bit", false), "placed leaf state");
        test.assertBlockPresent(Blocks.AIR, explicitAir);
        test.assertBlockPresent(Blocks.STONE, omitted);
        test.succeed();
    }

    private static void placeTemplate(GameTestHelper test, BlockPos origin, String id) {
        var level = test.getLevel();
        var server = level.getServer();
        var source = server.createCommandSourceStack().withLevel(level)
                .withPosition(Vec3.atLowerCornerOf(test.absolutePos(origin)));
        server.getCommands().performPrefixedCommand(source, "place template " + id + " ~ ~ ~");
    }
}
