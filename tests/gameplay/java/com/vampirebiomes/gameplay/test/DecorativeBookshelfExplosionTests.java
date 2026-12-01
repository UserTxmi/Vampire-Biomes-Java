package com.vampirebiomes.gameplay.test;

import java.util.List;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class DecorativeBookshelfExplosionTests implements ModInitializer {
    private static final BlockPos TARGET = new BlockPos(8, 3, 8);
    private static final long BELOW = 15576515835805L;
    private static final long ABOVE = 11560316635593L;
    private static final long MIXED = 11L;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_explosion_aged"),
                test -> singleShelf(test, "aged_bookshelf"));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_explosion_old"),
                test -> singleShelf(test, "old_bookshelf"));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bookshelf_explosion_controls"),
                DecorativeBookshelfExplosionTests::controls);
    }

    private static void singleShelf(GameTestHelper test, String name) {
        var shelf = shelf(test, name);
        var rules = test.getLevel().getGameRules();
        var server = test.getLevel().getServer();
        var originalDrops = rules.get(GameRules.BLOCK_DROPS);
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            assertDrop(test, List.of(shelf), ABOVE, 0, "roll just above 0.2");
            rules.set(GameRules.BLOCK_DROPS, false, server);
            assertDrop(test, List.of(shelf), BELOW, 0, "passing roll with block drops disabled");
            rules.set(GameRules.BLOCK_DROPS, true, server);
            assertDrop(test, List.of(shelf), BELOW, 3, "roll just below 0.2");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, originalDrops, server);
        }
        test.succeed();
    }

    private static void controls(GameTestHelper test) {
        var rules = test.getLevel().getGameRules();
        var server = test.getLevel().getServer();
        var originalDrops = rules.get(GameRules.BLOCK_DROPS);
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            assertDrop(test, List.of(Blocks.BOOKSHELF), ABOVE, 3, "vanilla Bookshelf unaffected by a failing custom roll");
            assertDrop(test, List.of(shelf(test, "aged_bookshelf"), shelf(test, "old_bookshelf")), MIXED, 3,
                    "one explosion, first shelf roll fails and second passes");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, originalDrops, server);
        }
        test.succeed();
    }

    private static void assertDrop(GameTestHelper test, List<Block> shelves, long seed, int count, String label) {
        var level = test.getLevel();
        var origin = test.absolutePos(TARGET);
        var area = new AABB(origin).inflate(2);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query stays inside the fixture");
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
        for (int i = 0; i < shelves.size(); i++) test.setBlock(TARGET.east(i), shelves.get(i));
        var targets = shelves.size() == 1 ? Set.of(origin) : Set.of(origin, test.absolutePos(TARGET.east()));
        // Keep the native ray pass, destruction and drop pipeline; isolate the fixture from other blocks and entities.
        var calculator = new ExplosionDamageCalculator() {
            @Override
            public boolean shouldBlockExplode(Explosion explosion, BlockGetter world, BlockPos pos, BlockState state,
                                              float power) {
                return targets.contains(pos);
            }

            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                return false;
            }

            @Override
            public float getKnockbackMultiplier(Entity entity) {
                return 0;
            }
        };
        // Java 26.3 draws one float per boundary ray, then shuffles the target list.
        // Replay that prefix so these seeds exercise both sides of the exact double threshold.
        var preview = RandomSource.create(seed);
        for (int i = 0; i < 16 * 16 * 16 - 14 * 14 * 14; i++) preview.nextFloat();
        if (targets.size() == 2) preview.nextInt(2);
        var first = preview.nextDouble();
        if (seed == MIXED) {
            test.assertTrue(first >= 0.2 && preview.nextDouble() < 0.2, "mixed seed must straddle the gate");
        } else {
            test.assertTrue(Math.abs(first - 0.2) < 1e-12 && (first < 0.2) == (seed == BELOW),
                    "seed must land on the intended side of the 0.2 boundary");
        }
        level.getRandom().setSeed(seed);
        try {
            var blast = new ServerExplosion(level, null, null, calculator, Vec3.atCenterOf(origin), 8F, false,
                    Explosion.BlockInteraction.DESTROY);
            test.assertValueEqual(blast.explode(), shelves.size(), label + ": blocks selected by native explosion");
            for (int i = 0; i < shelves.size(); i++) test.assertBlockPresent(Blocks.AIR, TARGET.east(i));
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), count == 0 ? 0 : 1, label + ": item entities");
            if (count != 0) {
                test.assertTrue(ItemStack.matches(drops.getFirst().getItem(), new ItemStack(Items.BOOK, count)),
                        label + ": exactly three Books");
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }

    private static Block shelf(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " not registered"));
    }
}
