package com.vampirebiomes.gameplay.test;

import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

final class ProfanePortalPlacementTests {
    private static final BlockPos ORIGIN = new BlockPos(1, 0, 1);
    private static final List<Block> TUFF = List.of(Blocks.POLISHED_TUFF, Blocks.CHISELED_TUFF,
            Blocks.CHISELED_TUFF_BRICKS, Blocks.TUFF_BRICKS, Blocks.POLISHED_TUFF_STAIRS,
            Blocks.TUFF_BRICK_STAIRS, Blocks.POLISHED_TUFF_SLAB, Blocks.TUFF_BRICK_SLAB);

    private ProfanePortalPlacementTests() {
    }

    static void placeRotations(GameTestHelper test) {
        for (int rotation = 1; rotation <= 4; rotation++) {
            place(test, rotation);
        }
        test.succeed();
    }

    private static void place(GameTestHelper test, int rotation) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane/portals/1/" + rotation);
        var level = test.getLevel();
        var template = level.getStructureTemplateManager().get(id)
                .orElseThrow(() -> test.assertionException(id + " template not found"));
        var expectedSize = rotation % 2 == 1 ? new Vec3i(15, 17, 11) : new Vec3i(11, 17, 15);
        test.assertValueEqual(template.getSize(), expectedSize, id + " dimensions from Bedrock audit");
        var origin = test.absolutePos(ORIGIN);
        var end = origin.offset(expectedSize.getX() - 1, expectedSize.getY() - 1, expectedSize.getZ() - 1);
        var bounds = test.getBounds();
        test.assertTrue(bounds.contains(origin.getX() + 0.5, origin.getY() + 0.5, origin.getZ() + 0.5)
                        && bounds.contains(end.getX() + 0.5, end.getY() + 0.5, end.getZ() + 0.5),
                id + " extends outside the isolated fixture");

        var palette = new java.util.ArrayList<>(TUFF);
        for (var name : List.of("profane_leaves", "profane_branch", "profane_wood")) {
            var blockId = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
            palette.add(BuiltInRegistries.BLOCK.getOptional(blockId)
                    .orElseThrow(() -> test.assertionException(blockId + " block not registered")));
        }
        var settings = new StructurePlaceSettings();
        var expected = new HashMap<BlockPos, BlockState>();
        for (var block : palette) {
            for (var cell : template.filterBlocks(origin, settings, block)) {
                test.assertTrue(expected.put(cell.pos(), cell.state()) == null, id + " duplicate cell " + cell.pos());
            }
        }
        // Job 145: each volume has 2,805 cells, including 2,466 omissions and no explicit air.
        test.assertValueEqual(expected.size(), 339, id + " occupied cells");
        if (rotation == 4) {
            var pos = origin.offset(3, 7, 8);
            var branchId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_branch");
            var branch = BuiltInRegistries.BLOCK.getOptional(branchId).orElseThrow();
            var saved = expected.get(pos);
            test.assertTrue(saved != null && saved.is(branch), id + " saved branch at (3,7,8)");
            var face = branch.getStateDefinition().getProperty("block_face");
            test.assertValueEqual(saved.getValue(face), Direction.DOWN, id + " saved branch face at (3,7,8)");
            var live = saved;
            for (var name : List.of("east_connected", "north_connected", "south_connected",
                    "vertical_connected", "west_connected")) {
                if (!(branch.getStateDefinition().getProperty(name) instanceof BooleanProperty flag)) {
                    throw test.assertionException(id + " missing branch flag " + name);
                }
                test.assertValueEqual(saved.getValue(flag), name.equals("east_connected"),
                        id + " saved branch at (3,7,8): " + name);
                live = live.setValue(flag, name.equals("south_connected"));
            }
            // Job 150: both saves carry east=true, but there is no west branch. The north
            // neighbor faces north, so the source's vertical-branch rule recomputes south only.
            expected.put(pos, live);
        }
        var marker = Blocks.STONE.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            if (!expected.containsKey(pos)) {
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
        for (var pos : BlockPos.betweenClosed(origin, end)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }
}
