package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class NativeTrapdoorTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 4, 8);
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_native_trapdoors"), NativeTrapdoorTests::trapdoors);
    }

    private static void trapdoors(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            for (String wood : List.of("dead", "profane", "plasmatic")) {
                var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", wood + "_trapdoor");
                var block = BuiltInRegistries.BLOCK.getOptional(id)
                        .orElseThrow(() -> test.assertionException("Missing trapdoor " + id));
                var item = BuiltInRegistries.ITEM.getOptional(id)
                        .orElseThrow(() -> test.assertionException("Missing trapdoor item " + id));
                test.assertTrue(block instanceof TrapDoorBlock, id + ": expected native TrapDoorBlock");
                test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                        id + ": expected matching BlockItem");
                var itemStack = new ItemStack(item);
                test.assertValueEqual(itemStack.getMaxStackSize(), 64, id + ": source stack limit");
                String keySuffix = id.getNamespace() + "." + id.getPath();
                test.assertTrue(block.getName().getContents() instanceof TranslatableContents blockName
                        && blockName.getKey().equals("block." + keySuffix), id + ": block translation key");
                test.assertTrue(itemStack.getHoverName().getContents() instanceof TranslatableContents itemName
                        && itemName.getKey().equals("item." + keySuffix), id + ": item translation key");
                for (var facing : FACINGS) {
                    // Side attachment: native facing is the clicked face, opposite the source plate side.
                    var support = POS.relative(facing.getOpposite());
                    test.setBlock(support, Blocks.STONE);
                    player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.relative(facing, 2))));
                    for (var half : Half.values()) {
                        test.setBlock(POS, Blocks.AIR);
                        var stack = new ItemStack(item, 2);
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        double height = half == Half.TOP ? 0.75 : 0.25;
                        test.assertTrue(use(test, player, support, facing, height), id + ": side placement rejected");
                        test.assertValueEqual(stack.getCount(), 1, id + ": successful placement consumes one");
                        checkPose(test, block, facing, half, false);
                        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        test.assertTrue(use(test, player, POS, Direction.UP, half == Half.TOP ? 1 : 3 / 16.0),
                                id + ": manual opening rejected");
                        checkPose(test, block, facing, half, true);
                        var absolute = test.absolutePos(POS);
                        var insideFace = Vec3.atCenterOf(absolute).relative(facing.getOpposite(), 5 / 16.0);
                        test.assertTrue(useAt(test, player, absolute, facing, insideFace),
                                id + ": manual closing rejected");
                        checkPose(test, block, facing, half, false);
                        test.assertBlockPresent(Blocks.STONE, support);
                    }
                    test.setBlock(POS, Blocks.AIR);
                    test.setBlock(support, Blocks.AIR);
                }
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void checkPose(GameTestHelper test, Block block, Direction facing, Half half, boolean open) {
        test.assertBlockPresent(block, POS);
        var state = test.getBlockState(POS);
        var label = block + " " + facing + " " + half + " open=" + open;
        test.assertValueEqual(state.getValue(TrapDoorBlock.FACING), facing, label + ": facing");
        test.assertValueEqual(state.getValue(TrapDoorBlock.HALF), half, label + ": half");
        test.assertValueEqual(state.getValue(TrapDoorBlock.OPEN), open, label + ": open");
        test.assertFalse(state.getValue(TrapDoorBlock.POWERED) || state.getValue(TrapDoorBlock.WATERLOGGED),
                label + ": dry and unpowered fixture");
        var oak = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.FACING, facing)
                .setValue(TrapDoorBlock.HALF, half).setValue(TrapDoorBlock.OPEN, open);
        var level = test.getLevel();
        var pos = test.absolutePos(POS);
        var outline = state.getShape(level, pos).bounds();
        var collision = state.getCollisionShape(level, pos).bounds();
        test.assertValueEqual(outline, oak.getShape(level, pos).bounds(), label + ": oak outline");
        test.assertValueEqual(collision, oak.getCollisionShape(level, pos).bounds(), label + ": oak collision");
        // The archived rotated 3px plate occupies the opposite horizontal side
        // from the Java facing; open top and bottom use the same slab bounds.
        AABB source = open ? switch (facing) {
            case NORTH -> new AABB(0, 0, 13 / 16.0, 1, 1, 1);
            case SOUTH -> new AABB(0, 0, 0, 1, 1, 3 / 16.0);
            case EAST -> new AABB(0, 0, 0, 3 / 16.0, 1, 1);
            case WEST -> new AABB(13 / 16.0, 0, 0, 1, 1, 1);
            default -> throw new AssertionError("Not a horizontal facing: " + facing);
        } : half == Half.TOP ? new AABB(0, 13 / 16.0, 0, 1, 1, 1) : new AABB(0, 0, 0, 1, 3 / 16.0, 1);
        test.assertValueEqual(outline, source, label + ": source plate side and thickness");
        test.assertValueEqual(collision, source, label + ": collision occupies the source plate");
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, BlockPos target, Direction face, double height) {
        var pos = test.absolutePos(target);
        var point = Vec3.atBottomCenterOf(pos).add(0, height, 0);
        if (face.getAxis().isHorizontal()) point = point.relative(face, 0.5);
        return useAt(test, player, pos, face, point);
    }

    private static boolean useAt(GameTestHelper test, ServerPlayer player, BlockPos pos, Direction face, Vec3 point) {
        var hit = new BlockHitResult(point, face, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction();
    }
}
