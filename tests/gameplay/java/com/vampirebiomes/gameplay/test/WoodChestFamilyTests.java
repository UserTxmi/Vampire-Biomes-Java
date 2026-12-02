package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class WoodChestFamilyTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 4, 8);
    private static final List<String> WOODS = List.of("dead", "plasmatic");

    @Override
    public void onInitialize() {
        for (var wood : WOODS) {
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_wood_chest_" + wood),
                    test -> inventory(test, wood));
        }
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
