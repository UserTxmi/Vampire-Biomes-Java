package com.vampirebiomes.gameplay.test;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.levelgen.Heightmap;

final class HunterPlacementTests {
    private static final BlockPos CENTER = new BlockPos(8, 3, 8);
    // The 26.3 motion-blocking heightmap is tag-based; full-cube custom soils are not in that vanilla tag.
    private static final Heightmap.Types SURFACE = Heightmap.Types.WORLD_SURFACE;

    static void substrates(GameTestHelper test) {
        HunterLightFixture.atMidnight(test, () -> checkSubstrates(test));
        test.succeed();
    }

    private static void checkSubstrates(GameTestHelper test) {
        var type = hunter(test);
        for (var support : List.of(Blocks.GRASS_BLOCK, block(test, "profane_grass"),
                block(test, "plasmatic_grass"), block(test, "dead_grass"))) {
            setCandidate(test, CENTER, support);
            assertCandidate(test, type, CENTER, true);
            assertDark(test, CENTER);
            test.assertTrue(rules(test, type, CENTER), "Hunter rejected source substrate " + support);
        }
        for (var support : List.of(Blocks.DIRT, block(test, "profane_dirt"), block(test, "dead_dirt"))) {
            setCandidate(test, CENTER, support);
            assertCandidate(test, type, CENTER, true);
            assertDark(test, CENTER);
            test.assertFalse(rules(test, type, CENTER), "Hunter accepted non-source substrate " + support);
        }
    }

    static void surface(GameTestHelper test) {
        HunterLightFixture.atMidnight(test, () -> checkSurface(test));
        test.succeed();
    }

    private static void checkSurface(GameTestHelper test) {
        var type = hunter(test);
        var covered = CENTER.east(4);
        setCandidate(test, CENTER, Blocks.GRASS_BLOCK);
        setCandidate(test, covered, Blocks.GRASS_BLOCK);
        test.setBlock(covered.above(4), Blocks.STONE);
        assertCandidate(test, type, CENTER, true);
        assertCandidate(test, type, covered, false);
        assertDark(test, CENTER);
        assertDark(test, covered);
        test.assertTrue(eligible(test, type, CENTER), "Hunter rejected open surface grass");
        test.assertFalse(eligible(test, type, covered), "Hunter accepted grass below a solid roof");
    }

    static void brightness(GameTestHelper test) {
        var type = hunter(test);
        var five = CENTER.east(6);
        var six = CENTER.east(6).south(6);
        for (var candidate : List.of(CENTER, five, six)) {
            setCandidate(test, candidate, Blocks.GRASS_BLOCK);
        }
        var fiveSource = five.east();
        var sixSource = six.east();
        test.setBlock(fiveSource, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 6));
        test.setBlock(sixSource, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 7));
        HunterLightFixture.afterBlockLight(test, () -> {
            assertBoundary(test, type, CENTER, 0, true);
            assertBoundary(test, type, five, 5, true);
            assertBoundary(test, type, six, 6, false);
        }, fiveSource, sixSource);
    }

    static void weather(GameTestHelper test) {
        var type = hunter(test);
        var level = test.getLevel();
        var absolute = test.absolutePos(CENTER);
        setCandidate(test, CENTER, Blocks.GRASS_BLOCK);
        assertCandidate(test, type, CENTER, true);
        float rain = level.getRainLevel(1.0F);
        float thunder = level.getThunderLevel(1.0F);
        var clock = level.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
        long time = level.getOverworldClockTime();
        try {
            // Test environments set clocks at batch start. Pin twilight after chunk setup so both
            // samples use the same point on the vanilla daylight timeline (clear ~6, thunder ~5).
            level.clockManager().setTotalTicks(clock, 13380);
            applyWeather(test, 0.0F);
            test.assertFalse(level.isRaining(), "clear twilight fixture");
            test.assertValueEqual(level.getBrightness(LightLayer.BLOCK, absolute), 0, "twilight block light");
            int clearLight = level.getMaxLocalRawBrightness(absolute);
            test.assertTrue(clearLight > 5, "clear twilight must be above cutoff: " + lightDetails(test, absolute));
            boolean clear = rules(test, type, CENTER);
            applyWeather(test, 1.0F);
            test.assertTrue(level.isThundering(), "storm twilight fixture");
            int storm = level.getMaxLocalRawBrightness(absolute);
            test.assertTrue(storm <= 5, "storm must cross the cutoff from " + clearLight + ": " + lightDetails(test, absolute));
            test.assertFalse(rules(test, type, CENTER), "Hunter accepted grass darkened only by weather");
            test.assertFalse(clear, "Hunter accepted clear-weather brightness " + clearLight);
        } finally {
            level.clockManager().setTotalTicks(clock, time);
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            HunterLightFixture.refreshSkylight(level);
        }
        test.succeed();
    }

    private static void assertBoundary(GameTestHelper test, EntityType<?> type, BlockPos pos, int brightness,
                                       boolean expected) {
        assertCandidate(test, type, pos, true);
        var absolute = test.absolutePos(pos);
        test.assertValueEqual(test.getLevel().getBrightness(LightLayer.BLOCK, absolute), brightness, "fixture block light");
        test.assertValueEqual(test.getLevel().getMaxLocalRawBrightness(absolute), brightness, "fixture local brightness");
        test.assertValueEqual(rules(test, type, pos), expected, "Hunter eligibility at brightness " + brightness);
    }

    private static void assertDark(GameTestHelper test, BlockPos pos) {
        int light = test.getLevel().getMaxLocalRawBrightness(test.absolutePos(pos));
        test.assertTrue(light <= 5, "expected a dark fixture at " + pos + ", brightness " + light);
    }

    private static void setCandidate(GameTestHelper test, BlockPos pos, Block support) {
        test.setBlock(pos.below(), support);
        for (int i = 0; i < 3; i++) {
            test.setBlock(pos.above(i), Blocks.AIR);
        }
    }

    private static void assertCandidate(GameTestHelper test, EntityType<?> type, BlockPos pos, boolean surface) {
        var level = test.getLevel();
        var absolute = test.absolutePos(pos);
        test.assertTrue(level.getDifficulty() != Difficulty.PEACEFUL, "vanilla Peaceful gate would mask the predicate");
        test.assertTrue(SpawnPlacementTypes.ON_GROUND.isSpawnPositionOk(level, absolute, type),
                "fixture is not a valid vanilla on-ground position: " + pos);
        test.assertBlockPresent(Blocks.AIR, pos.above(2));
        var top = level.getHeightmapPos(SURFACE, absolute);
        test.assertValueEqual(top.equals(absolute), surface,
                "fixture surface at " + absolute + ": support=" + level.getBlockState(absolute.below())
                        + ", first air=" + top + ", top block=" + level.getBlockState(top.below()));
    }

    private static boolean eligible(GameTestHelper test, EntityType<?> type, BlockPos pos) {
        return SpawnPlacements.isSpawnPositionOk(type, test.getLevel(), test.absolutePos(pos)) && rules(test, type, pos);
    }

    private static boolean rules(GameTestHelper test, EntityType<?> type, BlockPos pos) {
        return SpawnPlacements.checkSpawnRules(type, test.getLevel(), EntitySpawnReason.NATURAL,
                test.absolutePos(pos), RandomSource.create(0L));
    }

    private static String lightDetails(GameTestHelper test, BlockPos absolute) {
        var level = test.getLevel();
        return "pos=" + absolute + ", clock=" + level.getOverworldClockTime()
                + ", sky=" + level.getBrightness(LightLayer.SKY, absolute) + ", skyDarken=" + level.getSkyDarken()
                + ", local=" + level.getMaxLocalRawBrightness(absolute);
    }

    private static void applyWeather(GameTestHelper test, float amount) {
        test.getLevel().setRainLevel(amount);
        test.getLevel().setThunderLevel(amount);
        HunterLightFixture.refreshSkylight(test.getLevel());
    }

    private static EntityType<?> hunter(GameTestHelper test) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter"))
                .orElseThrow(() -> test.assertionException("Vampire Hunter is not registered"));
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", name))
                .orElseThrow(() -> test.assertionException("Fixture block is not registered: " + name));
    }
}
