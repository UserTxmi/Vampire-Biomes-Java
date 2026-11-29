package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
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

final class ProfaneDryLakePlacementTests {
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);
    private static final List<String> PALETTE = List.of("dark_mushroom", "messy_profane_bush", "profane_branch",
            "profane_bush", "profane_dirt", "profane_dirt_bones", "profane_grass", "profane_leaves",
            "profane_log", "profane_long_grass", "profane_short_grass", "scary_profane_leaves");

    private ProfaneDryLakePlacementTests() {
    }

    static void placeRotations(GameTestHelper test, int group) {
        for (int rotation = 1; rotation <= 4; rotation++) {
            place(test, group, rotation);
        }
        test.succeed();
    }

    private static void place(GameTestHelper test, int group, int rotation) {
        var id = id("profane/dry_lakes/" + group + "/" + rotation);
        var level = test.getLevel();
        var template = level.getStructureTemplateManager().get(id)
                .orElseThrow(() -> test.assertionException(id + " template not found"));
        var size = sourceSize(group, rotation);
        test.assertValueEqual(template.getSize(), size, id + " archive dimensions");
        var origin = test.absolutePos(ORIGIN);
        var end = origin.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        var outsideMin = origin.offset(-1, -1, -1);
        var outsideMax = end.offset(1, 1, 1);
        var bounds = test.getBounds();
        test.assertTrue(bounds.contains(outsideMin.getX() + 0.5, outsideMin.getY() + 0.5, outsideMin.getZ() + 0.5)
                        && bounds.contains(outsideMax.getX() + 0.5, outsideMax.getY() + 0.5, outsideMax.getZ() + 0.5),
                id + " does not fit with one-block padding: " + size);

        var settings = new StructurePlaceSettings();
        var palette = new ArrayList<Block>();
        palette.add(Blocks.AIR);
        for (var name : PALETTE) {
            var blockId = id(name);
            palette.add(BuiltInRegistries.BLOCK.getOptional(blockId)
                    .orElseThrow(() -> test.assertionException(blockId + " block not registered")));
        }
        var expected = new HashMap<BlockPos, BlockState>();
        for (var block : palette) {
            for (var cell : template.filterBlocks(origin, settings, block)) {
                test.assertTrue(inside(cell.pos(), origin, end), id + " template cell outside volume: " + cell.pos());
                test.assertTrue(expected.put(cell.pos(), cell.state()) == null, id + " duplicate cell: " + cell.pos());
            }
        }
        // Job 36: every primary cell is populated, including explicit air; there are no omissions.
        test.assertValueEqual(expected.size(), size.getX() * size.getY() * size.getZ(), id + " decoded cell count");
        test.assertTrue(expected.values().stream().anyMatch(BlockState::isAir), id + " has no explicit air to verify");
        var marker = Blocks.STONE.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(outsideMin, outsideMax)) {
            level.setBlockAndUpdate(pos, marker);
            test.assertValueEqual(level.getBlockState(pos), marker, id + " marker setup at " + pos.subtract(origin));
        }
        test.assertTrue(template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_ALL),
                id + " native placement failed");
        for (var pos : BlockPos.betweenClosed(outsideMin, outsideMax)) {
            test.assertValueEqual(level.getBlockState(pos), expected.getOrDefault(pos, marker),
                    id + " cell " + pos.subtract(origin));
        }
        for (var pos : BlockPos.betweenClosed(outsideMin, outsideMax)) {
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        }
    }

    private static boolean inside(BlockPos pos, BlockPos min, BlockPos max) {
        return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
    }

    private static Vec3i sourceSize(int group, int rotation) {
        boolean odd = rotation % 2 == 1;
        return switch (group) {
            case 1 -> odd ? new Vec3i(10, 5, 11) : new Vec3i(11, 5, 10);
            case 2, 6, 7 -> new Vec3i(9, 4, 9);
            case 3 -> new Vec3i(8, 4, 8);
            case 4, 8 -> new Vec3i(6, 4, 6);
            case 5 -> odd ? new Vec3i(9, 4, 10) : new Vec3i(10, 4, 9);
            case 9 -> new Vec3i(6, 3, 6);
            default -> throw new IllegalArgumentException("Unexpected dry lake group " + group);
        };
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
