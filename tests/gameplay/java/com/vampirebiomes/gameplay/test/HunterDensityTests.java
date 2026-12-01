package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;

final class HunterDensityTests {
    private static final BlockPos ATTEMPT = new BlockPos(8, 3, 8);
    private static final BlockPos ORIGIN = new BlockPos(12, 6, 8);

    static void threshold(GameTestHelper test) {
        HunterLightFixture.atMidnight(test, () -> checkThreshold(test));
        test.succeed();
    }

    private static void checkThreshold(GameTestHelper test) {
        var type = setup(test);
        var mobs = new ArrayList<Mob>();
        try {
            assertAttempt(test, type, true, "zero surface Hunters");
            spawn(test, type, EntitySpawnReason.NATURAL, mobs);
            assertAttempt(test, type, true, "one surface Hunter");
            spawn(test, type, EntitySpawnReason.NATURAL, mobs);
            assertAttempt(test, type, false, "two surface Hunters");
        } finally {
            mobs.forEach(Mob::discard);
        }
        assertAttempt(test, type, true, "after removing both Hunters");
    }

    static void chunkBoundary(GameTestHelper test) {
        HunterLightFixture.atMidnight(test, () -> checkChunkBoundary(test));
        test.succeed();
    }

    private static void checkChunkBoundary(GameTestHelper test) {
        var level = test.getLevel();
        var attemptPos = test.absolutePos(ATTEMPT);
        var center = ChunkPos.containing(attemptPos);
        var origin = ChunkPos.containing(test.absolutePos(ORIGIN));
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(center), "attempt fixture chunk not entity-ready: " + center);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(origin), "Hunter origin chunk not entity-ready: " + origin);
        var type = setup(test);
        var offsets = List.of(new ChunkPos(5, 0), new ChunkPos(4, -5), new ChunkPos(-5, -5),
                new ChunkPos(4, 0), new ChunkPos(-4, -4));
        var allowed = List.of(true, true, true, false, false);
        var results = new ArrayList<Boolean>();
        var mobs = new ArrayList<Mob>();
        try {
            // Both Hunters stay in an entity-ready fixture chunk. Only candidate terrain is needed remotely.
            for (int i = 0; i < 2; i++) {
                var hunter = spawn(test, type, EntitySpawnReason.NATURAL, mobs);
                hunter.snapTo(attemptPos.getX() + 0.5, attemptPos.getY(), attemptPos.getZ() + 0.5);
                test.assertValueEqual(ChunkPos.containing(hunter.blockPosition()), center, "Hunter census chunk");
                assertLoaded(test, hunter);
            }
            for (var offset : offsets) {
                // Subtract so the existing Hunters have the stated offset from the attempted chunk.
                var candidateChunk = new ChunkPos(center.x() - offset.x(), center.z() - offset.z());
                results.add(attemptInChunk(test, type, candidateChunk, mobs));
            }
            for (int i = 0; i < offsets.size(); i++) {
                var offset = offsets.get(i);
                test.assertValueEqual(results.get(i), allowed.get(i), "Hunter density at chunk offset "
                        + offset.x() + "," + offset.z());
            }
        } finally {
            mobs.forEach(Mob::discard);
        }
    }

    private static boolean attemptInChunk(GameTestHelper test, EntityType<?> type, ChunkPos chunk, List<Mob> owned) {
        var level = test.getLevel();
        // Load full terrain, without asking the server to start ticking remote entities.
        level.getChunk(chunk.x(), chunk.z());
        var column = new BlockPos(chunk.getMinBlockX() + 8, 0, chunk.getMinBlockZ() + 8);
        var support = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column);
        var pos = support.above();
        var original = level.getBlockState(support);
        test.assertTrue(original.isAir() && !level.isOutsideBuildHeight(pos.above(2)),
                "no room for density candidate at " + pos);
        try {
            test.assertTrue(level.setBlockAndUpdate(support, Blocks.GRASS_BLOCK.defaultBlockState()),
                    "could not place candidate grass at " + support);
            test.assertValueEqual(level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, pos), pos,
                    "candidate surface at " + pos);
            test.assertTrue(level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                    && level.getBlockState(pos.above(2)).isAir(), "candidate headroom at " + pos);
            test.assertTrue(SpawnPlacements.isSpawnPositionOk(type, level, pos), "invalid candidate at " + pos);
            test.assertTrue(level.getMaxLocalRawBrightness(pos) <= 5, "candidate is not dark at " + pos);
            test.assertTrue(level.getEntitiesOfClass(Mob.class, censusBounds(test, chunk),
                    mob -> mob.getType() == type && !owned.contains(mob)).isEmpty(),
                    "foreign Hunter in candidate census around " + chunk);
            return SpawnPlacements.checkSpawnRules(type, level, EntitySpawnReason.NATURAL, pos, RandomSource.create(0L));
        } finally {
            level.setBlockAndUpdate(support, original);
        }
    }

    static void originAndReload(GameTestHelper test) {
        HunterLightFixture.atMidnight(test, () -> checkOriginAndReload(test));
        test.succeed();
    }

    private static void checkOriginAndReload(GameTestHelper test) {
        var type = setup(test);
        var level = test.getLevel();
        var mobs = new ArrayList<Mob>();
        try {
            spawn(test, type, EntitySpawnReason.STRUCTURE, mobs);
            spawn(test, type, EntitySpawnReason.NATURAL, mobs);
            assertAttempt(test, type, true, "one structure Hunter and one surface Hunter");
            var moving = spawn(test, type, EntitySpawnReason.NATURAL, mobs);
            var underground = ORIGIN.below(4);
            test.setBlock(underground.below(), Blocks.STONE);
            for (int i = 0; i < 3; i++) {
                test.setBlock(underground.above(i), Blocks.AIR);
            }
            var below = test.absolutePos(underground);
            moving.snapTo(below.getX() + 0.5, below.getY(), below.getZ() + 0.5);
            test.assertBlockPresent(Blocks.GRASS_BLOCK, ORIGIN.below());
            test.assertTrue(level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, below).getY() > below.getY(),
                    "moved Hunter must be below the surface");
            assertLoaded(test, moving);
            boolean allowedBeforeReload = attempt(test, type);

            var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            moving.saveWithoutId(saved);
            moving.discard();
            var restored = create(test, type, EntitySpawnReason.LOAD);
            mobs.add(restored);
            restored.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved.buildResult()));
            test.assertValueEqual(restored.blockPosition(), below, "reloaded Hunter position under the surface");
            test.assertTrue(level.addFreshEntity(restored), "could not insert reloaded Hunter");
            assertLoaded(test, restored);
            assertAttempt(test, type, false, "reloaded surface-origin Hunter still counts underground");
            test.assertFalse(allowedBeforeReload, "surface-origin Hunter still counts after moving underground");
        } finally {
            mobs.forEach(Mob::discard);
        }
    }

    private static EntityType<?> setup(GameTestHelper test) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter"))
                .orElseThrow(() -> test.assertionException("Vampire Hunter is not registered"));
        var level = test.getLevel();
        for (var pos : List.of(ATTEMPT, ORIGIN)) {
            test.setBlock(pos.below(), Blocks.GRASS_BLOCK);
            for (int i = 0; i < 3; i++) {
                test.setBlock(pos.above(i), Blocks.AIR);
            }
            var absolute = test.absolutePos(pos);
            test.assertValueEqual(level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, absolute), absolute,
                    "fixture must have unobstructed surface grass at " + pos);
            test.assertTrue(SpawnPlacements.isSpawnPositionOk(type, level, absolute), "invalid placement at " + pos);
            test.assertTrue(level.getMaxLocalRawBrightness(absolute) <= 5, "fixture is not dark at " + pos);
        }
        var chunk = ChunkPos.containing(test.absolutePos(ATTEMPT));
        test.assertTrue(level.getEntitiesOfClass(Mob.class, censusBounds(test, chunk), mob -> mob.getType() == type).isEmpty(),
                "density fixture already has a loaded Hunter in the 9x9 area");
        return type;
    }

    private static Mob spawn(GameTestHelper test, EntityType<?> type, EntitySpawnReason reason, List<Mob> mobs) {
        var level = test.getLevel();
        var pos = test.absolutePos(ORIGIN);
        var hunter = create(test, type, reason);
        mobs.add(hunter);
        hunter.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        hunter.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), reason, null);
        test.assertTrue(level.addFreshEntity(hunter), "could not insert Hunter with origin " + reason);
        assertLoaded(test, hunter);
        return hunter;
    }

    private static Mob create(GameTestHelper test, EntityType<?> type, EntitySpawnReason reason) {
        if (type.create(test.getLevel(), reason) instanceof Mob hunter) {
            return hunter;
        }
        throw test.assertionException("Could not create Hunter with reason " + reason);
    }

    private static AABB censusBounds(GameTestHelper test, ChunkPos chunk) {
        var level = test.getLevel();
        return new AABB(chunk.getMinBlockX() - 64, level.getMinY(), chunk.getMinBlockZ() - 64,
                chunk.getMaxBlockX() + 65, level.getMaxY() + 1, chunk.getMaxBlockZ() + 65);
    }

    private static void assertLoaded(GameTestHelper test, Mob hunter) {
        var level = test.getLevel();
        var nearby = level.getEntitiesOfClass(Mob.class, hunter.getBoundingBox().inflate(1), mob -> mob == hunter);
        test.assertValueEqual(nearby.size(), 1, "Hunter must be visible to loaded-entity queries at " + hunter.blockPosition());
    }

    private static boolean attempt(GameTestHelper test, EntityType<?> type) {
        return SpawnPlacements.checkSpawnRules(type, test.getLevel(), EntitySpawnReason.NATURAL,
                test.absolutePos(ATTEMPT), RandomSource.create(0L));
    }

    private static void assertAttempt(GameTestHelper test, EntityType<?> type, boolean allowed, String label) {
        test.assertValueEqual(attempt(test, type), allowed, "Hunter density: " + label);
    }
}
