package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RunicClothTests implements ModInitializer {
    private static final Identifier CLOTH = id("runic_block_cloth");
    private static final Identifier BASE = id("runic_block");
    private static final ResourceKey<Recipe<?>> CARPET = ResourceKey.create(Registries.RECIPE, CLOTH);
    private static final ResourceKey<Recipe<?>> WOOL = ResourceKey.create(Registries.RECIPE, id("runic_block_cloth_from_wool"));
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        register("carpet_recipe", test -> crafting(test, CARPET));
        register("wool_recipe", test -> crafting(test, WOOL));
        register("unlock", RunicClothTests::unlock);
        register("placement", RunicClothTests::placement);
    }

    private static void crafting(GameTestHelper test, ResourceKey<Recipe<?>> key) {
        var level = test.getLevel();
        var base = item(test, BASE);
        boolean carpet = key.equals(CARPET);
        // decorated_runic_block.json is the shaped recipe; runic_cloth.json is the wool alternative.
        var grid = carpet ? List.of(new ItemStack(Items.CARPET.purple()), new ItemStack(base))
                : List.of(new ItemStack(base), new ItemStack(Items.WOOL.magenta()));
        var invalid = carpet ? List.of(new ItemStack(base), new ItemStack(Items.CARPET.purple()))
                : List.of(new ItemStack(base), new ItemStack(Items.WOOL.purple()));
        var input = CraftingInput.of(carpet ? 1 : 2, carpet ? 2 : 1, grid);
        var match = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Missing native cloth Runic Block recipe " + key.identifier()));
        test.assertValueEqual(match.id(), key, "cloth Runic Block recipe ID");
        var expected = new ItemStack(item(test, CLOTH));
        test.assertTrue(ItemStack.matches(match.value().assemble(input), expected), "recipe yields one cloth Runic Block");

        test.setBlock(POS, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(POS)));
            try {
                test.assertTrue(menu.stillValid(player), "native crafting menu must be valid");
                int second = carpet ? 3 : 1;
                menu.getInputGridSlots().get(0).set(invalid.get(0).copy());
                menu.getInputGridSlots().get(second).set(invalid.get(1).copy());
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "invalid cloth recipe has no result");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(menu.getCarried().isEmpty() && menu.getResultSlot().getItem().isEmpty(),
                        "invalid pickup yields nothing");
                for (int slot = 0; slot < 9; slot++) {
                    var before = slot == 0 ? invalid.get(0) : slot == second ? invalid.get(1) : ItemStack.EMPTY;
                    test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(slot).getItem(), before),
                            "invalid pickup leaves slot " + slot + " unchanged");
                }
                menu.getInputGridSlots().get(0).set(grid.get(0).copy());
                menu.getInputGridSlots().get(second).set(grid.get(1).copy());
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "one cloth rune in result slot");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "normal pickup yields exactly one cloth rune");
                test.assertTrue(menu.getInputGridSlots().stream().allMatch(slot -> slot.getItem().isEmpty()),
                        "pickup consumes both ingredients without remainders");
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "result clears after pickup");
            } finally {
                menu.setCarried(ItemStack.EMPTY);
                menu.getInputGridSlots().forEach(slot -> slot.set(ItemStack.EMPTY));
                menu.removed(player);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void unlock(GameTestHelper test) {
        var base = item(test, BASE);
        for (var ingredient : List.of(Items.WOOL.magenta(), Items.CARPET.purple(), base)) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                var book = player.getRecipeBook();
                test.assertFalse(book.contains(CARPET) || book.contains(WOOL), "both cloth recipes start locked");
                var stack = new ItemStack(ingredient);
                var inventory = player.getInventory();
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertValueEqual(book.contains(CARPET), ingredient == Items.CARPET.purple() || ingredient == base,
                        "carpet recipe unlock from " + ingredient + " alone");
                test.assertValueEqual(book.contains(WOOL), ingredient == base,
                        "wool recipe unlock from " + ingredient + " alone");
            } finally {
                test.getLevel().getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static void placement(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(CLOTH)
                .orElseThrow(() -> test.assertionException(CLOTH + " block not registered"));
        var item = item(test, CLOTH);
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                "cloth item places the registered cloth Runic Block");
        // The source lists the custom defaults; it does not specify a non-placement compass default.
        assertIdle(test, block.defaultBlockState(), "registered default");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(3))));
            test.setBlock(POS, Blocks.STONE);
            var support = test.absolutePos(POS);
            for (var face : Direction.values()) {
                var target = POS.relative(face);
                test.setBlock(target, Blocks.AIR);
                var held = new ItemStack(item, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
                var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(face, 0.5), face, support, false);
                test.assertTrue(player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit)
                        .consumesAction(), "cloth placement on " + face);
                test.assertBlockPresent(block, target);
                test.assertBlockPresent(Blocks.STONE, POS);
                var placed = test.getBlockState(target);
                test.assertValueEqual(placed.getValue(BlockStateProperties.FACING), face, "signed clicked face");
                assertIdle(test, placed, "placement on " + face);
                test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(item)),
                        "Survival placement consumes exactly one cloth rune on " + face);
                test.setBlock(target, Blocks.AIR);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertIdle(GameTestHelper test, BlockState state, String label) {
        var definition = state.getBlock().getStateDefinition();
        if (!(definition.getProperty("accepts_offers") instanceof BooleanProperty offers)
                || !(definition.getProperty("item_index") instanceof IntegerProperty index)
                || !(definition.getProperty("undestroyable") instanceof BooleanProperty protectedBlock)) {
            throw test.assertionException("Missing cloth Runic Block states");
        }
        test.assertValueEqual(state.getValue(offers), false, label + ": accepts_offers");
        test.assertValueEqual(state.getValue(index), 0, label + ": item_index");
        test.assertValueEqual(state.getValue(protectedBlock), false, label + ": undestroyable");
    }

    private static Item item(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> test.assertionException(id + " item not registered"));
    }

    private static void register(String suffix, java.util.function.Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_" + suffix), test);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
