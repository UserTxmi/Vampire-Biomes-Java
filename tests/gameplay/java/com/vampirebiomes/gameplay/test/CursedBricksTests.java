package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class CursedBricksTests implements ModInitializer {
    private static final Identifier BRICKS = Identifier.fromNamespaceAndPath("bg_vampirebiome", "cursed_bricks");
    private static final BlockPos SUPPORT = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_cursed_bricks_placement"),
                CursedBricksTests::placement);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_cursed_bricks_drop"),
                test -> mining(test, false));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_cursed_bricks_drop_controls"),
                test -> mining(test, true));
    }

    private static void placement(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException(BRICKS + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException(BRICKS + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                "Cursed Bricks must have a matching native BlockItem");
        // BP/blocks/vb/cursed_bricks.json declares no states or placement traits.
        test.assertTrue(block.getStateDefinition().getProperties().isEmpty(), "Cursed Bricks must have no state properties");
        test.assertValueEqual(block.getExplosionResistance(), 6.63F, "Cursed Bricks explosion resistance");

        test.setBlock(SUPPORT, Blocks.STONE);
        var target = SUPPORT.above();
        test.assertBlockPresent(Blocks.AIR, target);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertValueEqual(player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL, "placement mode");
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(SUPPORT.north(2))));
            var held = new ItemStack(item, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var support = test.absolutePos(SUPPORT);
            var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5), Direction.UP, support, false);
            test.assertTrue(player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit)
                    .consumesAction(), "Survival use places Cursed Bricks");
            test.assertBlockState(target, block.defaultBlockState());
            test.assertBlockPresent(Blocks.STONE, SUPPORT);
            test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(item)),
                    "Survival placement consumes exactly one Cursed Bricks item");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mining(GameTestHelper test, boolean controls) {
        var block = BuiltInRegistries.BLOCK.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException(BRICKS + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException(BRICKS + " item not registered"));
        test.assertValueEqual(block.asItem(), item, "Cursed Bricks self-drop identity");
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var pos = test.absolutePos(SUPPORT);
        var area = new AABB(pos).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var chunk = ChunkPos.containing(pos);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "mining chunk not ready: " + chunk);
        boolean originalDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var stand = SUPPORT.north(3);
            test.setBlock(stand.below(), Blocks.STONE);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.setOnGround(true);
            // main.js:12329 selects SELF_ON_PICKAXE; 8305–8327 checks Survival, tile drops,
            // and Silk Touch on the pre-break tool. No expectation about Bedrock's native fallback.
            if (controls) {
                preserveHandMining(test, player, block, area);
                mine(test, player, block, area, new ItemStack(Items.IRON_AXE), 0, "Survival iron axe");
                var silk = new ItemStack(Items.IRON_PICKAXE);
                silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.SILK_TOUCH), 1);
                mine(test, player, block, area, silk, 0, "Survival Silk Touch pickaxe");
                player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                mine(test, player, block, area, new ItemStack(Items.IRON_PICKAXE), 0, "Creative iron pickaxe");
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                rules.set(GameRules.BLOCK_DROPS, false, server);
                mine(test, player, block, area, new ItemStack(Items.IRON_PICKAXE), 0, "Survival with block drops disabled");
            } else {
                for (var pickaxe : List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
                        Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE, Items.GOLDEN_PICKAXE)) {
                    var tool = new ItemStack(pickaxe);
                    if (pickaxe == Items.WOODEN_PICKAXE) tool.setDamageValue(tool.getMaxDamage() - 1);
                    mine(test, player, block, area, tool, 1, "Survival " + pickaxe);
                    if (pickaxe == Items.WOODEN_PICKAXE) {
                        test.assertTrue(player.getMainHandItem().isEmpty(), "worn pickaxe must break during mining");
                    }
                }
            }
        } finally {
            rules.set(GameRules.BLOCK_DROPS, originalDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void preserveHandMining(GameTestHelper test, ServerPlayer player, Block block, AABB area) {
        var level = test.getLevel();
        var pos = test.absolutePos(SUPPORT);
        test.setBlock(SUPPORT, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        float progress = level.getBlockState(pos).getDestroyProgress(player, level, pos);
        int minedBefore = player.getStats().getValue(Stats.BLOCK_MINED, block);
        float exhaustionBefore = foodExhaustion(player);

        // Keep the original native break and drop assertion, then compare its measured side effects.
        mine(test, player, block, area, ItemStack.EMPTY, 0, "Survival empty hand");
        int minedAfter = player.getStats().getValue(Stats.BLOCK_MINED, block);
        float exhaustionAfter = foodExhaustion(player);
        // Before the scripted drop change, hardness 1.9 and the incorrect-tool divisor of 100
        // yielded 1 / 1.9 / 100 progress per tick. Hand breaks skipped vanilla playerDestroy.
        float baselineProgress = 1.0F / 1.9F / 100.0F;
        test.assertTrue(progress == baselineProgress && minedAfter == minedBefore && exhaustionAfter == exhaustionBefore,
                "Survival hand mining must preserve vanilla progress " + baselineProgress + ", mined stat and food exhaustion; got progress "
                        + progress + ", mined stat " + minedBefore + " -> " + minedAfter
                        + ", food exhaustion " + exhaustionBefore + " -> " + exhaustionAfter);
    }

    private static float foodExhaustion(ServerPlayer player) {
        // FoodData exposes exhaustion through its native save API, not a getter.
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
        player.getFoodData().addAdditionalSaveData(output);
        return output.buildResult().getFloat("foodExhaustionLevel").orElseThrow();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, Block block, AABB area,
                             ItemStack tool, int expected, String label) {
        var level = test.getLevel();
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
        test.setBlock(SUPPORT, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        try {
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(SUPPORT)), label + ": player break must succeed");
            test.assertBlockPresent(Blocks.AIR, SUPPORT);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area, entity -> entity.getItem().is(block.asItem()));
            test.assertValueEqual(drops.size(), expected, label + ": Cursed Bricks drop entities");
            if (expected != 0) test.assertValueEqual(drops.getFirst().getItem().getCount(), expected,
                    label + ": Cursed Bricks item count");
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }
}
