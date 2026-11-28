package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RockSlabGameTests implements ModInitializer {
    @Override
    public void onInitialize() {
        register("slab_placement", RockSlabGameTests::placement);
        register("slab_drops", RockSlabGameTests::drops);
        register("slab_recipes", RockSlabGameTests::recipes);
        register("slab_base_preservation", RockSlabGameTests::basePreservation);
        register("slab_names", RockSlabGameTests::names);
    }

    private static void register(String name, Consumer<GameTestHelper> helper) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), helper);
    }

    private static void names(GameTestHelper test) {
        var names = new ArrayList<String>();
        var expected = new ArrayList<String>();
        for (String name : List.of("rocks_slab", "mossy_rocks_slab")) {
            var slab = block(test, name);
            var stack = new ItemStack(BuiltInRegistries.ITEM.getValue(id(name)));
            names.add(name + " item: " + translationKey(stack.getHoverName()));
            names.add(name + " block: " + translationKey(slab.getName()));
            var key = "block.vampirebiomes_slabs." + name;
            expected.add(name + " item: " + key);
            expected.add(name + " block: " + key);
        }
        test.assertValueEqual(names, expected, "slab item hover and block name translation keys");
        test.succeed();
    }

    private static String translationKey(Component name) {
        return name.getContents() instanceof TranslatableContents contents ? contents.getKey() : name.toString();
    }

    private static void placement(GameTestHelper test) {
        var pos = new BlockPos(3, 3, 3);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var level = test.getLevel();
        for (String name : List.of("rocks_slab", "mossy_rocks_slab")) {
            var slab = block(test, name);
            var state = slab.defaultBlockState();
            test.assertValueEqual(state.getValue(SlabBlock.TYPE), SlabType.BOTTOM, name + " default half");
            test.assertFalse(state.getValue(SlabBlock.WATERLOGGED), name + " default waterlogging");
            test.assertValueEqual(slab.asItem(), BuiltInRegistries.ITEM.getValue(id(name)), name + " item ID");
            for (var variant : List.of(SlabType.BOTTOM, SlabType.TOP)) {
                boolean bottom = variant == SlabType.BOTTOM;
                var click = bottom ? pos.below() : pos.above();
                var face = bottom ? Direction.UP : Direction.DOWN;
                test.setBlock(click, Blocks.STONE);
                test.setBlock(pos, Blocks.WATER);
                var held = new ItemStack(slab, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
                use(test, player, click, face, bottom ? 1.0 : 0.0);
                test.assertValueEqual(held.getCount(), 1, "single slab consumed one item");
                test.assertBlockState(pos, state.setValue(SlabBlock.TYPE, variant).setValue(SlabBlock.WATERLOGGED, true));
                var actual = level.getBlockState(test.absolutePos(pos));
                var bounds = new AABB(0, bottom ? 0 : 0.5, 0, 1, bottom ? 0.5 : 1, 1);
                test.assertValueEqual(actual.getShape(level, test.absolutePos(pos)).bounds(), bounds, "outline shape");
                test.assertValueEqual(actual.getCollisionShape(level, test.absolutePos(pos)).bounds(), bounds, "collision shape");
                test.assertValueEqual(Block.stateById(Block.getId(actual)), actual, "synchronized block state");
                use(test, player, pos, face, 0.5);
                test.assertTrue(held.isEmpty(), "merging consumed the second item");
                test.assertBlockState(pos, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE));
                test.assertTrue(level.getFluidState(test.absolutePos(pos)).isEmpty(), "double slab retained water");
                test.assertValueEqual(level.getBlockState(test.absolutePos(pos)).getCollisionShape(level,
                        test.absolutePos(pos)).bounds(), new AABB(0, 0, 0, 1, 1, 1), "double collision shape");
                test.setBlock(click, Blocks.AIR);
            }
            var side = pos.east();
            test.setBlock(pos, state);
            test.setBlock(side, Blocks.AIR);
            var held = new ItemStack(slab, 3);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            use(test, player, pos, Direction.EAST, 0.75);
            test.assertBlockState(pos, state);
            test.assertBlockState(side, state.setValue(SlabBlock.TYPE, SlabType.TOP));
            test.assertValueEqual(held.getCount(), 2, "side placement consumed one slab");
            use(test, player, pos, Direction.EAST, 0.25);
            test.assertBlockState(pos, state);
            test.assertBlockState(side, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE));
            test.assertValueEqual(held.getCount(), 1, "adjacent merge consumed one slab");
            use(test, player, pos, Direction.EAST, 0.25);
            test.assertBlockState(side, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE));
            test.assertValueEqual(held.getCount(), 1, "failed merge consumed a slab");
            var other = block(test, name.equals("rocks_slab") ? "mossy_rocks_slab" : "rocks_slab");
            var wrong = new ItemStack(other);
            player.setItemInHand(InteractionHand.MAIN_HAND, wrong);
            use(test, player, pos, Direction.UP, 0.5);
            test.assertBlockState(pos, state);
            test.assertBlockPresent(other, pos.above());
            test.setBlock(pos.above(), Blocks.AIR);
        }
        test.succeed();
    }

    private static void use(GameTestHelper test, net.minecraft.world.entity.player.Player player,
                            BlockPos clicked, Direction face, double y) {
        var absolute = test.absolutePos(clicked);
        var center = Vec3.atCenterOf(absolute);
        var hit = new BlockHitResult(new Vec3(center.x + 0.5 * face.getStepX(), absolute.getY() + y,
                center.z + 0.5 * face.getStepZ()), face, absolute, false);
        player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    private static void drops(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            for (String name : List.of("rocks_slab", "mossy_rocks_slab")) {
                var slab = block(test, name);
                var state = slab.defaultBlockState();
                for (var type : SlabType.values()) {
                    var variant = state.setValue(SlabBlock.TYPE, type);
                    checkMining(test, player, variant, Items.WOODEN_PICKAXE, type == SlabType.DOUBLE ? 2 : 1);
                    checkMining(test, player, variant, Items.IRON_AXE, 0);
                }
                player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                checkMining(test, player, state, Items.IRON_PICKAXE, 0);
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void checkMining(GameTestHelper test, ServerPlayer player, BlockState state, Item tool, int count) {
        var pos = new BlockPos(3, 3, 3);
        test.assertTrue(state.is(BlockTags.MINEABLE_WITH_PICKAXE), state + " missing pickaxe tag");
        test.setBlock(pos, state);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
        test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(pos)), state + " was not broken by " + tool);
        test.assertBlockPresent(Blocks.AIR, pos);
        test.assertItemEntityCountIs(state.getBlock().asItem(), pos, 1, count);
        var area = new AABB(test.absolutePos(pos)).inflate(1);
        test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area)
                .forEach(net.minecraft.world.entity.item.ItemEntity::discard);
    }

    private static void recipes(GameTestHelper test) {
        for (String base : List.of("rocks", "mossy_rocks")) {
            var ingredient = block(test, base).asItem();
            var other = block(test, base.equals("rocks") ? "mossy_rocks" : "rocks").asItem();
            var slab = base + "_slab";
            var one = new ItemStack(ingredient);
            var row = List.of(one, one, one);
            checkRecipe(test, slab, CraftingInput.of(3, 1, row), 6);
            var manager = test.getLevel().getServer().getRecipeManager();
            for (var invalid : List.of(CraftingInput.of(1, 3, row), CraftingInput.of(2, 1, List.of(one, one)),
                    CraftingInput.of(3, 1, List.of(one, new ItemStack(other), one)))) {
                test.assertTrue(manager.getRecipeFor(RecipeType.CRAFTING, invalid, test.getLevel()).isEmpty(),
                        slab + " accepted an invalid layout or mixed ingredients");
            }
            checkUnlock(test, slab, ingredient, Items.COBBLESTONE, other);
        }
        test.succeed();
    }

    private static void basePreservation(GameTestHelper test) {
        var cobble = new ItemStack(Items.COBBLESTONE);
        var moss = new ItemStack(Items.MOSS_BLOCK);
        var empty = ItemStack.EMPTY;
        checkRecipe(test, "rocks", CraftingInput.of(1, 1, List.of(cobble)), 4);
        checkRecipe(test, "mossy_rocks", CraftingInput.of(3, 3,
                List.of(empty, cobble, empty, cobble, moss, cobble, empty, cobble, empty)), 4);
        for (String name : List.of("rocks", "mossy_rocks")) {
            checkUnlock(test, name, Items.COBBLESTONE, Items.MOSS_BLOCK);
            var player = test.makeMockServerPlayerInLevel();
            try {
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                var state = block(test, name).defaultBlockState();
                checkMining(test, player, state, Items.WOODEN_PICKAXE, 1);
                checkMining(test, player, state, Items.IRON_AXE, 0);
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static void checkRecipe(GameTestHelper test, String name, CraftingInput input, int count) {
        var level = test.getLevel();
        var match = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException(name + " recipe not found"));
        test.assertValueEqual(match.id().identifier(), id(name), "recipe ID");
        var crafted = match.value().assemble(input);
        test.assertValueEqual(crafted.getItem(), block(test, name).asItem(), "recipe output item");
        test.assertValueEqual(crafted.getCount(), count, "recipe output count");
    }

    private static void checkUnlock(GameTestHelper test, String name, Item ingredient, Item... unrelated) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, id(name));
            test.assertFalse(player.getRecipeBook().contains(key), name + " recipe known initially");
            var inventory = player.getInventory();
            for (var reject : unrelated) {
                var stack = new ItemStack(reject);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertFalse(player.getRecipeBook().contains(key), name + " unlocked by " + reject);
            }
            var stack = new ItemStack(ingredient);
            inventory.setItem(0, stack);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
            test.assertTrue(player.getRecipeBook().contains(key), name + " did not unlock");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(name + " block not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
