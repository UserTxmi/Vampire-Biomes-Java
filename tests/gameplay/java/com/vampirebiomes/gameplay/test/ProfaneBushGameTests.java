package com.vampirebiomes.gameplay.test;

import java.util.List;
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

public final class ProfaneBushGameTests implements ModInitializer {
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);
    private static final Identifier LEAF = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_leaves");
    private static final Map<String, Boolean> LEAF_FLAGS = Map.of(
            "persistent_bit", false, "placed", false, "updated_bit", false);

    private record Bush(int variant, int rotation, BlockPos leaf, BlockPos omitted) {}

    // One occupied and one omitted cell independently read from each Bedrock save.
    private static final List<Bush> BUSHES = List.of(
            new Bush(1, 1, new BlockPos(0, 0, 2), BlockPos.ZERO),
            new Bush(1, 2, new BlockPos(1, 0, 0), BlockPos.ZERO),
            new Bush(1, 3, BlockPos.ZERO, new BlockPos(0, 0, 3)),
            new Bush(1, 4, new BlockPos(0, 0, 1), BlockPos.ZERO),
            new Bush(2, 1, new BlockPos(0, 0, 1), BlockPos.ZERO),
            new Bush(2, 2, new BlockPos(1, 0, 1), BlockPos.ZERO),
            new Bush(2, 3, new BlockPos(0, 0, 1), BlockPos.ZERO),
            new Bush(2, 4, new BlockPos(0, 0, 1), BlockPos.ZERO),
            new Bush(3, 1, new BlockPos(0, 0, 2), BlockPos.ZERO),
            new Bush(3, 2, new BlockPos(1, 0, 1), BlockPos.ZERO),
            new Bush(3, 3, BlockPos.ZERO, new BlockPos(0, 0, 2)),
            new Bush(3, 4, BlockPos.ZERO, new BlockPos(0, 1, 0)));

    @Override
    public void onInitialize() {
        for (var bush : BUSHES) {
            var id = Identifier.fromNamespaceAndPath("vampirebiomes", "profane_bush_" + bush.variant() + "_" + bush.rotation());
            Registry.register(BuiltInRegistries.TEST_FUNCTION, id, test -> verifyPlacement(test, bush));
        }
    }

    private static void verifyPlacement(GameTestHelper test, Bush bush) {
        var leaf = ORIGIN.offset(bush.leaf());
        var omitted = ORIGIN.offset(bush.omitted());
        test.setBlock(leaf, Blocks.AIR);
        test.setBlock(omitted, Blocks.STONE);

        var level = test.getLevel();
        var server = level.getServer();
        var source = server.createCommandSourceStack().withLevel(level)
                .withPosition(Vec3.atLowerCornerOf(test.absolutePos(ORIGIN)));
        server.getCommands().performPrefixedCommand(source,
                "place template bg_vampirebiome:profane/bushes/" + bush.variant() + "/" + bush.rotation() + " ~ ~ ~");

        var state = test.getBlockState(leaf);
        test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(state.getBlock()), LEAF, "placed leaf ID at " + leaf);
        test.assertValueEqual(state.getProperties().stream().collect(Collectors.toMap(Property::getName, state::getValue)),
                LEAF_FLAGS, "placed leaf state at " + leaf);
        test.assertBlockPresent(Blocks.STONE, omitted);
        test.succeed();
    }
}
