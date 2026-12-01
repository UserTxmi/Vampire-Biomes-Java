package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class NativeWoodDoorTests implements ModInitializer {
    private static final Identifier FUNCTION = Identifier.fromNamespaceAndPath("vampirebiomes", "port_native_wood_doors");
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final List<String> FAMILIES = List.of("dead", "profane", "plasmatic");
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, FUNCTION, NativeWoodDoorTests::doors);
    }

    private static void doors(GameTestHelper test) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            for (int i = 0; i < FAMILIES.size(); ++i) {
                String name = FAMILIES.get(i) + "_door";
                var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
                var block = block(test, FAMILIES.get(i));
                var partner = block(test, FAMILIES.get((i + 1) % FAMILIES.size()));
                var item = BuiltInRegistries.ITEM.getOptional(id)
                        .orElseThrow(() -> test.assertionException("Missing Door BlockItem: " + id));
                test.assertTrue(item instanceof BlockItem && ((BlockItem) item).getBlock() == block && block.asItem() == item,
                        "Expected native BlockItem for " + id);
                test.assertValueEqual(block.getStateDefinition().getPossibleStates().size(), 64, "native door state count");

                for (var facing : FACINGS) {
                    var adjacent = POS.relative(facing.getCounterClockWise());
                    clear(test, POS);
                    clear(test, adjacent);
                    test.setBlock(POS.below(), Blocks.STONE);
                    test.setBlock(adjacent.below(), Blocks.STONE);
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.relative(facing.getOpposite(), 2))));
                    player.setYRot(facing.toYRot());

                    // A solid obstruction cannot consume the item or leave an orphan half.
                    test.setBlock(POS.above(), Blocks.STONE);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
                    test.assertFalse(place(test, player), "obstructed upper half");
                    test.assertValueEqual(player.getMainHandItem().getCount(), 2, "rejected item count");
                    test.assertBlockPresent(Blocks.AIR, POS);
                    test.assertBlockPresent(Blocks.STONE, POS.above());
                    test.setBlock(POS.above(), Blocks.AIR);
                    checkDoor(test, player, block, facing, DoorHingeSide.RIGHT);

                    // Distinct family, matching source custom-door tag behavior.
                    setPair(test, adjacent, partner, facing, DoorHingeSide.RIGHT);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
                    checkDoor(test, player, block, facing, DoorHingeSide.LEFT);
                    checkPair(test, adjacent, partner, facing, DoorHingeSide.RIGHT, false);

                    setPair(test, adjacent, partner, facing, DoorHingeSide.LEFT);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
                    checkDoor(test, player, block, facing, DoorHingeSide.RIGHT);
                    clear(test, adjacent);
                    setPair(test, adjacent, Blocks.OAK_DOOR, facing, DoorHingeSide.LEFT);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 2));
                    checkDoor(test, player, block, facing, DoorHingeSide.LEFT);
                    clear(test, adjacent);
                }
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static DoorBlock block(GameTestHelper test, String family) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", family + "_door");
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException("Missing native door: " + id));
        test.assertTrue(block instanceof DoorBlock, "Expected native DoorBlock for " + id);
        return (DoorBlock) block;
    }

    private static void checkDoor(GameTestHelper test, ServerPlayer player, Block block, Direction facing, DoorHingeSide hinge) {
        test.assertTrue(place(test, player), "Survival door placement");
        test.assertValueEqual(player.getMainHandItem().getCount(), 1, "exact placement consumption");
        checkPair(test, POS, block, facing, hinge, false);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var front = facing.getOpposite();
        test.assertTrue(use(test, player, POS.above(), front), "open via upper half");
        checkPair(test, POS, block, facing, hinge, true);
        test.assertTrue(use(test, player, POS, front), "close via lower half");
        checkPair(test, POS, block, facing, hinge, false);
        clear(test, POS);
    }

    private static void checkPair(GameTestHelper test, BlockPos bottom, Block block, Direction facing, DoorHingeSide hinge, boolean open) {
        for (var half : DoubleBlockHalf.values()) {
            var pos = half == DoubleBlockHalf.LOWER ? bottom : bottom.above();
            test.assertBlockPresent(block, pos);
            var actual = test.getBlockState(pos);
            test.assertValueEqual(actual.getValue(DoorBlock.HALF), half, "native half");
            test.assertValueEqual(actual.getValue(DoorBlock.FACING), facing, "physical facing");
            test.assertValueEqual(actual.getValue(DoorBlock.HINGE), hinge, "source-backed hinge");
            test.assertValueEqual(actual.getValue(DoorBlock.OPEN), open, "synced open state");
            test.assertFalse(actual.getValue(DoorBlock.POWERED), "unpowered fixture");
            var oak = pose(Blocks.OAK_DOOR.defaultBlockState(), facing, hinge, half, open);
            var level = test.getLevel();
            var absolute = test.absolutePos(pos);
            test.assertValueEqual(actual.getShape(level, absolute).bounds(), oak.getShape(level, absolute).bounds(), "native outline");
            test.assertValueEqual(actual.getCollisionShape(level, absolute).bounds(), oak.getCollisionShape(level, absolute).bounds(), "native collision");
        }
    }

    private static BlockState pose(BlockState state, Direction facing, DoorHingeSide hinge, DoubleBlockHalf half, boolean open) {
        return state.setValue(DoorBlock.FACING, facing).setValue(DoorBlock.HINGE, hinge)
                .setValue(DoorBlock.HALF, half).setValue(DoorBlock.OPEN, open);
    }

    private static void setPair(GameTestHelper test, BlockPos bottom, Block block, Direction facing, DoorHingeSide hinge) {
        var state = block.defaultBlockState();
        test.setBlock(bottom, pose(state, facing, hinge, DoubleBlockHalf.LOWER, false));
        test.setBlock(bottom.above(), pose(state, facing, hinge, DoubleBlockHalf.UPPER, false));
    }

    private static void clear(GameTestHelper test, BlockPos bottom) {
        test.setBlock(bottom, Blocks.AIR);
        test.setBlock(bottom.above(), Blocks.AIR);
    }

    private static boolean place(GameTestHelper test, ServerPlayer player) {
        return use(test, player, POS.below(), Direction.UP);
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, BlockPos clicked, Direction face) {
        var pos = test.absolutePos(clicked);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit).consumesAction();
    }
}
