package com.vampirebiomes.gameplay.test;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

final class HunterBiomeSpawnTests {
    // Job-167 resolves the source tag filter against Bedrock biome definitions at
    // revision 15701fa9c13923f12662984c32c124327e40e3d3. These are IDs, not tag names.
    private static final Set<String> BEDROCK_ACCEPTED = Set.of(
            "bamboo_jungle", "bamboo_jungle_hills", "beach", "birch_forest", "birch_forest_hills",
            "birch_forest_hills_mutated", "birch_forest_mutated", "cherry_grove", "cold_beach", "cold_ocean",
            "cold_taiga", "cold_taiga_hills", "cold_taiga_mutated", "dappled_forest", "deep_cold_ocean",
            "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean", "deep_warm_ocean", "desert", "desert_hills",
            "desert_mutated", "dripstone_caves", "extreme_hills", "extreme_hills_edge", "extreme_hills_mutated",
            "extreme_hills_plus_trees", "extreme_hills_plus_trees_mutated", "flower_forest", "forest",
            "forest_hills", "frozen_ocean", "frozen_peaks", "grove", "ice_plains_spikes", "jagged_peaks",
            "jungle", "jungle_edge", "jungle_edge_mutated", "jungle_hills", "jungle_mutated", "lukewarm_ocean",
            "lush_caves", "mangrove_swamp", "meadow", "mega_taiga", "mega_taiga_hills", "mesa", "mesa_bryce",
            "mesa_plateau", "mesa_plateau_mutated", "mesa_plateau_stone", "mesa_plateau_stone_mutated", "ocean",
            "pale_garden", "plains", "redwood_taiga_hills_mutated", "redwood_taiga_mutated", "roofed_forest",
            "roofed_forest_mutated", "savanna", "savanna_mutated", "savanna_plateau", "savanna_plateau_mutated",
            "snowy_slopes", "stone_beach", "stony_peaks", "sulfur_caves", "sunflower_plains", "swampland",
            "swampland_mutated", "taiga", "taiga_hills", "taiga_mutated", "warm_ocean");
    private static final Set<String> BEDROCK_REJECTED = Set.of(
            "basalt_deltas", "crimson_forest", "deep_dark", "frozen_river", "hell", "ice_mountains", "ice_plains",
            "legacy_frozen_ocean", "mushroom_island", "mushroom_island_shore", "river", "soulsand_valley",
            "the_end", "warped_forest");
    private static final Set<String> EXACT_IDS = Set.of(
            "bamboo_jungle", "beach", "birch_forest", "cherry_grove", "cold_ocean", "dappled_forest",
            "deep_cold_ocean", "deep_frozen_ocean", "deep_lukewarm_ocean", "deep_ocean", "desert",
            "dripstone_caves", "flower_forest", "forest", "frozen_ocean", "frozen_peaks", "grove", "jagged_peaks",
            "jungle", "lukewarm_ocean", "lush_caves", "mangrove_swamp", "meadow", "ocean", "pale_garden",
            "plains", "savanna", "savanna_plateau", "snowy_slopes", "stony_peaks", "sulfur_caves",
            "sunflower_plains", "taiga", "warm_ocean");
    private static final Set<String> EXACT_REJECTED_IDS = Set.of(
            "basalt_deltas", "crimson_forest", "deep_dark", "frozen_river", "river", "the_end", "warped_forest");

    static void spawnLists(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter");
        var hunter = BuiltInRegistries.ENTITY_TYPE.getOptional(id)
                .orElseThrow(() -> test.assertionException("Vampire Hunter is not registered"));
        test.assertValueEqual(hunter.getCategory(), MobCategory.MONSTER, "Hunter entity category");

        var biomes = test.getLevel().registryAccess().lookupOrThrow(Registries.BIOME);
        var javaIds = new HashSet<String>();
        for (var biome : biomes.keySet()) {
            if (biome.getNamespace().equals("minecraft")) {
                javaIds.add(biome.getPath());
            }
        }
        var accepted = new HashSet<>(BEDROCK_ACCEPTED);
        accepted.retainAll(javaIds);
        var rejected = new HashSet<>(BEDROCK_REJECTED);
        rejected.retainAll(javaIds);
        test.assertValueEqual(accepted, EXACT_IDS, "Java 26.3 exact accepted biome ID intersection");
        test.assertValueEqual(rejected, EXACT_REJECTED_IDS, "Java 26.3 exact rejected biome ID intersection");
        for (var negative : Set.of("dark_forest", "old_growth_birch_forest")) {
            test.assertTrue(biomes.keySet().contains(Identifier.withDefaultNamespace(negative)),
                    "Expected near-negative Java biome to exist: " + negative);
        }

        var observed = new HashSet<String>();
        for (var entry : biomes.entrySet()) {
            var biome = entry.getKey().identifier();
            var spawns = entry.getValue().getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS,
                    MobSpawnSettings.EMPTY);
            for (var category : MobCategory.values()) {
                var entries = spawns.getMobsToSpawn(category).unwrap().stream()
                        .filter(spawn -> spawn.value().type() == hunter).toList();
                if (entries.isEmpty()) {
                    continue;
                }
                test.assertValueEqual(category, MobCategory.MONSTER, "Hunter spawn category in " + biome);
                test.assertTrue(biome.getNamespace().equals("minecraft") && EXACT_IDS.contains(biome.getPath()),
                        "Unexpected Hunter spawn biome: " + biome);
                test.assertValueEqual(entries.size(), 1, "Hunter spawn entry count in " + biome);
                var spawn = entries.getFirst();
                test.assertValueEqual(spawn.weight(), 10, "Hunter spawn weight in " + biome);
                test.assertValueEqual(spawn.value().count().minInclusive(), 2, "Hunter minimum herd in " + biome);
                test.assertValueEqual(spawn.value().count().maxInclusive(), 5, "Hunter maximum herd in " + biome);
                observed.add(biome.getPath());
            }
        }
        test.assertValueEqual(observed, EXACT_IDS, "Hunter biome spawn-list IDs");
        test.succeed();
    }
}
