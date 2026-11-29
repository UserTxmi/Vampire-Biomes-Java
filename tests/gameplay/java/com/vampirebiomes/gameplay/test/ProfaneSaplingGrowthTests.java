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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ProfaneSaplingGrowthTests {
    private static final BlockPos SAPLING = new BlockPos(9, 2, 9);
    private static final BlockPos MAX = new BlockPos(18, 17, 18);
    // Legacy RandomSource draws: float/double roll, nextInt(7), nextInt(4).
    private static final long NATURAL_SUCCESS = 4622L; // .051, tree 1, clockwise 90
    private static final long MEAL_SUCCESS = 6401L; // .304, tree 1, clockwise 90
    private static final long MEAL_FAILURE = 0L; // .731

    private ProfaneSaplingGrowthTests() {
    }

    static void randomGrowth(GameTestHelper test) {
        plant(test);
        var before = snapshot(test);
        randomTick(test, MEAL_SUCCESS); // Above 1/8, below the bone meal cutoff.
        assertWorld(test, before, "natural chance rejected");
        randomTick(test, NATURAL_SUCCESS);
        assertGrown(test, before);
        test.succeed();
    }

    static void bonemealGrowth(GameTestHelper test) {
        plant(test);
        var before = snapshot(test);
        bonemeal(test, MEAL_FAILURE);
        assertWorld(test, before, "bone meal chance rejected");
        bonemeal(test, MEAL_SUCCESS);
        assertGrown(test, before);
        test.succeed();
    }

    static void rejection(GameTestHelper test) {
        plant(test);
        test.setBlock(SAPLING.above(), Blocks.STONE);
        var before = snapshot(test);
        randomTick(test, NATURAL_SUCCESS);
        assertWorld(test, before, "random tick with blocked space above");
        test.setBlock(SAPLING.above(), Blocks.AIR);

        // Tree 1 is 8x8x8. Rotation 90's source anchor is (4,0,3).
        // The stone is inside that growth volume but does not obstruct the space above the sapling.
        test.setBlock(SAPLING.offset(-4, 1, -3), Blocks.STONE);
        before = snapshot(test);
        randomTick(test, NATURAL_SUCCESS);
        assertWorld(test, before, "random tick with obstruction inside volume");
        bonemeal(test, MEAL_SUCCESS);
        assertWorld(test, before, "successful bone meal roll with obstruction inside volume");
        test.succeed();
    }

    private static void plant(GameTestHelper test) {
        var sapling = BuiltInRegistries.BLOCK.getOptional(id("profane_sapling"))
                .orElseThrow(() -> test.assertionException("Profane Sapling block not registered"));
        test.setBlock(SAPLING.below(), Blocks.DIRT);
        test.setBlock(SAPLING, sapling);
        test.assertBlockPresent(sapling, SAPLING);
    }

    private static void randomTick(GameTestHelper test, long seed) {
        var state = test.getBlockState(SAPLING);
        test.assertTrue(state.isRandomlyTicking(), "Profane Sapling is not eligible for random ticks");
        state.randomTick(test.getLevel(), test.absolutePos(SAPLING), RandomSource.create(seed));
    }

    private static void bonemeal(GameTestHelper test, long seed) {
        var player = test.makeMockServerPlayerInLevel();
        var level = test.getLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(SAPLING.west(2))));
            var hand = InteractionHand.MAIN_HAND;
            player.setItemInHand(hand, new ItemStack(Items.BONE_MEAL, 2));
            var pos = test.absolutePos(SAPLING);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
            // No scheduled ticks or other GameTests can interleave with this synchronous use call.
            level.getRandom().setSeed(seed);
            var result = player.gameMode.useItemOn(player, level, player.getItemInHand(hand), hand, hit);
            test.assertTrue(result.consumesAction(), "bone meal did not activate the sapling");
            test.assertTrue(player.getMainHandItem().is(Items.BONE_MEAL), "remaining item is not bone meal");
            test.assertValueEqual(player.getMainHandItem().getCount(), 1, "Survival use consumes one bone meal");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static Map<BlockPos, BlockState> snapshot(GameTestHelper test) {
        var states = new HashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, MAX)) {
            states.put(pos.immutable(), test.getBlockState(pos));
        }
        return states;
    }

    private static void assertGrown(GameTestHelper test, Map<BlockPos, BlockState> before) {
        var level = test.getLevel();
        var manager = level.getStructureTemplateManager();
        var template = manager.get(id("profane/trees/1/1"))
                .orElseThrow(() -> test.assertionException("Missing Profane Tree 1/1 growth source"));
        var savedRotation = manager.get(id("profane/trees/1/2"))
                .orElseThrow(() -> test.assertionException("Missing Profane Tree 1/2 comparison template"));
        // Bedrock 90 degrees: rotated anchor = (az, ay, sx - 1 - ax) = (4, 0, 3).
        // Java rotates around zero (x,z -> -z,x), so translate the normalized X corner by depth - 1.
        var corner = test.absolutePos(SAPLING.offset(-4, 0, -3));
        var pivot = corner.east(template.getSize().getZ() - 1);
        var settings = new StructurePlaceSettings().setRotation(Rotation.CLOCKWISE_90);
        var rotatedCells = cells(test, template, pivot, settings);
        var savedCells = cells(test, savedRotation, corner, new StructurePlaceSettings());
        test.assertFalse(rotatedCells.equals(savedCells), "tree 1 oracle cannot distinguish runtime rotation from saved 1/2");
        var expected = new HashMap<>(before);
        rotatedCells.forEach((pos, state) -> {
            var relative = pos.subtract(test.absolutePos(BlockPos.ZERO));
            test.assertTrue(expected.containsKey(relative), "expected tree extends outside fixture: " + relative);
            expected.put(relative, state);
        });
        assertWorld(test, expected, "rotated tree 1/1 at sapling anchor");
    }

    private static Map<BlockPos, BlockState> cells(GameTestHelper test, StructureTemplate template,
                                                  BlockPos pivot, StructurePlaceSettings settings) {
        var cells = new HashMap<BlockPos, BlockState>();
        for (var name : List.of("profane_log", "profane_vine", "profane_branch", "profane_leaves", "scary_profane_leaves")) {
            var block = BuiltInRegistries.BLOCK.getOptional(id(name))
                    .orElseThrow(() -> test.assertionException(name + " not registered"));
            for (var cell : template.filterBlocks(pivot, settings, block)) {
                cells.put(cell.pos(), cell.state());
            }
        }
        return cells;
    }

    private static void assertWorld(GameTestHelper test, Map<BlockPos, BlockState> expected, String operation) {
        for (var entry : expected.entrySet()) {
            test.assertValueEqual(test.getBlockState(entry.getKey()), entry.getValue(), operation + " at " + entry.getKey());
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
