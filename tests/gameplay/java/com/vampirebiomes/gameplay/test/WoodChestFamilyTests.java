package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class WoodChestFamilyTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 4, 8);
    private static final List<String> WOODS = List.of("dead", "plasmatic");
    private static final List<String> RECIPE_WOODS = List.of("dead", "plasmatic", "profane");

    @Override
    public void onInitialize() {
        for (var wood : WOODS) {
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_wood_chest_" + wood),
                    test -> inventory(test, wood));
        }
        for (var wood : RECIPE_WOODS) {
            var prefix = "port_chest_family_recipe_" + wood;
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", prefix + "_crafting"),
                    test -> crafting(test, wood));
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", prefix + "_unlock"),
                    test -> unlock(test, wood));
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_wood_chest_break_" + wood),
                    test -> recover(test, wood));
        }
    }

    private static void crafting(GameTestHelper test, String wood) {
        var chest = item(test, wood + "_chest");
        test.assertTrue(chest instanceof BlockItem blockItem
                        && BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).equals(id(wood + "_chest"))
                        && blockItem.getBlock().asItem() == chest,
                "crafts the same-ID chest BlockItem");
        var planks = item(test, wood + "_planks");
        var center = center(wood);
        var level = test.getLevel();
        test.setBlock(POS, Blocks.CRAFTING_TABLE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
            var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, test.absolutePos(POS)));
            try {
                test.assertTrue(menu.stillValid(player), "player can reach crafting table");
                var grid = ring(planks, new ItemStack(center, 2));
                assertRejected(test, menu, player, ring(planks, ItemStack.EMPTY), "missing center");
                var wrongCenter = center == Items.CHEST ? Items.GOLD_INGOT : Items.CHEST;
                assertRejected(test, menu, player, ring(planks, new ItemStack(wrongCenter, 2)), "wrong center");
                var missingPlank = new ArrayList<>(grid);
                missingPlank.set(0, ItemStack.EMPTY);
                assertRejected(test, menu, player, missingPlank, "missing outer plank");
                for (var wrong : otherPlanks(test, wood)) {
                    var mixed = new ArrayList<>(grid);
                    mixed.set(0, new ItemStack(wrong, 2));
                    assertRejected(test, menu, player, mixed, "mixed grid with " + BuiltInRegistries.ITEM.getKey(wrong));
                }

                // Vanilla accepts mixed vanilla planks around an empty center. That is not a custom chest recipe.
                var vanilla = ring(Items.OAK_PLANKS, ItemStack.EMPTY);
                vanilla.set(0, new ItemStack(Items.BIRCH_PLANKS, 2));
                setGrid(menu, vanilla);
                assertPickup(test, menu, player, vanilla, new ItemStack(Items.CHEST), "vanilla chest");
                assertUnlocks(test, player, null, "vanilla crafting");
                menu.setCarried(ItemStack.EMPTY);

                setGrid(menu, grid);
                assertPickup(test, menu, player, grid, new ItemStack(chest), wood + " chest");
                assertUnlocks(test, player, wood, "custom chest pickup");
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

    private static void unlock(GameTestHelper test, String wood) {
        var planks = item(test, wood + "_planks");
        var controls = otherPlanks(test, wood);
        controls.add(center(wood));
        controls.add(item(test, wood + "_chest"));
        controls.add(planks);
        var level = test.getLevel();
        for (var control : controls) {
            var player = test.makeMockServerPlayerInLevel();
            try {
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                assertUnlocks(test, player, null, "fresh recipe book");
                var inventory = player.getInventory();
                var stack = new ItemStack(control, 2);
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                var label = "obtaining only " + BuiltInRegistries.ITEM.getKey(control);
                for (var family : RECIPE_WOODS) {
                    test.assertValueEqual(player.getRecipeBook().contains(recipe(family)),
                            control == item(test, family + "_planks"), label + ": " + family + " chest unlock");
                }
                test.assertTrue(ItemStack.matches(inventory.getItem(0), new ItemStack(control, 2)),
                        label + ": inventory unchanged");
            } finally {
                level.getServer().getPlayerList().remove(player);
            }
        }
        test.succeed();
    }

    private static void assertRejected(GameTestHelper test, CraftingMenu menu, ServerPlayer player,
                                       List<ItemStack> grid, String label) {
        setGrid(menu, grid);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty(), label + ": no result offered");
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
        test.assertTrue(menu.getResultSlot().getItem().isEmpty() && menu.getCarried().isEmpty(), label + ": no pickup");
        assertGrid(test, menu, grid, label);
        assertUnlocks(test, player, null, label);
    }

    private static void assertPickup(GameTestHelper test, CraftingMenu menu, ServerPlayer player,
                                     List<ItemStack> grid, ItemStack expected, String label) {
        test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), label + ": exact preview");
        test.assertTrue(menu.getCarried().isEmpty(), label + ": preview does not pick up the result");
        assertGrid(test, menu, grid, label + " preview");
        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ContainerInput.PICKUP, player);
        test.assertTrue(ItemStack.matches(menu.getCarried(), expected), label + ": exact pickup");
        assertGrid(test, menu, grid.stream().map(stack -> stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1)).toList(),
                label + ": consumes exactly one from each occupied slot");
        test.assertTrue(ItemStack.matches(menu.getResultSlot().getItem(), expected), label + ": remaining grid crafts again");
    }

    private static void assertUnlocks(GameTestHelper test, ServerPlayer player, String expected, String label) {
        for (var wood : RECIPE_WOODS) {
            test.assertValueEqual(player.getRecipeBook().contains(recipe(wood)), wood.equals(expected),
                    label + ": " + wood + " chest unlock");
        }
    }

    private static void assertGrid(GameTestHelper test, CraftingMenu menu, List<ItemStack> grid, String label) {
        for (int i = 0; i < grid.size(); i++) {
            test.assertTrue(ItemStack.matches(menu.getInputGridSlots().get(i).getItem(), grid.get(i)), label + ": slot " + i);
        }
    }

    private static void setGrid(CraftingMenu menu, List<ItemStack> grid) {
        for (int i = 0; i < grid.size(); i++) menu.getInputGridSlots().get(i).set(grid.get(i).copy());
    }

    private static ArrayList<ItemStack> ring(Item planks, ItemStack center) {
        var grid = new ArrayList<>(Collections.nCopies(9, new ItemStack(planks, 2)));
        grid.set(4, center);
        return grid;
    }

    private static List<Item> otherPlanks(GameTestHelper test, String wood) {
        var others = new ArrayList<Item>();
        others.add(Items.OAK_PLANKS);
        for (var family : RECIPE_WOODS) {
            if (!family.equals(wood)) others.add(item(test, family + "_planks"));
        }
        return others;
    }

    private static Item center(String wood) {
        return wood.equals("plasmatic") ? Items.GOLD_INGOT : Items.CHEST;
    }

    private static Item item(GameTestHelper test, String name) {
        return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow(() -> test.assertionException("Missing item " + id(name)));
    }

    private static ResourceKey<Recipe<?>> recipe(String wood) {
        return ResourceKey.create(Registries.RECIPE, id(wood + "_chest"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }

    private static void inventory(GameTestHelper test, String wood) {
        var name = wood + "_chest";
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> test.assertionException("Missing block " + id));
        var item = BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> test.assertionException("Missing item " + id));
        test.assertTrue(item instanceof BlockItem bi && bi.getBlock() == block && block.asItem() == item, "same-ID BlockItem");
        var left = POS;
        var right = POS.east();
        var restored = POS.south();
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        var apples = new ItemStack(Items.APPLE, 2);
        var carrots = new ItemStack(Items.CARROT, 3);
        var key = "block.vampirebiomes." + name;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var direction : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                player.setYRot(direction.toYRot());
                var stack = new ItemStack(item, 2);
                test.setBlock(left.below(), Blocks.STONE);
                test.assertTrue(use(test, player, stack, left.below()), "place wood chest");
                test.assertBlockPresent(block, left);
                test.assertValueEqual(stack.getCount(), 1, "placement consumes exactly one item");
                test.assertValueEqual(test.getBlockState(left).getValue(BlockStateProperties.HORIZONTAL_FACING),
                        direction.getOpposite(), "front faces placing player");
                test.setBlock(left, Blocks.AIR);
            }
            for (var pos : List.of(left, right)) {
                test.setBlock(pos.below(), Blocks.STONE);
                test.assertTrue(use(test, player, new ItemStack(item), pos.below()), "place adjacent chest");
                test.assertBlockPresent(block, pos);
                var type = level.getBlockEntity(test.absolutePos(pos)).getType();
                test.assertValueEqual(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), id, "persistent family entity ID");
            }
            var stack = new ItemStack(item);
            test.assertTrue(stack.getHoverName().getContents() instanceof TranslatableContents label
                    && label.getKey().equals(key), "archive label key for item");
            deposit(test, player, open(test, player, left), 0, apples);
            player.closeContainer();
            deposit(test, player, open(test, player, right), 26, carrots);
            player.closeContainer();
            assertInventory(test, open(test, player, left), 0, apples);
            player.closeContainer();
            assertInventory(test, open(test, player, right), 26, carrots);
            player.closeContainer();

            var absolute = test.absolutePos(right);
            var target = test.absolutePos(restored);
            var template = new StructureTemplate();
            template.fillFromWorld(level, absolute, new Vec3i(1, 1, 1), false, List.of(Blocks.STRUCTURE_VOID));
            test.assertTrue(template.placeInWorld(level, target, target, new StructurePlaceSettings(),
                    level.getRandom(), Block.UPDATE_ALL), "native block entity save/load round trip");
            test.assertBlockState(restored, test.getBlockState(right));
            var menu = open(test, player, restored);
            assertInventory(test, menu, 26, carrots);
            menu.clicked(26, 0, ContainerInput.PICKUP, player);
            test.assertTrue(ItemStack.matches(menu.getCarried(), carrots) && menu.getSlot(26).getItem().isEmpty(),
                    "withdraw exactly the restored stack with no duplication");
            player.closeContainer();
            assertInventory(test, open(test, player, right), 26, carrots);
        } finally {
            player.closeContainer();
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void recover(GameTestHelper test, String wood) {
        var chest = item(test, wood + "_chest");
        var block = ((BlockItem) chest).getBlock();
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var area = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query is inside the fixture");
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(absolute)),
                "chest mining chunk is ready");
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(absolute.west(2)));
            test.setBlock(POS.below(), Blocks.STONE);
            test.assertTrue(use(test, player, new ItemStack(chest), POS.below()), "place chest for recovery");
            test.assertBlockPresent(block, POS);
            var menu = open(test, player, POS);
            deposit(test, player, menu, 26, new ItemStack(Items.CARROT, 25));
            player.getInventory().setItem(0, new ItemStack(Items.APPLE, 2));
            menu.clicked(0, 0, ContainerInput.SWAP, player);
            player.closeContainer();

            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
            test.assertTrue(player.gameMode.destroyBlock(absolute), "native Survival break");
            test.assertBlockPresent(Blocks.AIR, POS);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            var counts = new HashMap<Item, Integer>();
            for (var drop : drops) {
                var stack = drop.getItem();
                counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
            test.assertValueEqual(counts, Map.of(chest, 1, Items.CARROT, 25, Items.APPLE, 2),
                    "one empty chest item and all inventory contents exactly once");
            var recovered = drops.stream().map(ItemEntity::getItem).filter(stack -> stack.is(chest))
                    .findFirst().orElseThrow().copy();
            test.assertTrue(use(test, player, recovered, POS.below()), "replace the recovered chest item");
            assertInventory(test, open(test, player, POS), 0, ItemStack.EMPTY);
            drops.forEach(ItemEntity::discard);
        } finally {
            player.closeContainer();
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static ChestMenu open(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        test.assertTrue(use(test, player, ItemStack.EMPTY, pos), "native menu interaction at " + pos);
        if (!(player.containerMenu instanceof ChestMenu menu)) {
            throw test.assertionException("Expected native ChestMenu at " + pos);
        }
        test.assertValueEqual(menu.getContainer().getContainerSize(), 27, "one chest has 27 slots and never joins a neighbor");
        return menu;
    }

    private static void deposit(GameTestHelper test, ServerPlayer player, ChestMenu menu, int slot, ItemStack stack) {
        player.getInventory().setItem(0, stack.copy());
        menu.clicked(slot, 0, ContainerInput.SWAP, player);
        assertInventory(test, menu, slot, stack);
    }

    private static void assertInventory(GameTestHelper test, ChestMenu menu, int slot, ItemStack expected) {
        for (int i = 0; i < 27; i++) {
            test.assertTrue(ItemStack.matches(menu.getSlot(i).getItem(), i == slot ? expected : ItemStack.EMPTY),
                    "exact inventory at slot " + i);
        }
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos target) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var absolute = test.absolutePos(target);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(Direction.UP, 0.5), Direction.UP, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), stack, hand, hit).consumesAction();
    }
}
