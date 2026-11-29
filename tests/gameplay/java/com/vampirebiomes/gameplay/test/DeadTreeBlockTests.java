package com.vampirebiomes.gameplay.test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class DeadTreeBlockTests {
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private DeadTreeBlockTests() {
    }

    static void leaves(GameTestHelper test) {
        var leaves = registeredBlock(test, "dead_leaves");
        var natural = leaves.defaultBlockState();
        var persistent = flag(test, leaves, "persistent_bit");
        var placed = flag(test, leaves, "placed");
        var updated = flag(test, leaves, "updated_bit");
        test.assertFalse(natural.getValue(persistent), "natural leaves are persistent");
        test.assertFalse(natural.getValue(placed), "natural leaves are player placed");
        test.assertFalse(natural.getValue(updated), "natural leaves start updated");
        test.assertValueEqual(natural.getLightDampening(), 1, "leaf light dampening");

        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            test.setBlock(POS.below(), Blocks.STONE);
            var held = new ItemStack(leaves, 2);
            test.assertTrue(useOn(test, player, held, POS.below(), Direction.UP), "leaves did not place");
            var playerPlaced = natural.setValue(persistent, true).setValue(placed, true);
            test.assertBlockState(POS, playerPlaced);
            test.assertValueEqual(held.getCount(), 1, "leaf placement consumes one item");

            var activatedPlayerPlaced = playerPlaced.setValue(updated, true);
            test.setBlock(POS, activatedPlayerPlaced);
            randomTick(test);
            test.assertBlockState(POS, activatedPlayerPlaced);
            test.setBlock(POS, natural);
            randomTick(test);
            test.assertBlockState(POS, natural);

            var activatedNatural = natural.setValue(updated, true);
            test.setBlock(POS, activatedNatural);
            test.assertTrue(test.getBlockState(POS).isRandomlyTicking(), "activated leaves must receive random ticks");
            test.setBlock(POS.east(), Blocks.OAK_LOG);
            randomTick(test);
            test.assertBlockState(POS, activatedNatural);
            test.setBlock(POS.east(), Blocks.AIR);
            randomTick(test);
            test.assertBlockPresent(Blocks.AIR, POS);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void sideFlower(GameTestHelper test) {
        var flower = registeredBlock(test, "dead_side_flower");
        var faceProperty = flower.getStateDefinition().getProperty("block_face");
        test.assertTrue(faceProperty != null, "dead side flower missing block_face");
        test.assertTrue(flower.defaultBlockState().getValue(faceProperty) instanceof Direction face
                && face.getAxis().isHorizontal(), "default flower face must be horizontal");
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            prepare(test, player);
            for (var face : Direction.values()) {
                var support = POS.relative(face.getOpposite());
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(support, Blocks.STONE);
                var held = new ItemStack(flower, 2);
                boolean placed = useOn(test, player, held, support, face);
                if (face.getAxis() == Direction.Axis.Y) {
                    test.assertFalse(placed, "flower accepted forbidden face " + face);
                    test.assertBlockPresent(Blocks.AIR, POS);
                    test.assertValueEqual(held.getCount(), 2, "rejected placement preserves stack");
                } else {
                    test.assertTrue(placed, "flower rejected supported face " + face);
                    test.assertBlockPresent(flower, POS);
                    test.assertValueEqual(held.getCount(), 1, "flower placement consumes one item");
                    var state = test.getBlockState(POS);
                    var absolute = test.absolutePos(POS);
                    test.assertValueEqual(state.getValue(faceProperty), face, "flower clicked face");
                    test.assertTrue(state.getCollisionShape(level, absolute).isEmpty(), "flower collides on " + face);
                    // Job 155: north base selection is [-8,0,-2] with size [16,16,10], rotated per face.
                    var expected = switch (face) {
                        case NORTH -> new AABB(0, 0, 6 / 16.0, 1, 1, 1);
                        case SOUTH -> new AABB(0, 0, 0, 1, 1, 10 / 16.0);
                        case EAST -> new AABB(0, 0, 0, 10 / 16.0, 1, 1);
                        case WEST -> new AABB(6 / 16.0, 0, 0, 1, 1, 1);
                        default -> throw new AssertionError(face);
                    };
                    test.assertValueEqual(state.getShape(level, absolute).bounds(), expected, "flower selection on " + face);
                }
                test.assertBlockPresent(Blocks.STONE, support);
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(support, Blocks.AIR);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void prepare(GameTestHelper test, ServerPlayer player) {
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
    }

    private static boolean useOn(GameTestHelper test, ServerPlayer player, ItemStack held, BlockPos support, Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, held);
        var absolute = test.absolutePos(support);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        return player.gameMode.useItemOn(player, test.getLevel(), held, hand, hit).consumesAction();
    }

    private static void randomTick(GameTestHelper test) {
        var level = test.getLevel();
        test.getBlockState(POS).randomTick(level, test.absolutePos(POS), level.getRandom());
    }

    private static Block registeredBlock(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                id + " block/item mapping");
        return block;
    }

    private static BooleanProperty flag(GameTestHelper test, Block block, String name) {
        if (block.getStateDefinition().getProperty(name) instanceof BooleanProperty property) {
            return property;
        }
        throw test.assertionException(block + " missing boolean " + name);
    }
}
