package com.vampirebiomes.gameplay.test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class DeadSaplingTests {
    private static final Identifier SAPLING = id("dead_sapling");
    private static final BlockPos POS = new BlockPos(7, 1, 7);
    private static final BlockPos END = new BlockPos(14, 21, 14);
    private static final long MEAL_PASS = 6401L; // .304, group 1, clockwise 90
    private static final long MEAL_FAIL = 0L; // .731
    private static final List<String> PALETTE = List.of("dead_log", "dead_leaves", "dead_branch",
            "dead_side_flower", "dead_hanging_moss");

    // Job 167 offsets, in group order. Seeds select each group at clockwise 90 after a passing 1/8 roll.
    private static final List<Tree> TREES = List.of(new Tree(2, 3, 4184), new Tree(4, 3, 4144),
            new Tree(4, 5, 4098), new Tree(6, 5, 4100), new Tree(5, 4, 4129),
            new Tree(5, 4, 4105), new Tree(5, 5, 4103));

    private record Tree(int anchorX, int anchorZ, long seed) {}

    private DeadSaplingTests() {
    }

    static void placement(GameTestHelper test) {
        ProfaneSaplingTests.placement(test, SAPLING, block(test, "profane_dirt"), block(test, "profane_dirt_bones"));
    }

    static void potting(GameTestHelper test) {
        ProfaneSaplingPotTests.potting(test, SAPLING, id("potted_dead_sapling"));
    }

    static void randomGrowth(GameTestHelper test) {
        plant(test);
        var before = snapshot(test);
        randomTick(test, MEAL_PASS);
        assertWorld(test, before, "roll above the natural 1/8 cutoff");
        for (int group = 1; group <= TREES.size(); group++) {
            var tree = TREES.get(group - 1);
            randomTick(test, tree.seed());
            assertGrown(test, before, group);
            if (group < TREES.size()) {
                for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, END)) {
                    test.setBlock(pos, before.get(pos));
                }
            }
        }
        test.succeed();
    }

    static void bonemealGrowth(GameTestHelper test) {
        plant(test);
        var before = snapshot(test);
        boneMeal(test, MEAL_FAIL);
        assertWorld(test, before, "failed bone meal roll");
        boneMeal(test, MEAL_PASS);
        assertGrown(test, before, 1);
        test.succeed();
    }

    static void obstruction(GameTestHelper test) {
        plant(test);
        test.setBlock(POS.above(), Blocks.STONE);
        var before = snapshot(test);
        randomTick(test, TREES.getFirst().seed());
        assertWorld(test, before, "blocked space above sapling");
        test.setBlock(POS.above(), Blocks.AIR);

        // Inside group 1's clockwise volume, but not directly above the sapling.
        test.setBlock(POS.offset(-3, 1, -3), Blocks.STONE);
        before = snapshot(test);
        randomTick(test, TREES.getFirst().seed());
        assertWorld(test, before, "natural growth obstruction");
        boneMeal(test, MEAL_PASS);
        assertWorld(test, before, "bone meal growth obstruction");
        test.succeed();
    }

    private static void plant(GameTestHelper test) {
        var sapling = block(test, "dead_sapling");
        test.setBlock(POS.below(), Blocks.DIRT);
        test.setBlock(POS, sapling);
        test.assertBlockPresent(sapling, POS);
    }

    private static void randomTick(GameTestHelper test, long seed) {
        var state = test.getBlockState(POS);
        test.assertTrue(state.isRandomlyTicking(), "Dead Sapling is not eligible for random ticks");
        state.randomTick(test.getLevel(), test.absolutePos(POS), RandomSource.create(seed));
    }

    private static void boneMeal(GameTestHelper test, long seed) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            var hand = InteractionHand.MAIN_HAND;
            player.setItemInHand(hand, new ItemStack(Items.BONE_MEAL, 2));
            var pos = test.absolutePos(POS);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
            // Seed immediately before synchronous server interaction, as in the Profane Sapling test.
            level.getRandom().setSeed(seed);
            var result = player.gameMode.useItemOn(player, level, player.getItemInHand(hand), hand, hit);
            test.assertTrue(result.consumesAction(), "bone meal did not activate Dead Sapling");
            test.assertTrue(player.getMainHandItem().is(Items.BONE_MEAL), "remaining item is not bone meal");
            test.assertValueEqual(player.getMainHandItem().getCount(), 1, "Survival use consumes one bone meal");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static void assertGrown(GameTestHelper test, Map<BlockPos, BlockState> before, int group) {
        var manager = test.getLevel().getStructureTemplateManager();
        var templateId = id("dead/trees/" + group + "/1");
        var template = manager.get(templateId).orElseThrow(() -> test.assertionException(templateId + " not found"));
        var tree = TREES.get(group - 1);
        var size = template.getSize();
        // Source clockwise anchor: (az, 0, sx - 1 - ax). Java rotates around zero, so shift the pivot east.
        var corner = POS.offset(-tree.anchorZ(), 0, tree.anchorX() - (size.getX() - 1));
        var pivot = corner.east(size.getZ() - 1);
        var rotated = cells(test, template, pivot, Rotation.CLOCKWISE_90);
        test.assertFalse(rotated.isEmpty(), templateId + " has no expected growth cells");
        if (group == 1) {
            var savedId = id("dead/trees/1/2");
            var saved = manager.get(savedId).orElseThrow(() -> test.assertionException(savedId + " not found"));
            test.assertFalse(rotated.equals(cells(test, saved, corner, Rotation.NONE)),
                    "rotation-1 oracle must distinguish runtime rotation from saved 1/2");
        }
        var expected = new HashMap<>(before);
        rotated.forEach((pos, state) -> {
            test.assertTrue(expected.containsKey(pos), templateId + " expected cell outside fixture: " + pos);
            expected.put(pos, state);
        });
        assertWorld(test, expected, "runtime-rotated " + templateId + " at the sapling anchor");
    }

    private static Map<BlockPos, BlockState> cells(GameTestHelper test, StructureTemplate template,
                                                  BlockPos pivot, Rotation rotation) {
        var expected = new HashMap<BlockPos, BlockState>();
        var settings = new StructurePlaceSettings().setRotation(rotation);
        for (var name : PALETTE) {
            for (var cell : template.filterBlocks(pivot, settings, block(test, name))) {
                // filterBlocks already applies the rotation to the position and state.
                expected.put(cell.pos(), cell.state());
            }
        }
        return expected;
    }

    private static Map<BlockPos, BlockState> snapshot(GameTestHelper test) {
        var states = new HashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, END)) {
            states.put(pos.immutable(), test.getBlockState(pos));
        }
        return states;
    }

    private static void assertWorld(GameTestHelper test, Map<BlockPos, BlockState> expected, String operation) {
        for (var entry : expected.entrySet()) {
            test.assertValueEqual(test.getBlockState(entry.getKey()), entry.getValue(), operation + " at " + entry.getKey());
        }
    }

    private static Block block(GameTestHelper test, String name) {
        var id = id(name);
        return BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> test.assertionException(id + " block not registered"));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
