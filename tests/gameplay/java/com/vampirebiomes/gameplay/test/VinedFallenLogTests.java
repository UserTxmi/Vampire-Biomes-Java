package com.vampirebiomes.gameplay.test;

import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

final class VinedFallenLogTests {
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);

    private VinedFallenLogTests() {
    }

    static void placeRotations(GameTestHelper test, int group) {
        for (int rotation = 1; rotation <= 4; rotation++) {
            place(test, Identifier.fromNamespaceAndPath("bg_vampirebiome",
                    "profane/fallen_logs/" + group + "/" + rotation));
        }
        test.succeed();
    }

    private static void place(GameTestHelper test, Identifier id) {
        var level = test.getLevel();
        var origin = test.absolutePos(ORIGIN);
        var template = level.getStructureTemplateManager().get(id)
                .orElseThrow(() -> test.assertionException(id + " template not found"));
        var settings = new StructurePlaceSettings();
        var expected = new HashMap<BlockPos, BlockState>();
        // The Python source-parity check verifies the Java palette and occupied coordinates against Bedrock.
        for (var name : List.of("profane_log", "profane_vine", "profane_branch")) {
            var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", name))
                    .orElseThrow(() -> test.assertionException(name + " block not registered"));
            for (var cell : template.filterBlocks(origin, settings, block)) {
                test.assertTrue(expected.put(cell.pos(), cell.state()) == null,
                        id + " duplicate template cell at " + cell.pos().subtract(origin));
            }
        }
        test.assertTrue(!expected.isEmpty(), id + " has no decoded cells");

        var size = template.getSize();
        var end = origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        test.assertTrue(test.getBounds().contains(end.getX() + 0.5, end.getY() + 0.5, end.getZ() + 0.5),
                id + " extends outside the test fixture: " + size);
        var marker = Blocks.STONE.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            if (!expected.containsKey(pos)) {
                level.setBlockAndUpdate(pos, marker);
            }
        }
        test.assertTrue(template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_ALL),
                id + " native placement failed");
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            // Full state equality covers log axes, vine facing, and every branch connection flag.
            test.assertValueEqual(level.getBlockState(pos), expected.getOrDefault(pos, marker),
                    id + " cell " + pos.subtract(origin));
        }
        // Reset after checking each rotation, so prior rotations cannot influence the next placement.
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }
}
