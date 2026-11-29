package com.vampirebiomes.gameplay.test;

import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

final class DeadTreePlacementTests {
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);
    private static final List<String> PALETTE = List.of("dead_log", "dead_leaves", "dead_branch",
            "dead_side_flower", "dead_hanging_moss");

    private DeadTreePlacementTests() {
    }

    static void placeRotations(GameTestHelper test, int group) {
        for (int rotation = 1; rotation <= 4; rotation++) {
            place(test, group, rotation);
        }
        test.succeed();
    }

    private static void place(GameTestHelper test, int group, int rotation) {
        var id = id("dead/trees/" + group + "/" + rotation);
        var level = test.getLevel();
        var template = level.getStructureTemplateManager().get(id)
                .orElseThrow(() -> test.assertionException(id + " template not found"));
        var size = sourceSize(group, rotation);
        test.assertValueEqual(template.getSize(), size, id + " original archive dimensions");
        var origin = test.absolutePos(ORIGIN);
        var end = origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        var bounds = test.getBounds();
        test.assertTrue(bounds.contains(origin.getX() - 0.5, origin.getY() - 0.5, origin.getZ() - 0.5)
                        && bounds.contains(end.getX() + 1.5, end.getY() + 1.5, end.getZ() + 1.5),
                id + " does not fit inside the one-block fixture margin: " + size);

        var settings = new StructurePlaceSettings();
        var expected = new HashMap<BlockPos, BlockState>();
        // test_dead_trees.py independently checks the saved positions and states against Bedrock.
        for (var name : PALETTE) {
            var block = BuiltInRegistries.BLOCK.getOptional(id(name))
                    .orElseThrow(() -> test.assertionException(id(name) + " block not registered"));
            for (var cell : template.filterBlocks(origin, settings, block)) {
                test.assertTrue(expected.put(cell.pos(), cell.state()) == null, id + " duplicate cell " + cell.pos());
            }
        }
        test.assertTrue(!expected.isEmpty(), id + " has no decoded tree cells");
        int volume = size.getX() * size.getY() * size.getZ();
        test.assertTrue(expected.size() < volume, id + " has no omitted cells");
        test.assertTrue(template.filterBlocks(origin, settings, Blocks.AIR).isEmpty(), id + " has explicit air");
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

    private static Vec3i sourceSize(int group, int rotation) {
        return switch (group) {
            case 1 -> new Vec3i(6, 8, 6);
            case 2 -> rotation % 2 == 1 ? new Vec3i(9, 10, 10) : new Vec3i(10, 10, 9);
            case 3 -> new Vec3i(10, 13, 10);
            case 4 -> new Vec3i(11, 15, 11);
            case 5 -> new Vec3i(11, 17, 11);
            case 6 -> new Vec3i(12, 19, 11);
            case 7 -> new Vec3i(13, 20, 13);
            default -> throw new IllegalArgumentException("Unexpected dead tree group " + group);
        };
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
