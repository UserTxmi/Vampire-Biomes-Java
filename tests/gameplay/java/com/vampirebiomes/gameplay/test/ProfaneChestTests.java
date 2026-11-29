package com.vampirebiomes.gameplay.test;

import java.util.HashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ProfaneChestTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_chest");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private ProfaneChestTests() {
    }

    static void facing(GameTestHelper test) {
        var item = item(test);
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            // Native chest fronts face the placer; the source saves retain four cardinal directions.
            for (var direction : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                player.setYRot(direction.toYRot());
                test.setBlock(POS, Blocks.AIR);
                place(test, player, item, POS);
                var state = test.getBlockState(POS);
                test.assertTrue(state.hasProperty(BlockStateProperties.HORIZONTAL_FACING), "chest missing horizontal facing");
                test.assertValueEqual(state.getValue(BlockStateProperties.HORIZONTAL_FACING), direction.getOpposite(),
                        "chest front faces the placing player");
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void inventory(GameTestHelper test) {
        var item = item(test);
        var otherPos = POS.east();
        var level = test.getLevel();
        var first = test.makeMockServerPlayerInLevel();
        var second = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, first);
            prepare(test, second);
            first.setYRot(0);
            place(test, first, item, POS);
            place(test, first, item, otherPos);
            var left = open(test, first, POS);
            deposit(test, first, left, new ItemStack(Items.APPLE, 2));
            first.closeContainer();

            var right = open(test, first, otherPos);
            deposit(test, first, right, new ItemStack(Items.CARROT, 3));
            first.closeContainer();

            // Reopening after the adjoining chest was changed proves independent inventories.
            left = open(test, second, POS);
            assertStack(test, left.getSlot(0).getItem(), Items.APPLE, 2);
            left.clicked(0, 0, ContainerInput.PICKUP, second);
            assertStack(test, left.getCarried(), Items.APPLE, 2);
            test.assertTrue(left.getSlot(0).getItem().isEmpty(), "withdrawal leaves a duplicate apple stack");
            second.closeContainer();
            test.assertValueEqual(count(second, Items.APPLE), 2, "withdrawn apples return to the second player's inventory");

            right = open(test, second, otherPos);
            assertStack(test, right.getSlot(0).getItem(), Items.CARROT, 3);
            second.closeContainer();
            left = open(test, second, POS);
            test.assertTrue(left.getSlot(0).getItem().isEmpty(), "withdrawn stack reappeared on reopen");
            second.closeContainer();
        } finally {
            level.getServer().getPlayerList().remove(second);
            level.getServer().getPlayerList().remove(first);
        }
        test.succeed();
    }

    static void roundTrip(GameTestHelper test) {
        var item = item(test);
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var area = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "chest drop query inside fixture");
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(absolute)),
                "chest mining chunk is not ready");
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            place(test, player, item, POS);
            var menu = open(test, player, POS);
            deposit(test, player, menu, new ItemStack(Items.CARROT, 3));
            var contents = new HashMap<Item, Integer>();
            for (int slot = 0; slot < menu.getContainer().getContainerSize(); slot++) {
                var stored = menu.getSlot(slot).getItem();
                if (!stored.isEmpty()) contents.merge(stored.getItem(), stored.getCount(), Integer::sum);
            }
            player.closeContainer();

            // Capture through the native structure API, then remove the original through Survival mining.
            // This exercises block-entity data transfer without saving or restarting the shared test world.
            var snapshot = new StructureTemplate();
            snapshot.fillFromWorld(level, absolute, new Vec3i(1, 1, 1), false, java.util.List.of(Blocks.STRUCTURE_VOID));
            var state = test.getBlockState(POS);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
            test.assertTrue(player.gameMode.destroyBlock(absolute), "filled chest did not break");
            test.assertBlockPresent(Blocks.AIR, POS);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            var expectedDrops = new HashMap<>(contents);
            expectedDrops.merge(item, 1, Integer::sum);
            var actualDrops = new HashMap<Item, Integer>();
            for (var drop : drops) {
                var stack = drop.getItem();
                actualDrops.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
            test.assertValueEqual(actualDrops, expectedDrops, "breaking drops the chest and its contents exactly once");
            drops.forEach(ItemEntity::discard);

            test.assertTrue(snapshot.placeInWorld(level, absolute, absolute, new StructurePlaceSettings(),
                    level.getRandom(), Block.UPDATE_ALL), "captured chest could not be restored");
            test.assertBlockState(POS, state);
            var restored = open(test, player, POS);
            assertStack(test, restored.getSlot(0).getItem(), Items.CARROT, 3);
            var restoredContents = new HashMap<Item, Integer>();
            for (int slot = 0; slot < restored.getContainer().getContainerSize(); slot++) {
                var stored = restored.getSlot(slot).getItem();
                if (!stored.isEmpty()) restoredContents.merge(stored.getItem(), stored.getCount(), Integer::sum);
            }
            test.assertValueEqual(restoredContents, contents, "block-entity round trip preserves inventory totals");
        } finally {
            player.closeContainer();
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void deposit(GameTestHelper test, ServerPlayer player, ChestMenu menu, ItemStack stack) {
        // Do not assume an empty source chest: swap in a known stack, retaining any prior contents.
        int inventorySlot = 0;
        player.getInventory().setItem(inventorySlot, stack);
        menu.clicked(0, inventorySlot, ContainerInput.SWAP, player);
        assertStack(test, menu.getSlot(0).getItem(), stack.getItem(), stack.getCount());
    }

    private static ChestMenu open(GameTestHelper test, ServerPlayer player, BlockPos pos) {
        test.assertTrue(use(test, player, ItemStack.EMPTY, pos), "empty hand did not open chest at " + pos);
        if (!(player.containerMenu instanceof ChestMenu menu)) {
            throw test.assertionException("expected native chest menu at " + pos);
        }
        test.assertValueEqual(menu.getContainer().getContainerSize(), 27, "one chest exposes 27 independent slots");
        return menu;
    }

    private static void place(GameTestHelper test, ServerPlayer player, BlockItem item, BlockPos pos) {
        test.setBlock(pos.below(), Blocks.STONE);
        var stack = new ItemStack(item, 2);
        test.assertTrue(use(test, player, stack, pos.below()), "could not place Profane Chest at " + pos);
        test.assertBlockPresent(item.getBlock(), pos);
        test.assertValueEqual(stack.getCount(), 1, "placement consumes one chest");
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos pos) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var absolute = test.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(Direction.UP, 0.5), Direction.UP, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), stack, hand, hit).consumesAction();
    }

    private static void prepare(GameTestHelper test, ServerPlayer player) {
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
    }

    private static BlockItem item(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        if (!(item instanceof BlockItem blockItem) || blockItem.getBlock() != block || block.asItem() != item) {
            throw test.assertionException(ID + " block/item mapping");
        }
        return blockItem;
    }

    private static void assertStack(GameTestHelper test, ItemStack stack, Item item, int count) {
        test.assertTrue(stack.is(item), "expected " + item + ", got " + stack);
        test.assertValueEqual(stack.getCount(), count, "stack count for " + item);
    }

    private static int count(ServerPlayer player, Item item) {
        var inventory = player.getInventory();
        int total = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
