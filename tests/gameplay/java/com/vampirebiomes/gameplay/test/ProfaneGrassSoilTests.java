package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ProfaneGrassSoilTests {
    private static final String SOIL = "profane_grass";
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private ProfaneGrassSoilTests() {
    }

    static void properties(GameTestHelper test) {
        properties(test, SOIL);
    }

    static void deadProperties(GameTestHelper test) {
        properties(test, "dead_grass");
    }

    static void plasmaticProperties(GameTestHelper test) {
        properties(test, "plasmatic_grass");
    }

    private static void properties(GameTestHelper test, String name) {
        var soil = block(test, name);
        var item = BuiltInRegistries.ITEM.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(name + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == soil && soil.asItem() == item,
                name + " block/item mapping");
        if (!(soil.getStateDefinition().getProperty("placed") instanceof BooleanProperty placed)) {
            throw test.assertionException(name + " missing boolean placed state");
        }
        test.assertFalse(soil.defaultBlockState().getValue(placed), "natural soil is not player-placed");
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            test.setBlock(POS.below(), Blocks.STONE);
            var held = new ItemStack(item, 2);
            place(test, player, held, POS.below());
            test.assertBlockPresent(soil, POS);
            test.assertValueEqual(held.getCount(), 1, "Survival placement consumes one soil block");
            var state = test.getBlockState(POS);
            test.assertTrue(state.getValue(placed), "the source ambience placement hook marks player-placed soil");
            test.assertValueEqual(state.getLightDampening(), 4, "soil light dampening");
            test.assertValueEqual(soil.getExplosionResistance(), 0.65F, "soil blast resistance");
            test.assertValueEqual(state.getCollisionShape(level, absolute).bounds(), new AABB(0, 0, 0, 1, 1, 1),
                    "soil collision is a full cube");
            test.assertBlockTag(BlockTags.MINEABLE_WITH_SHOVEL, POS);
            player.setOnGround(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            assertMiningProgress(test, state.getDestroyProgress(player, level, absolute), 1 / 13F, "bare hand");
            for (var tool : List.of(Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
                    Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL, Items.GOLDEN_SHOVEL)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                assertMiningProgress(test, state.getDestroyProgress(player, level, absolute),
                        tool == Items.STONE_SHOVEL ? 1 / 3F : 1 / 4F, tool.toString());
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void plants(GameTestHelper test) {
        var soil = block(test, SOIL);
        test.setBlock(POS, soil);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            // These three registered plants explicitly list profane_grass in their source placement filters.
            for (var name : List.of("profane_short_grass", "profane_long_grass", "profane_sapling")) {
                var plant = block(test, name);
                test.setBlock(POS.above(), Blocks.AIR);
                var held = new ItemStack(plant, 2);
                place(test, player, held, POS);
                test.assertBlockPresent(plant, POS.above());
                test.assertBlockPresent(soil, POS);
                test.assertValueEqual(held.getCount(), 1, name + " placement consumes one plant");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void loot(GameTestHelper test) {
        var soil = block(test, SOIL);
        var dirt = block(test, "profane_dirt").asItem();
        var level = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        test.setBlock(POS, soil);
        var state = test.getBlockState(POS);
        for (var tool : List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_SHOVEL), new ItemStack(Items.IRON_PICKAXE))) {
            var drops = Block.getDrops(state, level, test.absolutePos(POS), null, player, tool);
            test.assertValueEqual(drops.size(), 1, "ordinary soil loot entries for " + tool);
            test.assertTrue(drops.getFirst().is(dirt) && drops.getFirst().getCount() == 1,
                    "expected exactly one Profane Dirt for " + tool + ", got " + drops);
        }
        test.succeed();
    }

    static void cover(GameTestHelper test) {
        var soil = block(test, SOIL);
        var dirt = block(test, "profane_dirt");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        // Four separated columns avoid a placement dispatch to any other column's lower block.
        var positions = List.of(POS.west(3), POS.west(), POS.east(), POS.east(3));
        var covers = List.of(dirt, soil, Blocks.STONE, Blocks.DIRT);
        var original = soil.defaultBlockState();
        try {
            prepare(test, player);
            for (int i = 0; i < positions.size(); i++) {
                var lower = positions.get(i);
                var cover = covers.get(i);
                test.setBlock(lower, original);
                player.setPos(Vec3.atBottomCenterOf(test.absolutePos(lower.north(2))));
                var held = new ItemStack(cover, 2);
                // Job 22: afterEvents.playerPlaceBlock calls blockUpdated for the placed cover.
                place(test, player, held, lower);
                test.assertBlockPresent(cover, lower.above());
                test.assertValueEqual(held.getCount(), 1, "cover placement consumes one " + cover);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        // blockUpdated dispatches to neighboring cells one tick later; validateBlock7 checks the cover tags.
        test.succeedWhen(() -> {
            for (int i = 0; i < positions.size(); i++) {
                var lower = positions.get(i);
                test.assertBlockState(lower, i < 2 ? dirt.defaultBlockState() : original);
                test.assertBlockPresent(covers.get(i), lower.above());
            }
        });
    }

    static void hoe(GameTestHelper test) {
        var soil = block(test, SOIL);
        var dirt = block(test, "profane_dirt");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            test.setBlock(POS, soil);
            test.setBlock(POS.above(), Blocks.STONE);
            rejectTill(test, player, ItemStack.EMPTY, soil, "empty hand on tagged soil");
            // A pickaxe has no competing source interaction here (a shovel may have its own).
            rejectTill(test, player, new ItemStack(Items.IRON_PICKAXE), soil, "non-hoe on tagged soil");
            test.setBlock(POS, dirt);
            rejectTill(test, player, new ItemStack(Items.IRON_HOE), dirt, "hoe on untagged Profane Dirt");

            // The script checks only the block and tool tags: no top-face or air-above condition.
            for (var tool : List.of(Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE,
                    Items.DIAMOND_HOE, Items.NETHERITE_HOE, Items.GOLDEN_HOE)) {
                test.setBlock(POS, soil);
                var hoe = new ItemStack(tool);
                use(test, player, hoe, POS, Direction.WEST);
                test.assertBlockPresent(Blocks.FARMLAND, POS);
                test.assertBlockPresent(Blocks.STONE, POS.above());
                test.assertTrue(hoe.is(tool), "tilling keeps the hoe in hand");
                test.assertValueEqual(hoe.getCount(), 1, "tilling does not consume a fresh hoe");
                test.assertValueEqual(hoe.getDamageValue(), 1, "tilling damages " + tool + " once");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void deadLoot(GameTestHelper test) {
        soilLoot(test, "dead_grass", "dead_dirt");
    }

    static void plasmaticLoot(GameTestHelper test) {
        soilLoot(test, "plasmatic_grass", "profane_dirt");
    }

    private static void soilLoot(GameTestHelper test, String name, String drop) {
        var soil = block(test, name);
        var dirt = block(test, drop).asItem();
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var area = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var chunk = ChunkPos.containing(absolute);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "Mining chunk not ready: " + chunk);
        test.assertTrue(level.getGameRules().get(GameRules.BLOCK_DROPS), name + " test needs block drops enabled");
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            for (var tool : List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_SHOVEL), new ItemStack(Items.IRON_PICKAXE))) {
                test.setBlock(POS, soil);
                player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                test.assertTrue(player.gameMode.destroyBlock(absolute), name + " did not break with " + tool);
                test.assertBlockPresent(Blocks.AIR, POS);
                var drops = level.getEntitiesOfClass(ItemEntity.class, area);
                test.assertValueEqual(drops.size(), 1, name + " drop entities for " + tool);
                test.assertItemEntityCountIs(dirt, POS, 1, 1);
                drops.forEach(ItemEntity::discard);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void deadTools(GameTestHelper test) {
        var soil = block(test, "dead_grass");
        var path = block(test, "vampire_path");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            test.setBlock(POS, soil);
            test.setBlock(POS.above(), Blocks.STONE);
            rejectTill(test, player, new ItemStack(Items.IRON_PICKAXE), soil, "non-shovel and non-hoe");
            for (var tool : List.of(Items.STONE_SHOVEL, Items.IRON_HOE)) {
                test.setBlock(POS, soil);
                var held = new ItemStack(tool);
                test.assertTrue(use(test, player, held, POS, Direction.WEST), "Dead Grass did not respond to " + tool);
                test.assertBlockPresent(tool == Items.STONE_SHOVEL ? path : Blocks.FARMLAND, POS);
                test.assertBlockPresent(Blocks.STONE, POS.above());
                var after = player.getMainHandItem();
                test.assertTrue(after.is(tool), "interaction replaced " + tool);
                test.assertValueEqual(after.getCount(), 1, "interaction consumed " + tool);
                test.assertValueEqual(after.getDamageValue(), 1, "interaction must damage " + tool + " once");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void plasmaticTools(GameTestHelper test) {
        var soil = block(test, "plasmatic_grass");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            test.setBlock(POS, soil);
            test.setBlock(POS.above(), Blocks.STONE);
            // Bedrock's path script does not include Plasmatic Grass. Use its side face so the check
            // is not satisfied merely by vanilla's separate air-above rule for shovel flattening.
            rejectTill(test, player, new ItemStack(Items.STONE_SHOVEL), soil, "shovel on Plasmatic Grass");
            var hoe = new ItemStack(Items.IRON_HOE);
            test.assertTrue(use(test, player, hoe, POS, Direction.WEST), "hoe did not till Plasmatic Grass");
            test.assertBlockPresent(Blocks.FARMLAND, POS);
            test.assertBlockPresent(Blocks.STONE, POS.above());
            var after = player.getMainHandItem();
            test.assertTrue(after.is(Items.IRON_HOE), "tilling replaced the hoe");
            test.assertValueEqual(after.getCount(), 1, "tilling consumed the hoe");
            test.assertValueEqual(after.getDamageValue(), 1, "tilling costs one durability");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void deadCover(GameTestHelper test) {
        soilCover(test, "dead_grass", "dead_dirt");
    }

    static void plasmaticCover(GameTestHelper test) {
        soilCover(test, "plasmatic_grass", "profane_dirt");
    }

    private static void soilCover(GameTestHelper test, String name, String replacement) {
        var soil = block(test, name);
        var dirt = block(test, replacement);
        var original = soil.defaultBlockState();
        if (!(soil.getStateDefinition().getProperty("placed") instanceof BooleanProperty placed)) {
            throw test.assertionException(name + " missing boolean placed state");
        }
        var positions = List.of(POS.west(3), POS.west(), POS.east(), POS.east(3));
        var covers = List.of(dirt, soil, dirt, Blocks.DIRT);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            for (int i = 0; i < positions.size(); i++) {
                var lower = positions.get(i);
                test.setBlock(lower.below(), Blocks.STONE);
                test.setBlock(lower, original);
                test.setBlock(lower.above(), Blocks.AIR);
                player.setPos(Vec3.atBottomCenterOf(test.absolutePos(lower.north(2))));
                if (i == 0) {
                    test.setBlock(lower, Blocks.AIR);
                    place(test, player, new ItemStack(soil), lower.below());
                    test.assertBlockState(lower, original.setValue(placed, true));
                }
                if (i == 2) {
                    // Template-style writes do not dispatch the Bedrock player-place event.
                    test.setBlock(lower.above(), covers.get(i));
                } else {
                    var held = new ItemStack(covers.get(i), 2);
                    place(test, player, held, lower);
                    test.assertValueEqual(held.getCount(), 1, "cover placement consumes one item");
                }
                test.assertBlockPresent(covers.get(i), lower.above());
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        // Check after the scheduled cover update, including the columns that must stay unchanged.
        test.runAtTickTime(5, () -> {
            for (int i = 0; i < positions.size(); i++) {
                var lower = positions.get(i);
                test.assertBlockState(lower, i < 2 ? dirt.defaultBlockState() : original);
                test.assertBlockPresent(covers.get(i), lower.above());
            }
            test.succeed();
        });
    }

    private static void rejectTill(GameTestHelper test, ServerPlayer player, ItemStack held, Block original,
                                   String reason) {
        var state = test.getBlockState(POS);
        int count = held.getCount();
        int damage = held.getDamageValue();
        test.assertFalse(use(test, player, held, POS, Direction.WEST), reason + " consumed the interaction");
        test.assertBlockState(POS, state);
        test.assertBlockPresent(original, POS);
        test.assertBlockPresent(Blocks.STONE, POS.above());
        test.assertValueEqual(held.getCount(), count, reason + " changed stack count");
        test.assertValueEqual(held.getDamageValue(), damage, reason + " changed durability");
    }

    private static void assertMiningProgress(GameTestHelper test, float value, float expected, String tool) {
        test.assertTrue(Math.abs(value - expected) < 0.00001F,
                "soil digging speed for " + tool + ": expected " + expected + ", got " + value);
    }

    private static void prepare(GameTestHelper test, ServerPlayer player) {
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
    }

    private static void place(GameTestHelper test, ServerPlayer player, ItemStack held, BlockPos support) {
        test.assertTrue(use(test, player, held, support, Direction.UP),
                "placement failed for " + held + " on " + support);
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, ItemStack held, BlockPos target,
                               Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, held);
        var absolute = test.absolutePos(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), held, hand, hit).consumesAction();
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(id(name) + " block not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
