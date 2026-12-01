package com.vampirebiomes.gameplay.test;

import static com.vampirebiomes.gameplay.test.TallGrassShearsTests.LOWER;
import static com.vampirebiomes.gameplay.test.TallGrassShearsTests.UPPER;
import static com.vampirebiomes.gameplay.test.TallGrassShearsTests.mine;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class TallGrassSeedTests {
    private static final long BOTH_PASS = 7882L;
    private static final long FIRST_FAILS = 7813L;
    private static final long SECOND_FAILS = 37772L;

    private TallGrassSeedTests() {
    }

    static void deadTallGrass(GameTestHelper test) {
        drops(test, "dead_tall_grass");
    }

    static void profaneTallGrass(GameTestHelper test) {
        drops(test, "profane_tall_grass");
    }

    private static void drops(GameTestHelper test, String name) {
        assertRolls(test, BOTH_PASS, true, true);
        assertRolls(test, FIRST_FAILS, false, true);
        assertRolls(test, SECOND_FAILS, true, false);
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var grass = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException("Missing tall grass " + id));
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var initialDrops = rules.get(GameRules.BLOCK_DROPS);
        var area = new AABB(test.absolutePos(LOWER)).minmax(new AABB(test.absolutePos(UPPER))).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(LOWER.west(2))));
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            rules.set(GameRules.BLOCK_DROPS, true, server);
            mine(test, player, grass, area, LOWER, ItemStack.EMPTY, BOTH_PASS, false, true, "seed only, bare hand");
            mine(test, player, grass, area, UPPER, new ItemStack(Items.SHEARS), BOTH_PASS, true, true, "seed and shears pools");
            mine(test, player, grass, area, LOWER, ItemStack.EMPTY, FIRST_FAILS, false, false, "selection condition fails");
            mine(test, player, grass, area, UPPER, new ItemStack(Items.SHEARS), SECOND_FAILS, true, false, "resolution condition fails");

            var silk = new ItemStack(Items.SHEARS);
            silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SILK_TOUCH), 1);
            mine(test, player, grass, area, LOWER, silk, BOTH_PASS, false, false, "Silk Touch blocks both pools");
            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            mine(test, player, grass, area, UPPER, new ItemStack(Items.SHEARS), BOTH_PASS, false, false, "Creative blocks both pools");
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            rules.set(GameRules.BLOCK_DROPS, false, server);
            mine(test, player, grass, area, LOWER, new ItemStack(Items.SHEARS), BOTH_PASS, false, false, "gamerule blocks both pools");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, initialDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertRolls(GameTestHelper test, long seed, boolean first, boolean second) {
        var random = RandomSource.create(seed);
        test.assertValueEqual(random.nextDouble() < 0.15, first, "selection roll at seed " + seed);
        test.assertValueEqual(random.nextDouble() < 0.15, second, "resolution roll at seed " + seed);
    }
}
