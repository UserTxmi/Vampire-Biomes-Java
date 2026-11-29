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

final class ProfaneTreePlacementTests {
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);
    private static final List<String> PALETTE = List.of("profane_log", "profane_vine", "profane_branch",
            "profane_leaves", "scary_profane_leaves");

    private ProfaneTreePlacementTests() {
    }

    static void placeRotations(GameTestHelper test, int group) {
        for (int rotation = 1; rotation <= 4; rotation++) {
            place(test, group, rotation);
        }
        test.succeed();
    }

    private static void place(GameTestHelper test, int group, int rotation) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane/trees/" + group + "/" + rotation);
        var level = test.getLevel();
        var template = level.getStructureTemplateManager().get(id)
                .orElseThrow(() -> test.assertionException(id + " template not found"));
        var origin = test.absolutePos(ORIGIN);
        var size = template.getSize();
        var end = origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        var bounds = test.getBounds();
        test.assertTrue(bounds.contains(origin.getX() - 0.5, origin.getY() - 0.5, origin.getZ() - 0.5)
                        && bounds.contains(end.getX() + 1.5, end.getY() + 1.5, end.getZ() + 1.5),
                id + " does not fit inside the one-block fixture margin: " + size);

        var settings = new StructurePlaceSettings();
        var expected = new HashMap<BlockPos, BlockState>();
        // The independent Python suite checks the decoded palette and coordinates against Bedrock.
        for (var name : PALETTE) {
            var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", name))
                    .orElseThrow(() -> test.assertionException(name + " block not registered"));
            for (var cell : template.filterBlocks(origin, settings, block)) {
                test.assertTrue(expected.put(cell.pos(), cell.state()) == null, id + " duplicate cell " + cell.pos());
            }
        }
        test.assertTrue(!expected.isEmpty(), id + " has no decoded tree cells");
        var airCells = template.filterBlocks(origin, settings, Blocks.AIR);
        // Source audit job 113: only 6/4 contains explicit air, with three cells.
        test.assertValueEqual(airCells.size(), group == 6 && rotation == 4 ? 3 : 0, id + " explicit-air cells");
        for (var cell : airCells) {
            test.assertTrue(expected.put(cell.pos(), cell.state()) == null, id + " duplicate air cell " + cell.pos());
        }

        var marker = Blocks.STONE.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            var state = expected.get(pos);
            if (state == null || state.isAir()) {
                level.setBlockAndUpdate(pos, marker);
                test.assertValueEqual(level.getBlockState(pos), marker, id + " marker setup at " + pos.subtract(origin));
            }
        }
        test.assertTrue(template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_ALL),
                id + " native placement failed");
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            test.assertValueEqual(level.getBlockState(pos), expected.getOrDefault(pos, marker),
                    id + " cell " + pos.subtract(origin));
        }
        // Clear this rotation's volume before the next one; do not write outside the fixture margin.
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }
}
