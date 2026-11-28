package com.vampirebiomes.gameplay.test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RockWallGameTests implements ModInitializer {
    private static final Identifier WALL = id("rocks_wall");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        register("rock_wall_registration", RockWallGameTests::registration);
        register("rock_wall_recipe", RockWallGameTests::recipe);
        register("rock_wall_connections", RockWallGameTests::connections);
        register("rock_wall_mining", RockWallGameTests::mining);
    }

    private static void register(String name, Consumer<GameTestHelper> function) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", name), function);
    }

    private static void registration(GameTestHelper test) {
        var wall = wall(test);
        var item = BuiltInRegistries.ITEM.getOptional(WALL)
                .orElseThrow(() -> test.assertionException(WALL + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == wall,
                "wall item does not place the registered block");
        test.assertValueEqual(wall.asItem(), item, "wall block-to-item mapping");

        for (var name : List.of(wall.getName(), new ItemStack(item).getHoverName())) {
            if (!(name.getContents() instanceof TranslatableContents translated)) {
                throw test.assertionException("Wall name is not translatable: " + name.getContents());
            }
            var key = translated.getKey();
            var parts = key.split("[.]", 3);
            test.assertValueEqual(parts.length, 3, "namespaced wall name key: " + key);
            Map.of("en_us", "Rocks Wall", "es_es", "pared de rocas", "es_mx", "pared de rocas",
                    "pt_br", "Parede de Rochas").forEach((locale, label) -> {
                var resource = "/assets/" + parts[1] + "/lang/" + locale + ".json";
                try (var input = RockWallGameTests.class.getResourceAsStream(resource)) {
                    if (input == null) throw test.assertionException("Missing " + resource);
                    var table = new HashMap<String, String>();
                    Language.loadFromJson(input, table::put);
                    test.assertValueEqual(table.get(key), label, resource + " " + key);
                } catch (IOException e) {
                    throw test.assertionException("Could not read " + resource + ": " + e.getMessage());
                }
            });
        }
        test.succeed();
    }

    private static void recipe(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var rocks = new ItemStack(BuiltInRegistries.ITEM.getValue(id("rocks")));
        var mossy = new ItemStack(BuiltInRegistries.ITEM.getValue(id("mossy_rocks")));
        var empty = ItemStack.EMPTY;
        var rows = CraftingInput.of(3, 2, List.of(rocks, rocks, rocks, rocks, rocks, rocks));
        var match = manager.getRecipeFor(RecipeType.CRAFTING, rows, level)
                .orElseThrow(() -> test.assertionException(WALL + " recipe not found"));
        test.assertValueEqual(match.id().identifier(), WALL, "wall recipe ID");
        var result = match.value().assemble(rows);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(result.getItem()), WALL, "wall result item");
        test.assertValueEqual(result.getCount(), 6, "wall result count");
        for (var invalid : List.of(
                CraftingInput.of(3, 2, List.of(rocks, rocks, rocks, rocks, rocks, empty)),
                CraftingInput.of(2, 3, List.of(rocks, rocks, rocks, rocks, rocks, rocks)),
                CraftingInput.of(3, 2, List.of(rocks, rocks, rocks, rocks, rocks, mossy)),
                CraftingInput.of(3, 2, List.of(mossy, mossy, mossy, mossy, mossy, mossy)))) {
            test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, invalid, level)
                    .filter(recipe -> recipe.id().identifier().equals(WALL)).isPresent(), "wall recipe accepted an invalid layout or mossy rocks");
        }

        var player = test.makeMockServerPlayerInLevel();
        try {
            var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, WALL);
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), "wall recipe already unlocked");
            for (var rejected : List.of(new ItemStack(Items.COBBLESTONE), mossy)) {
                inventory.setItem(0, rejected);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rejected);
                test.assertFalse(player.getRecipeBook().contains(key), "wall recipe unlocked by " + rejected);
            }
            inventory.setItem(0, rocks);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rocks);
            test.assertTrue(player.getRecipeBook().contains(key), "wall recipe did not unlock on Rocks");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void connections(GameTestHelper test) {
        var wall = wall(test);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            test.setBlock(POS.below(), Blocks.STONE);
            test.setBlock(POS.east(), Blocks.COBBLESTONE_WALL);
            var support = test.absolutePos(POS.below());
            var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5),
                    Direction.UP, support, false);
            var stack = new ItemStack(wall.asItem());
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            test.assertTrue(result.consumesAction(), "wall item placement failed");
            test.assertTrue(player.getItemInHand(InteractionHand.MAIN_HAND).isEmpty(), "wall item was not consumed");
            test.assertBlockPresent(wall, POS);
            assertWallSide(test, POS, "east", WallSide.LOW, "Rocks Wall did not connect to vanilla wall on placement");
            assertWallSide(test, POS.east(), "west", WallSide.LOW, "vanilla wall did not connect to Rocks Wall");
            test.setBlock(POS.east(), Blocks.AIR);
            assertWallSide(test, POS, "east", WallSide.NONE, "Rocks Wall kept its connection after neighbor removal");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertWallSide(GameTestHelper test, BlockPos pos, String name, WallSide expected,
                                       String message) {
        var state = test.getBlockState(pos);
        var property = state.getProperties().stream().filter(candidate -> candidate.getName().equals(name)).findFirst()
                .orElseThrow(() -> test.assertionException("Missing wall property " + name + " at " + pos));
        test.assertValueEqual(state.getValue(property), expected, message);
    }

    private static void mining(GameTestHelper test) {
        var wall = wall(test);
        var level = test.getLevel();
        var abs = test.absolutePos(POS);
        var area = new AABB(abs).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var chunk = ChunkPos.containing(abs);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "mining chunk not ready: " + chunk);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            player.setOnGround(true);
            for (Item tool : List.of(Items.AIR, Items.IRON_AXE, Items.WOODEN_PICKAXE)) {
                test.setBlock(POS, wall);
                test.assertBlockTag(BlockTags.MINEABLE_WITH_PICKAXE, POS);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                test.assertTrue(player.gameMode.destroyBlock(abs), "wall was not broken by " + tool);
                test.assertBlockPresent(Blocks.AIR, POS);
                int count = tool == Items.WOODEN_PICKAXE ? 1 : 0;
                var drops = level.getEntitiesOfClass(ItemEntity.class, area);
                test.assertValueEqual(drops.size(), count, "drop entities after breaking with " + tool);
                test.assertItemEntityCountIs(wall.asItem(), POS, 1, count);
                drops.forEach(ItemEntity::discard);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static WallBlock wall(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(WALL)
                .orElseThrow(() -> test.assertionException(WALL + " block not registered"));
        if (block instanceof WallBlock wall) return wall;
        throw test.assertionException(WALL + " is not a native wall");
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
