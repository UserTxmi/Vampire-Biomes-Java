package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.Collections;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RunicBlockRecipeTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block");
    private static final ResourceKey<Recipe<?>> RECIPE = ResourceKey.create(Registries.RECIPE, ID);
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("recipe"), RunicBlockRecipeTests::crafting);
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("recipe_unlock"), RunicBlockRecipeTests::unlock);
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("placement"), RunicBlockRecipeTests::placement);
    }

    private static void crafting(GameTestHelper test) {
        var level = test.getLevel();
        // BP/recipes/vp/blocks/runic_block.json: XIX/XIX/XIX.
        var grid = new ArrayList<ItemStack>();
        for (int slot = 0; slot < 9; slot++) {
            grid.add(new ItemStack(slot % 3 == 1 ? Items.TUFF_BRICKS : Items.POLISHED_TUFF));
        }
        var input = CraftingInput.of(3, 3, grid);
        var match = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException("Runic Block columns did not match a native crafting recipe"));
        test.assertValueEqual(match.id(), RECIPE, "Runic Block recipe ID");
        var expected = new ItemStack(requireBlockItem(test), 3);
        test.assertTrue(ItemStack.matches(match.value().assemble(input), expected), "recipe must assemble three base Runic Blocks");

        test.setBlock(POS, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(POS)));
            try {
                test.assertTrue(menu.stillValid(player), "native crafting menu must be valid for the nearby player");
                var transposed = new ArrayList<>(grid);
                Collections.swap(transposed, 1, 3);
                Collections.swap(transposed, 7, 5);
                assertRejected(test, menu, player, transposed, "Tuff Bricks in a row instead of a column");
                var incomplete = new ArrayList<>(grid);
                incomplete.set(4, ItemStack.EMPTY);
                assertRejected(test, menu, player, incomplete, "missing center Tuff Bricks");

                setGrid(menu, grid);
                test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), "result slot must offer three base Runic Blocks");
                menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
                test.assertTrue(ItemStack.matches(menu.getCarried(), expected), "normal pickup must yield exactly three base Runic Blocks");
                test.assertTrue(menu.getInputGridSlots().stream().allMatch(slot -> slot.getItem().isEmpty()),
                        "pickup must consume all six Polished Tuff and three Tuff Bricks with no remainder");
                test.assertTrue(menu.getResultSlot().getItem().isEmpty(), "result must clear after pickup");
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

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player,
                                       List<ItemStack> grid, String label) {
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + " must not offer a result");
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getCarried().isEmpty(), label + " must not yield an item");
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + " must still offer no result after pickup");
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)),
                    label + " must leave slot " + i + " unchanged");
        }
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static void unlock(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(RECIPE), "Runic Block recipe starts locked");
            for (var wrong : List.of(Items.TUFF_BRICKS, Items.TUFF)) {
                var stack = new ItemStack(wrong);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertFalse(player.getRecipeBook().contains(RECIPE), wrong + " alone must not unlock Runic Block");
            }
            var polished = new ItemStack(Items.POLISHED_TUFF);
            inventory.setItem(0, polished);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, polished);
            test.assertTrue(player.getRecipeBook().contains(RECIPE), "Polished Tuff alone must unlock Runic Block");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void placement(GameTestHelper test) {
        var item = requireBlockItem(test);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(3))));
            test.setBlock(POS, Blocks.STONE);
            var support = test.absolutePos(POS);
            // The Bedrock block declares placement_position's minecraft:block_face state.
            for (var face : Direction.values()) {
                var target = POS.relative(face);
                test.setBlock(target, Blocks.AIR);
                var held = new ItemStack(item, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
                var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(face, 0.5), face, support, false);
                test.assertTrue(player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit)
                        .consumesAction(), "Runic Block placement on " + face);
                test.assertBlockPresent(item.getBlock(), target);
                test.assertBlockPresent(Blocks.STONE, POS);
                test.assertValueEqual(test.getBlockState(target).getValue(BlockStateProperties.FACING), face,
                        "Runic Block signed facing on " + face);
                test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(item)),
                        "Survival placement must consume exactly one Runic Block on " + face);
                test.setBlock(target, Blocks.AIR);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static BlockItem requireBlockItem(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        if (!(item instanceof BlockItem blockItem) || blockItem.getBlock() != block || block.asItem() != item) {
            throw test.assertionException(ID + " item does not place its registered base block");
        }
        return blockItem;
    }

    private static Identifier testId(String suffix) {
        return Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_block_" + suffix);
    }
}
