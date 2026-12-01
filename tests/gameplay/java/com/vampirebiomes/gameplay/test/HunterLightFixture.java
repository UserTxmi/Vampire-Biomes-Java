package com.vampirebiomes.gameplay.test;

import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributeMap;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.ChunkPos;

final class HunterLightFixture {
    private HunterLightFixture() {
    }

    static void atMidnight(GameTestHelper test, Runnable assertions) {
        var level = test.getLevel();
        var clock = level.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
        long previous = level.getOverworldClockTime();
        try {
            // ClockTime setup changes the clock, not Level's cached skyDarken. Pin both
            // inputs for the sample: the Hunter reads the clock timeline directly.
            level.clockManager().setTotalTicks(clock, 18000);
            refreshSkylight(level);
            assertions.run();
        } finally {
            level.clockManager().setTotalTicks(clock, previous);
            refreshSkylight(level);
        }
    }

    static void afterBlockLight(GameTestHelper test, Runnable assertions, BlockPos... sources) {
        var level = test.getLevel();
        var engine = level.getChunkSource().getLightEngine();
        var lighting = CompletableFuture.allOf(Stream.of(sources).map(test::absolutePos)
                .map(ChunkPos::containing).distinct().map(chunk -> engine.waitForPendingTasks(chunk.x(), chunk.z()))
                .toArray(CompletableFuture<?>[]::new));
        // Only the block-light case places emitters. Wait without blocking the server thread or extending the test deadline.
        test.startSequence().thenWaitUntil(() -> test.assertTrue(lighting.isDone(), "fixture lighting still pending"))
                .thenExecute(() -> {
                    test.assertFalse(lighting.isCompletedExceptionally(), "fixture lighting task failed");
                    atMidnight(test, () -> {
                        // Midnight still leaves skylight in open columns. Isolate block light in
                        // the fixture measurements, without changing the Hunter's actual clock input.
                        var darkness = EnvironmentAttributeMap.builder()
                                .set(EnvironmentAttributes.SKY_LIGHT_LEVEL, 0.0F).build();
                        var previous = level.setEnvironmentAttributes(EnvironmentAttributeSystem.builder()
                                .addDefaultLayers(level).addConstantLayer(darkness).build());
                        try {
                            refreshSkylight(level);
                            assertions.run();
                        } finally {
                            level.setEnvironmentAttributes(previous);
                            refreshSkylight(level);
                        }
                    });
                }).thenSucceed();
    }

    static void refreshSkylight(ServerLevel level) {
        level.environmentAttributes().invalidateTickCache();
        level.updateSkyBrightness();
    }
}
