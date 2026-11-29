package com.vampirebiomes.gameplay.test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ProfaneGroundGameTests implements ModInitializer {
    private static final List<String> BLOCKS = List.of("profane_dirt", "profane_dirt_bones");

    @Override
    public void onInitialize() {
        register("profane_ground_interactions", ProfaneGroundGameTests::interactions);
        register("profane_ground_names", ProfaneGroundGameTests::names);
        register("dead_dirt_interactions", ProfaneGroundGameTests::deadDirt);
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static void interactions(GameTestHelper test) {
        var bounds = test.getBounds();
        // Pick the first chunk boundary with a one-block margin for the drop query on either side.
        var westInterior = BlockPos.containing(bounds.minX + 1, bounds.minY + 3, bounds.getCenter().z);
        int boundary = ChunkPos.containing(westInterior).getMaxBlockX() + 1;
        var sameChunk = new BlockPos(boundary - 1, westInterior.getY(), westInterior.getZ());
        var nextChunk = sameChunk.east();
        for (var abs : List.of(sameChunk, nextChunk)) {
            assertMiningAreaReady(test, abs);
        }
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.setPos(Vec3.atBottomCenterOf(sameChunk.above(2)));
            test.assertValueEqual(player.chunkPosition(), ChunkPos.containing(sameChunk), "same-chunk mining site");
            test.assertTrue(!player.chunkPosition().equals(ChunkPos.containing(nextChunk)), "cross-chunk mining site");
            for (var abs : List.of(sameChunk, nextChunk)) {
                interactionsAt(test, player, test.relativePos(abs));
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void interactionsAt(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        var level = test.getLevel();
        var abs = test.absolutePos(pos);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        for (var name : BLOCKS) {
            var block = block(test, name);
            var state = block.defaultBlockState();
            test.assertValueEqual(Block.stateById(Block.getId(state)), state, name + " synchronized state");
            test.assertValueEqual(state.getLightDampening(), 4, name + " light dampening");
            test.assertValueEqual(LightEngine.getLightDampeningInto(Blocks.AIR.defaultBlockState(), state,
                    Direction.DOWN, state.getLightDampening()), 4, name + " light entering from air");
            test.assertValueEqual(state.getMapColor(level, abs), MapColor.COLOR_GRAY, name + " nearest Java map color");
            test.assertValueEqual(block.getExplosionResistance(), 0.65F, name + " blast resistance");

            test.setBlock(pos.below(), Blocks.STONE);
            var held = new ItemStack(block, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(abs), Direction.UP, abs.below(), false);
            test.assertTrue(held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                    name + " could not be placed");
            test.assertBlockState(pos, state);
            test.assertBlockTag(BlockTags.MINEABLE_WITH_SHOVEL, pos);
            test.assertValueEqual(held.getCount(), 1, name + " placement item count");
            test.assertValueEqual(state.getCollisionShape(level, abs).bounds(), new AABB(0, 0, 0, 1, 1, 1),
                    name + " full-cube collision");

            player.setOnGround(true);
            for (var tool : List.of(Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
                    Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL, Items.GOLDEN_SHOVEL)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                float expected = tool == Items.STONE_SHOVEL ? 1 / 3F : 1 / 4F;
                test.assertTrue(Math.abs(state.getDestroyProgress(player, level, abs) - expected) < 0.00001F,
                        name + " digging speed for " + tool);
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            test.assertTrue(Math.abs(state.getDestroyProgress(player, level, abs) - 1 / 13F) < 0.00001F,
                    name + " digging speed by hand");
            mine(test, player, pos, block, ItemStack.EMPTY, 1);
            mine(test, player, pos, block, new ItemStack(Items.STONE_SHOVEL), 1);
            mine(test, player, pos, block, new ItemStack(Items.IRON_PICKAXE), 1);
            player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            mine(test, player, pos, block, ItemStack.EMPTY, 0);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }
    }

    private static void deadDirt(GameTestHelper test) {
        var dirt = block(test, "dead_dirt");
        var item = BuiltInRegistries.ITEM.getOptional(id("dead_dirt"))
                .orElseThrow(() -> test.assertionException("dead_dirt item not registered"));
        test.assertTrue(item instanceof BlockItem placed && placed.getBlock() == dirt && dirt.asItem() == item,
                "Dead Dirt block/item mapping");
        var level = test.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        var natural = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.withDefaultNamespace("natural_blocks"));
        var stack = new ItemStack(item, 2);
        test.assertTrue(natural.contains(new ItemStack(item)), "Dead Dirt missing from Natural Blocks");
        var key = "block.vampirebiomes_ground.dead_dirt";
        test.assertValueEqual(List.of(translationKey(dirt.getName()), translationKey(stack.getHoverName())),
                List.of(key, key), "Dead Dirt block and item name keys");
        for (var locale : Map.of("en_us", "Dead Dirt", "es_es", "Tierra muerta", "es_mx", "Tierra muerta",
                "pt_br", "Terra Morta").entrySet()) {
            var path = "/assets/vampirebiomes_ground/lang/" + locale.getKey() + ".json";
            try (var input = ProfaneGroundGameTests.class.getResourceAsStream(path)) {
                if (input == null) throw test.assertionException("Missing language resource " + path);
                var table = new HashMap<String, String>();
                Language.loadFromJson(input, table::put);
                test.assertValueEqual(table.get(key), locale.getValue(), "Dead Dirt name in " + locale.getKey());
            } catch (IOException e) {
                throw test.assertionException("Could not read " + path + ": " + e.getMessage());
            }
        }

        var pos = new BlockPos(8, 3, 8);
        var absolute = test.absolutePos(pos);
        assertMiningAreaReady(test, absolute);
        test.assertTrue(level.getGameRules().get(GameRules.BLOCK_DROPS), "Dead Dirt test needs block drops enabled");
        var state = dirt.defaultBlockState();
        var hand = InteractionHand.MAIN_HAND;
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(pos.west(2))));
            player.setOnGround(true);
            test.setBlock(pos.below(), Blocks.STONE);
            test.setBlock(pos, Blocks.AIR);
            player.setItemInHand(hand, stack);
            var placement = new BlockHitResult(Vec3.atBottomCenterOf(absolute), Direction.UP, absolute.below(), false);
            test.assertTrue(player.gameMode.useItemOn(player, level, stack, hand, placement).consumesAction(),
                    "Dead Dirt placement failed");
            test.assertBlockState(pos, state);
            test.assertValueEqual(player.getItemInHand(hand).getCount(), 1, "Dead Dirt placement consumes one item");
            test.assertBlockTag(BlockTags.MINEABLE_WITH_SHOVEL, pos);
            test.assertValueEqual(state.getCollisionShape(level, absolute).bounds(), new AABB(0, 0, 0, 1, 1, 1),
                    "Dead Dirt full-cube collision");
            test.assertValueEqual(state.getLightDampening(), 4, "Dead Dirt light dampening");
            test.assertValueEqual(dirt.getExplosionResistance(), 0.65F, "Dead Dirt explosion resistance");
            for (var tool : List.of(Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
                    Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL, Items.GOLDEN_SHOVEL)) {
                player.setItemInHand(hand, new ItemStack(tool));
                float expected = tool == Items.STONE_SHOVEL ? 1 / 3F : 1 / 4F;
                test.assertTrue(Math.abs(state.getDestroyProgress(player, level, absolute) - expected) < 0.00001F,
                        "Dead Dirt digging speed for " + tool);
            }
            player.setItemInHand(hand, ItemStack.EMPTY);
            test.assertTrue(Math.abs(state.getDestroyProgress(player, level, absolute) - 1 / 13F) < 0.00001F,
                    "Dead Dirt digging speed by hand");
            mine(test, player, pos, dirt, ItemStack.EMPTY, 1);
            mine(test, player, pos, dirt, new ItemStack(Items.STONE_SHOVEL), 1);

            test.setBlock(pos, state);
            var shovel = new ItemStack(Items.STONE_SHOVEL);
            player.setItemInHand(hand, shovel);
            var hit = new BlockHitResult(Vec3.atCenterOf(absolute).add(0, 0.5, 0), Direction.UP, absolute, false);
            test.assertTrue(player.gameMode.useItemOn(player, level, shovel, hand, hit).consumesAction(),
                    "Shovel did not convert Dead Dirt to Vampire Path");
            test.assertBlockPresent(block(test, "vampire_path"), pos);
            test.assertValueEqual(player.getItemInHand(hand).getDamageValue(), 1, "Vampire Path conversion costs one durability");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertMiningAreaReady(GameTestHelper test, BlockPos absolute) {
        var dropArea = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(dropArea), dropArea, "drop query inside the fixture");
        var chunk = ChunkPos.containing(absolute);
        test.assertTrue(test.getLevel().areEntitiesActuallyLoadedAndTicking(chunk), "Mining chunk not ready: " + chunk);
    }

    private static void mine(GameTestHelper test, ServerPlayer player, BlockPos pos, Block block, ItemStack tool, int count) {
        test.setBlock(pos, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var absolute = test.absolutePos(pos);
        test.assertTrue(player.gameMode.destroyBlock(absolute), block + " did not break");
        test.assertBlockPresent(Blocks.AIR, pos);
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(absolute).inflate(1));
        test.assertValueEqual(drops.stream().map(entity -> entity.getItem().getItem()).distinct().toList(),
                count == 0 ? List.of() : List.of(block.asItem()), block + " dropped item types");
        test.assertItemEntityCountIs(block.asItem(), pos, 1, count);
        drops.forEach(ItemEntity::discard);
    }

    private static void names(GameTestHelper test) {
        var level = test.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        var natural = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.withDefaultNamespace("natural_blocks"));
        var labels = Map.of(
                "en_us", List.of("Profane Dirt", "Profane Dirt with Bones"),
                "es_es", List.of("Suciedad profana", "Tierra profana con huesos"),
                "es_mx", List.of("Suciedad profana", "Tierra profana con huesos"),
                "pt_br", List.of("Terra Profana", "Terra Profana com Ossos"));
        for (int i = 0; i < BLOCKS.size(); i++) {
            var name = BLOCKS.get(i);
            var block = block(test, name);
            var item = BuiltInRegistries.ITEM.getOptional(id(name))
                    .orElseThrow(() -> test.assertionException(name + " item not registered"));
            test.assertTrue(item instanceof BlockItem placed && placed.getBlock() == block && block.asItem() == item,
                    name + " block/item mapping");
            var stack = new ItemStack(item);
            test.assertTrue(natural.contains(stack), name + " missing from Natural Blocks");
            var keys = List.of(translationKey(block.getName()), translationKey(stack.getHoverName()));
            var expected = "block.vampirebiomes_ground." + name;
            test.assertValueEqual(keys, List.of(expected, expected), name + " block and item name keys");
            for (var locale : labels.entrySet()) {
                var path = "/assets/vampirebiomes_ground/lang/" + locale.getKey() + ".json";
                var table = new HashMap<String, String>();
                try (var input = ProfaneGroundGameTests.class.getResourceAsStream(path)) {
                    if (input == null) throw test.assertionException("Missing language resource " + path);
                    Language.loadFromJson(input, table::put);
                } catch (IOException e) {
                    throw test.assertionException("Could not read " + path + ": " + e.getMessage());
                }
                for (var key : keys) {
                    test.assertTrue(table.containsKey(key), "Missing translation: " + key + " in " + path);
                    test.assertValueEqual(table.get(key), locale.getValue().get(i), name + " name in " + locale.getKey());
                }
            }
        }
        test.succeed();
    }

    private static String translationKey(Component name) {
        return name.getContents() instanceof TranslatableContents contents ? contents.getKey() : name.getString();
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(name + " block not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
