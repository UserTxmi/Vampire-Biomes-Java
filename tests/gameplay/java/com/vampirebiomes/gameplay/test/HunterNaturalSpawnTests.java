package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueOutput;

final class HunterNaturalSpawnTests {
    private static final BlockPos CENTER = new BlockPos(9, 3, 9);
    private static final int PATCH_RADIUS = 5;
    private static final int MAX_ATTEMPTS = 512;

    static void nativeCategoryAttempts(GameTestHelper test) {
        HunterLightFixture.atMidnight(test, () -> checkNativeCategoryAttempts(test));
        test.succeed();
    }

    private static void checkNativeCategoryAttempts(GameTestHelper test) {
        var level = test.getLevel();
        var center = test.absolutePos(CENTER);
        var hunterType = BuiltInRegistries.ENTITY_TYPE.getOptional(
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter"))
                .orElseThrow(() -> test.assertionException("Vampire Hunter is not registered"));
        for (var rel : BlockPos.betweenClosed(CENTER.offset(-PATCH_RADIUS, 0, -PATCH_RADIUS),
                CENTER.offset(PATCH_RADIUS, 0, PATCH_RADIUS))) {
            var pos = test.absolutePos(rel);
            test.setBlock(rel.below(), Blocks.GRASS_BLOCK);
            for (int i = 0; i < 3; i++) {
                test.setBlock(rel.above(i), Blocks.AIR);
            }
            test.assertTrue(level.getBiome(pos).is(Biomes.DESERT), "expected default flat GameTest desert at " + pos);
            test.assertValueEqual(level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, pos), pos,
                    "open grass surface at " + pos);
            test.assertTrue(level.getMaxLocalRawBrightness(pos) <= 5, "expected dark grass at " + pos);
            test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(pos)),
                    "spawn patch chunk is not entity-ready at " + pos);
        }

        var player = test.makeMockServerPlayerInLevel();
        var spawned = new ArrayList<Mob>();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            // Keep the mock connection's real ServerPlayer in the fixture column but outside the 24-block exclusion.
            player.snapTo(center.getX() + 0.5, center.getY() + 32, center.getZ() + 0.5);
            test.assertTrue(level.getNearestPlayer(center.getX() + 0.5, center.getY(), center.getZ() + 0.5,
                    -1, false) == player, "fixture player must be visible to the natural spawner");
            test.assertTrue(player.distanceToSqr(center.getX() + 0.5, center.getY(), center.getZ() + 0.5)
                    > 24 * 24, "fixture player must be outside the native exclusion distance");
            var centerChunk = ChunkPos.containing(center);
            var chunk = level.getChunk(centerChunk.x(), centerChunk.z());
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                // Keep native weighted selection, position checks, construction, finalization and insertion.
                // Limit only the eligible fixture area; never select or filter by entity type here.
                NaturalSpawner.spawnCategoryForPosition(MobCategory.MONSTER, level, chunk, center,
                        (type, world, pos, source) -> pos.getY() == center.getY()
                                && Math.abs(pos.getX() - center.getX()) <= PATCH_RADIUS
                                && Math.abs(pos.getZ() - center.getZ()) <= PATCH_RADIUS
                                && world.getNearestPlayer(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                                        -1, false) == player,
                        (mob, source) -> spawned.add(mob));
                for (var mob : spawned) {
                    if (mob.getType() == hunterType) {
                        assertFreshHunter(test, mob);
                        return;
                    }
                }
                spawned.forEach(HunterNaturalSpawnTests::discardSpawn);
                spawned.clear();
            }
            test.fail("No Hunter selected by " + MAX_ATTEMPTS + " native Monster category attempts on dark desert grass");
        } finally {
            spawned.forEach(HunterNaturalSpawnTests::discardSpawn);
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static void assertFreshHunter(GameTestHelper test, Mob hunter) {
        var level = test.getLevel();
        var pos = hunter.blockPosition();
        test.assertTrue(level.getEntitiesOfClass(Mob.class, hunter.getBoundingBox().inflate(1), mob -> mob == hunter)
                .size() == 1, "native NaturalSpawner must insert the Hunter into the level");
        // NaturalSpawner returns world coordinates. Read the support in that same coordinate space.
        test.assertTrue(test.getBounds().contains(pos.getX() + 0.5, pos.getY() - 0.5, pos.getZ() + 0.5),
                "native Hunter support must be inside the fixture at " + pos.below());
        var support = level.getBlockState(pos.below());
        test.assertTrue(support.is(Blocks.GRASS_BLOCK), "expected Grass Block at " + pos.below() + ", got " + support);
        test.assertValueEqual(level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, pos), pos, "Hunter surface origin");
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        hunter.saveWithoutId(saved);
        var tag = saved.buildResult();
        test.assertTrue(tag.getBooleanOr("natural_surface_origin", false), "native spawn must save surface origin");
        String pair = tag.getIntOr("variant", -1) + "/" + tag.getStringOr("combat_role", "<absent>");
        var weapon = switch (pair) {
            case "1/melee" -> Items.IRON_SWORD;
            case "0/ranged", "2/ranged" -> Items.CROSSBOW;
            default -> throw test.assertionException("native spawn produced invalid Hunter skin/role pair " + pair);
        };
        test.assertTrue(ItemStack.matches(hunter.getMainHandItem(), new ItemStack(weapon)), "fresh Hunter gear for " + pair);
        test.assertTrue(hunter.getOffhandItem().isEmpty(), "fresh Hunter offhand for " + pair);
    }

    private static void discardSpawn(Mob mob) {
        var passengers = new ArrayList<Entity>();
        mob.getIndirectPassengers().forEach(passengers::add);
        passengers.forEach(Entity::discard);
        mob.discard();
    }
}
