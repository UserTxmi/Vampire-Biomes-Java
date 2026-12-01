package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

public final class PlasmaticStairParityTests implements ModInitializer {
    private static final Identifier STAIR = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_bricks_stair");
    private static final BlockPos CENTER = new BlockPos(9, 3, 9);
    private static final double EPSILON = 1e-6;

    @Override
    public void onInitialize() {
        register("voxels", PlasmaticStairParityTests::voxels);
        register("movement", PlasmaticStairParityTests::movement);
        register("saved_states", PlasmaticStairParityTests::savedStates);
    }

    private static void register(String suffix, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasmatic_stair_parity_" + suffix), test);
    }

    private static Block ported(GameTestHelper test) {
        return BuiltInRegistries.BLOCK.getOptional(STAIR)
                .orElseThrow(() -> test.assertionException("Missing block " + STAIR));
    }

    private static void voxels(GameTestHelper test) {
        var stair = ported(test);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(CENTER.below(2))));
        var level = test.getLevel();
        var pos = test.absolutePos(CENTER);
        var context = CollisionContext.of(player);
        var outlineDifferences = new ArrayList<String>();
        var collisionDifferences = new ArrayList<String>();
        for (var facing : Direction.Plane.HORIZONTAL) {
            for (var half : Half.values()) {
                for (var shape : StairsShape.values()) {
                    placeAndShape(test, player, Blocks.STONE_STAIRS, facing, half, shape);
                    var vanilla = test.getBlockState(CENTER);
                    var expectedCollision = vanilla.getCollisionShape(level, pos, context);
                    var expectedOutline = vanilla.getShape(level, pos, context);
                    placeAndShape(test, player, stair, facing, half, shape);
                    var actual = test.getBlockState(CENTER);
                    var actualOutline = actual.getShape(level, pos, context);
                    var actualCollision = actual.getCollisionShape(level, pos, context);
                    String state = facing + "/" + half + "/" + shape;
                    // Compare occupied space, not bounding-box ordering or decomposition.
                    if (Shapes.joinIsNotEmpty(expectedOutline, actualOutline, BooleanOp.NOT_SAME)) {
                        outlineDifferences.add(state + ": stone=" + expectedOutline.toAabbs()
                                + ", port=" + actualOutline.toAabbs());
                    }
                    if (Shapes.joinIsNotEmpty(expectedCollision, actualCollision, BooleanOp.NOT_SAME)) {
                        collisionDifferences.add(state + ": stone=" + expectedCollision.toAabbs()
                                + ", port=" + actualCollision.toAabbs());
                    }
                }
            }
        }
        test.assertTrue(outlineDifferences.isEmpty() && collisionDifferences.isEmpty(),
                "Selection: " + differences(outlineDifferences, 40)
                        + "; collision: " + differences(collisionDifferences, 40));
        test.succeed();
    }

    private static void placeAndShape(GameTestHelper test, Player player, Block block, Direction facing,
                                      Half half, StairsShape shape) {
        test.setBlock(CENTER, Blocks.AIR);
        for (var direction : Direction.Plane.HORIZONTAL) {
            test.setBlock(CENTER.relative(direction), Blocks.AIR);
        }
        var face = half == Half.BOTTOM ? Direction.UP : Direction.DOWN;
        var support = CENTER.relative(face.getOpposite());
        test.setBlock(support, Blocks.STONE);
        var worldFacing = test.getTestRotation().rotate(facing);
        player.setYRot(worldFacing.toYRot());
        var held = new ItemStack(block);
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, held);
        var absoluteSupport = test.absolutePos(support);
        var hit = new BlockHitResult(Vec3.atCenterOf(absoluteSupport).relative(face, 0.5), face, absoluteSupport, false);
        test.assertTrue(held.useOn(new UseOnContext(player, hand, hit)).consumesAction(),
                block + " could not place " + facing + "/" + half);
        test.assertTrue(held.isEmpty(), block + " placement did not consume the stair");
        var straight = block.defaultBlockState().setValue(StairBlock.FACING, worldFacing).setValue(StairBlock.HALF, half)
                .setValue(StairBlock.SHAPE, StairsShape.STRAIGHT).setValue(StairBlock.WATERLOGGED, false);
        test.assertBlockState(CENTER, straight);

        if (shape != StairsShape.STRAIGHT) {
            boolean inner = shape == StairsShape.INNER_LEFT || shape == StairsShape.INNER_RIGHT;
            boolean left = shape == StairsShape.INNER_LEFT || shape == StairsShape.OUTER_LEFT;
            var neighbor = CENTER.relative(inner ? facing.getOpposite() : facing);
            test.setBlock(neighbor, straight.setValue(StairBlock.FACING,
                    left ? worldFacing.getCounterClockWise() : worldFacing.getClockWise()));
            test.assertBlockState(CENTER, straight.setValue(StairBlock.SHAPE, shape));
        }
    }

    private static void movement(GameTestHelper test) {
        var stair = ported(test);
        var ascentMismatches = new ArrayList<String>();
        var descentMismatches = new ArrayList<String>();
        for (var uphill : Direction.Plane.HORIZONTAL) {
            for (boolean ascending : new boolean[]{true, false}) {
                var vanilla = walk(test, Blocks.STONE_STAIRS, uphill, ascending);
                var actual = walk(test, stair, uphill, ascending);
                test.assertTrue(vanilla.reached() && (!ascending || vanilla.treads() == 3),
                        "Stone stair control did not complete " + uphill + (ascending ? " ascent: " : " descent: ")
                                + vanilla.last());
                if (!vanilla.equals(actual)) {
                    int first = 0;
                    while (first < Math.min(vanilla.frames().size(), actual.frames().size())
                            && vanilla.frames().get(first).equals(actual.frames().get(first))) {
                        first++;
                    }
                    (ascending ? ascentMismatches : descentMismatches).add(uphill + ", first differing frame "
                            + (first + 1) + ": stone=" + vanilla.at(first) + ", port=" + actual.at(first)
                            + "; landing stone=" + vanilla.last() + ", port=" + actual.last()
                            + "; port reached=" + actual.reached());
                }
                for (int i = -2; i <= 3; i++) {
                    for (int y = -1; y <= 1; y++) {
                        test.setBlock(CENTER.relative(uphill, i).offset(0, y, 0), Blocks.AIR);
                    }
                }
            }
        }
        test.assertTrue(ascentMismatches.isEmpty() && descentMismatches.isEmpty(),
                "Jump-free player travel; ascent: " + differences(ascentMismatches, 4)
                        + "; descent: " + differences(descentMismatches, 4));
        test.succeed();
    }

    private static Walk walk(GameTestHelper test, Block block, Direction uphill, boolean ascending) {
        // Two native stairs between solid landings; only the stair material changes between runs.
        for (int i = -2; i <= 3; i++) {
            var pos = CENTER.relative(uphill, i);
            test.setBlock(pos.below(), Blocks.STONE);
            if (i >= 1) test.setBlock(pos, Blocks.STONE);
            if (i >= 2) test.setBlock(pos.above(), Blocks.STONE);
        }
        var straight = block.defaultBlockState().setValue(StairBlock.FACING, test.getTestRotation().rotate(uphill));
        test.setBlock(CENTER, straight);
        test.setBlock(CENTER.relative(uphill).above(), straight);
        var low = CENTER.relative(uphill.getOpposite());
        var high = CENTER.relative(uphill, 2).above(2);
        var start = test.absolutePos(ascending ? low : high);
        var goal = test.absolutePos(ascending ? high : low);
        var direction = ascending ? uphill : uphill.getOpposite();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atBottomCenterOf(start));
        player.setYRot(test.getTestRotation().rotate(direction).toYRot());
        player.setJumping(false);
        // Establish support with native gravity, not by forcing the on-ground flag during travel.
        player.travel(Vec3.ZERO);
        player.travel(Vec3.ZERO);
        test.assertTrue(player.onGround() && Math.abs(player.getY() - start.getY()) < EPSILON,
                block + " player did not start grounded on the landing");
        var frames = new ArrayList<Frame>();
        int treads = 0;
        for (int i = 0; i < 50; i++) {
            player.travel(new Vec3(0, 0, 0.98));
            var position = player.position().subtract(Vec3.atBottomCenterOf(start));
            frames.add(new Frame(position, player.onGround()));
            var feet = player.blockPosition();
            double y = player.getY() - test.absolutePos(CENTER).getY();
            if (player.onGround()) {
                if (Math.abs(y - 0.5) < EPSILON) treads |= 1;
                if (Math.abs(y - 1.5) < EPSILON) treads |= 2;
                if (feet.equals(goal) && Math.abs(player.getY() - goal.getY()) < EPSILON) {
                    return new Walk(frames, true, treads);
                }
            }
        }
        return new Walk(frames, false, treads);
    }

    private static void savedStates(GameTestHelper test) {
        var stair = ported(test);
        var blocks = test.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
        test.assertValueEqual(stair.getStateDefinition().getPossibleStates().size(), 80, "saved stair state count");
        for (var facing : Direction.Plane.HORIZONTAL) {
            for (var half : Half.values()) {
                for (var shape : StairsShape.values()) {
                    for (boolean wet : new boolean[]{false, true}) {
                        var properties = new CompoundTag();
                        properties.putString("facing", facing.getSerializedName());
                        properties.putString("half", half.getSerializedName());
                        properties.putString("shape", shape.getSerializedName());
                        properties.putString("waterlogged", Boolean.toString(wet));
                        var saved = new CompoundTag();
                        saved.putString("id", STAIR.toString());
                        saved.put("properties", properties);
                        var expected = stair.defaultBlockState().setValue(StairBlock.FACING, facing)
                                .setValue(StairBlock.HALF, half).setValue(StairBlock.SHAPE, shape)
                                .setValue(StairBlock.WATERLOGGED, wet);
                        test.assertValueEqual(NbtUtils.readBlockState(blocks, saved), expected, "load " + saved);
                        test.assertValueEqual(NbtUtils.writeBlockState(expected), saved, "save " + expected);
                    }
                }
            }
        }
        test.succeed();
    }

    private static String differences(List<String> mismatches, int total) {
        return mismatches.size() + "/" + total + " differ"
                + (mismatches.isEmpty() ? "" : ": " + mismatches.getFirst());
    }

    private record Frame(Vec3 offset, boolean grounded) {}

    private record Walk(List<Frame> frames, boolean reached, int treads) {
        Frame at(int index) { return index < frames.size() ? frames.get(index) : null; }
        Frame last() { return frames.getLast(); }
    }
}
