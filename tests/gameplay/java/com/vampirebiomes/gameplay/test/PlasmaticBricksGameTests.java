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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class PlasmaticBricksGameTests implements ModInitializer {
    private static final Identifier BRICKS = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_bricks");
    private static final Identifier PLASMA_DROP = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop");

    @Override
    public void onInitialize() {
        register("plasmatic_bricks_registration", PlasmaticBricksGameTests::registration);
        register("plasmatic_bricks_recipe", PlasmaticBricksGameTests::recipe);
        register("plasmatic_bricks_mining", PlasmaticBricksGameTests::mining);
    }

    private static void register(String name, Consumer<GameTestHelper> function) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", name), function);
    }

    private static void registration(GameTestHelper test) {
        var block = bricks(test);
        var item = BuiltInRegistries.ITEM.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException("Plasmatic Bricks item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block,
                "Plasmatic Bricks item does not place the matching block");
        test.assertValueEqual(block.asItem(), item, "Plasmatic Bricks block-to-item mapping");
        var state = block.defaultBlockState();
        test.assertValueEqual(Block.stateById(Block.getId(state)), state, "Plasmatic Bricks block state ID");
        test.assertTrue(state.is(BlockTags.MINEABLE_WITH_PICKAXE), "Plasmatic Bricks are missing the pickaxe tag");
        var blockName = block.getName().getContents();
        if (!(blockName instanceof TranslatableContents translated)) {
            throw test.assertionException("Plasmatic Bricks block name is not translatable: " + blockName);
        }
        var key = translated.getKey();
        test.assertTrue(new ItemStack(item).getHoverName().getContents() instanceof TranslatableContents itemName
                && itemName.getKey().equals(key), "Plasmatic Bricks block and item name keys differ");
        var parts = key.split("[.]", 3);
        test.assertValueEqual(parts.length, 3, "Namespaced Plasmatic Bricks translation key");
        Map.of("en_us", "Plasmatic Bricks", "es_es", "Ladrillos plasmaticos",
                "es_mx", "Ladrillos plasmaticos", "pt_br", "Tijolos Plasm\u00e1ticos").forEach((locale, label) -> {
            var resource = "/assets/" + parts[1] + "/lang/" + locale + ".json";
            try (var input = PlasmaticBricksGameTests.class.getResourceAsStream(resource)) {
                if (input == null) throw test.assertionException("Missing " + resource);
                var table = new HashMap<String, String>();
                Language.loadFromJson(input, table::put);
                test.assertValueEqual(table.get(key), label, resource + " " + key);
            } catch (IOException e) {
                throw test.assertionException("Could not read " + resource + ": " + e.getMessage());
            }
        });
        test.succeed();
    }

    private static void recipe(GameTestHelper test) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var drop = new ItemStack(BuiltInRegistries.ITEM.getOptional(PLASMA_DROP)
                .orElseThrow(() -> test.assertionException("Plasma Drop dependency not registered")));
        // Mojang's Bedrock recipe uses four netherbrick items to make one nether_brick block.
        var brick = new ItemStack(Items.NETHER_BRICK);
        var brickBlock = new ItemStack(Blocks.NETHER_BRICKS);
        var input = CraftingInput.of(3, 3, List.of(brick, brick, brick, drop, drop, drop, brick, brick, brick));
        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, BRICKS);
        var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Plasmatic Bricks recipe not found for the three source rows"));
        test.assertValueEqual(match.id(), key, "Matched Plasmatic Bricks recipe");
        var result = match.value().assemble(input);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(result.getItem()), BRICKS, "Crafted item ID");
        test.assertValueEqual(result.getCount(), 3, "Crafted Plasmatic Bricks count");
        for (var invalid : List.of(
                CraftingInput.of(3, 3, List.of(brick, brick, brick, drop, drop, drop, brick, brick, ItemStack.EMPTY)),
                CraftingInput.of(3, 3, List.of(drop, drop, drop, brick, brick, brick, brick, brick, brick)),
                CraftingInput.of(3, 3, List.of(brickBlock, brickBlock, brickBlock, drop, drop, drop,
                        brickBlock, brickBlock, brickBlock)))) {
            test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, invalid, level)
                    .filter(recipe -> recipe.id().equals(key)).isPresent(),
                    "Plasmatic Bricks accepted an incomplete grid, wrong row order or Nether Bricks blocks");
        }

        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), "Plasmatic Bricks recipe already unlocked");
            for (var rejected : List.of(brick, brickBlock)) {
                inventory.setItem(0, rejected);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rejected);
                test.assertFalse(player.getRecipeBook().contains(key), "Recipe unlocked by " + rejected);
            }
            inventory.setItem(0, drop);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, drop);
            test.assertTrue(player.getRecipeBook().contains(key), "Plasma Drop did not unlock Plasmatic Bricks");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mining(GameTestHelper test) {
        var block = bricks(test);
        var pos = new BlockPos(8, 3, 8);
        var abs = test.absolutePos(pos);
        var area = new AABB(abs).inflate(1);
        var level = test.getLevel();
        test.assertValueEqual(test.getBounds().intersect(area), area, "Drop query inside fixture");
        var chunk = ChunkPos.containing(abs);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "Mining chunk not ready: " + chunk);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(pos.west(2))));
            player.setOnGround(true);
            for (Item tool : List.of(Items.AIR, Items.IRON_AXE, Items.WOODEN_PICKAXE)) {
                test.setBlock(pos, block);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
                test.assertTrue(player.gameMode.destroyBlock(abs), "Plasmatic Bricks did not break with " + tool);
                test.assertBlockPresent(Blocks.AIR, pos);
                int count = tool == Items.WOODEN_PICKAXE ? 1 : 0;
                var drops = level.getEntitiesOfClass(ItemEntity.class, area);
                test.assertValueEqual(drops.size(), count, "Drop entities after breaking with " + tool);
                test.assertItemEntityCountIs(block.asItem(), pos, 1, count);
                drops.forEach(ItemEntity::discard);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Block bricks(GameTestHelper test) {
        return BuiltInRegistries.BLOCK.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException("Plasmatic Bricks block not registered"));
    }
}
