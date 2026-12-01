package com.vampirebiomes.gameplay.test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

public final class RockStairGameTests implements ModInitializer {
    private static final Identifier STAIR = id("rocks_stair");
    private static final Identifier MOSSY_STAIR = id("mossy_rocks_stair");
    private static final Identifier PLASMATIC_STAIR = id("plasmatic_bricks_stair");

    @Override
    public void onInitialize() {
        register("rock_stair_registration", test -> registration(test, STAIR, Map.of(
                "en_us", "Rocks Stairs", "es_es", "Escaleras de rocas", "es_mx", "Escaleras de rocas",
                "pt_br", "Escadas de Rochas")));
        register("rock_stair_recipe", test -> recipe(test, STAIR, id("rocks"), id("mossy_rocks")));
        register("rock_stair_mining", test -> mining(test, STAIR));
        register("mossy_rock_stair_registration", test -> registration(test, MOSSY_STAIR, Map.of(
                "en_us", "Mossy Rocks Stairs", "es_es", "Escaleras de rocas cubiertas de musgo",
                "es_mx", "Escaleras de rocas cubiertas de musgo", "pt_br", "Escadas de Rochas com Musgo")));
        register("mossy_rock_stair_recipe", test -> recipe(test, MOSSY_STAIR, id("mossy_rocks"), id("rocks")));
        register("mossy_rock_stair_mining", test -> mining(test, MOSSY_STAIR));
        register("plasmatic_bricks_stair_registration", test -> registration(test, PLASMATIC_STAIR, Map.of(
                "en_us", "Plasmatic Bricks Stairs", "es_es", "Escaleras de ladrillos plasm\u00e1ticos",
                "es_mx", "Escaleras de ladrillos plasm\u00e1ticos", "pt_br", "Escadas de Tijolos Plasm\u00e1ticos")));
        register("plasmatic_bricks_stair_recipe", test -> recipe(test, PLASMATIC_STAIR, id("plasmatic_bricks"), id("rocks")));
        register("plasmatic_bricks_stair_mining", test -> mining(test, PLASMATIC_STAIR));
    }

    private static void register(String name, Consumer<GameTestHelper> helper) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", name), helper);
    }

    private static void registration(GameTestHelper test, Identifier stairId, Map<String, String> labels) {
        var stair = BuiltInRegistries.BLOCK.getOptional(stairId)
                .orElseThrow(() -> test.assertionException(stairId + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(stairId)
                .orElseThrow(() -> test.assertionException(stairId + " item not registered"));
        test.assertTrue(stair instanceof StairBlock, stairId + " is not a native stair");
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == stair,
                "stair item does not place the registered block");
        test.assertValueEqual(stair.asItem(), item, "stair block-to-item mapping");
        if (stairId.equals(STAIR) || stairId.equals(PLASMATIC_STAIR)) {
            test.assertValueEqual(stair.getExplosionResistance(), 6.63F, "stair blast resistance");
        }
        var pos = new BlockPos(2, 2, 2);
        for (var half : Half.values()) {
            var state = stair.defaultBlockState().setValue(StairBlock.HALF, half);
            test.setBlock(pos, state);
            test.assertBlockState(pos, state);
            test.assertBlockTag(BlockTags.MINEABLE_WITH_PICKAXE, pos);
            test.assertValueEqual(Block.stateById(Block.getId(state)), state, "synchronized stair state");
            if (stairId.equals(STAIR) || stairId.equals(PLASMATIC_STAIR)) {
                var level = test.getLevel();
                var absolute = test.absolutePos(pos);
                var collision = state.getCollisionShape(level, absolute);
                if (stairId.equals(PLASMATIC_STAIR)) {
                    var vanilla = Blocks.STONE_STAIRS.withPropertiesOf(state).getCollisionShape(level, absolute);
                    test.assertFalse(Shapes.joinIsNotEmpty(vanilla, collision, BooleanOp.NOT_SAME),
                            "Plasmatic " + half + " collision differs from vanilla stone stairs");
                } else {
                    var bottom = half == Half.BOTTOM;
                    test.assertValueEqual(collision.toAabbs(), List.of(new AABB(0, bottom ? 0 : 0.5, 0,
                            1, bottom ? 0.5 : 1, 1)), "source " + half + " collision box");
                }
            }
        }
        var stack = new ItemStack(item);
        var level = test.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        var building = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.withDefaultNamespace("building_blocks"));
        test.assertTrue(building.contains(stack), stairId + " missing from Building Blocks");
        checkNames(test, stair, stack, "block.vampirebiomes_stairs." + stairId.getPath(), labels);
        test.succeed();
    }

    private static void checkNames(GameTestHelper test, Block stair, ItemStack stack, String key,
                                   Map<String, String> labels) {
        for (var name : List.of(stair.getName(), stack.getHoverName())) {
            test.assertTrue(name.getContents() instanceof TranslatableContents translated
                    && translated.getKey().equals(key), "Unexpected stair name key: " + name.getContents());
        }
        labels.forEach((locale, label) -> {
            var resource = "/assets/vampirebiomes_stairs/lang/" + locale + ".json";
            try (var input = RockStairGameTests.class.getResourceAsStream(resource)) {
                if (input == null) throw test.assertionException("Missing " + resource);
                var table = new HashMap<String, String>();
                Language.loadFromJson(input, table::put);
                test.assertValueEqual(table.get(key), label, resource);
            } catch (IOException e) {
                throw test.assertionException("Could not read " + resource + ": " + e.getMessage());
            }
        });
    }

    private static void recipe(GameTestHelper test, Identifier stairId, Identifier ingredient, Identifier otherRocks) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var rocks = new ItemStack(BuiltInRegistries.ITEM.getValue(ingredient));
        var other = new ItemStack(BuiltInRegistries.ITEM.getValue(otherRocks));
        var empty = ItemStack.EMPTY;
        var stairs = CraftingInput.of(3, 3, List.of(rocks, empty, empty, rocks, rocks, empty, rocks, rocks, rocks));
        var match = manager.getRecipeFor(RecipeType.CRAFTING, stairs, level)
                .orElseThrow(() -> test.assertionException(stairId + " recipe not found"));
        test.assertValueEqual(match.id().identifier(), stairId, "stair recipe ID");
        var result = match.value().assemble(stairs);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(result.getItem()), stairId, "stair result item");
        test.assertValueEqual(result.getCount(), 4, "stair result count");
        for (var invalid : List.of(
                CraftingInput.of(3, 3, List.of(rocks, empty, empty, rocks, rocks, empty, rocks, empty, rocks)),
                CraftingInput.of(3, 2, List.of(rocks, rocks, rocks, rocks, rocks, rocks)),
                CraftingInput.of(3, 3, List.of(rocks, empty, empty, rocks, rocks, empty, rocks, other, rocks)))) {
            test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, invalid, level)
                    .filter(recipe -> recipe.id().identifier().equals(stairId)).isPresent(),
                    "stair recipe accepted an invalid layout or mixed rocks");
        }

        var player = test.makeMockServerPlayerInLevel();
        try {
            var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, stairId);
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), "stair recipe already unlocked");
            for (var rejected : List.of(new ItemStack(Items.COBBLESTONE), other)) {
                inventory.setItem(0, rejected);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rejected);
                test.assertFalse(player.getRecipeBook().contains(key), "stair recipe unlocked by " + rejected);
            }
            inventory.setItem(0, rocks);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rocks);
            test.assertTrue(player.getRecipeBook().contains(key), "stair recipe did not unlock on " + ingredient);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mining(GameTestHelper test, Identifier stairId) {
        var stair = BuiltInRegistries.BLOCK.getOptional(stairId)
                .orElseThrow(() -> test.assertionException(stairId + " block not registered"));
        var level = test.getLevel();
        var pos = new BlockPos(8, 3, 8);
        var abs = test.absolutePos(pos);
        var area = new AABB(abs).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var chunk = ChunkPos.containing(abs);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "mining chunk not ready: " + chunk);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(pos.west(2))));
            player.setOnGround(true);
            var state = stair.defaultBlockState();
            if (stairId.equals(STAIR) || stairId.equals(PLASMATIC_STAIR)) {
                Map.of(Items.AIR, 133, Items.WOODEN_PICKAXE, 39, Items.STONE_PICKAXE, 38, Items.IRON_PICKAXE, 37,
                        Items.DIAMOND_PICKAXE, 38, Items.NETHERITE_PICKAXE, 38, Items.GOLDEN_PICKAXE, 38)
                        .forEach((tool, ticks) -> {
                            test.setBlock(pos, state);
                            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                            test.assertTrue(Math.abs(state.getDestroyProgress(player, level, abs) - 1F / ticks) < 0.00001F,
                                    "unexpected stair mining speed with " + tool);
                        });
            }
            for (Item tool : List.of(Items.AIR, Items.IRON_AXE, Items.WOODEN_PICKAXE)) {
                test.setBlock(pos, state);
                var stack = new ItemStack(tool);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                boolean harvestable = player.hasCorrectToolForDrops(state);
                test.assertTrue(player.gameMode.destroyBlock(abs), "stair was not broken by " + tool);
                test.assertBlockPresent(Blocks.AIR, pos);
                int count = tool == Items.WOODEN_PICKAXE ? 1 : 0;
                var spawned = level.getEntitiesOfClass(ItemEntity.class, area);
                if (spawned.size() != count) {
                    var raw = Block.getDrops(state, level, abs, null, player, stack);
                    throw test.assertionException("Breaking stairs with " + tool + ": expected " + count
                            + " spawned item entities, found " + spawned.size() + "; raw block loot: " + raw
                            + "; correct tool: " + harvestable);
                }
                test.assertItemEntityCountIs(stair.asItem(), pos, 1, count);
                spawned.forEach(ItemEntity::discard);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
