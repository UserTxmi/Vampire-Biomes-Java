package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

public final class BoneRibsPlacementTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "bone_ribs");
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final List<Direction> HORIZONTAL = List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_placement"), BoneRibsPlacementTests::placement);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_wrong_face"), BoneRibsPlacementTests::wrongFace);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_states"), BoneRibsPlacementTests::states);
    }

    private static void placement(GameTestHelper test) {
        var block = block(test);
        var held = stack(test, HORIZONTAL.size() + 1);
        var player = survivalPlayer(test, held);
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var box = Block.box(0, 0, 0, 16, 10.5, 16);
        try {
            for (var direction : HORIZONTAL) {
                // No Bedrock support block list: also use a bottom slab with a non-sturdy UP face.
                var support = direction == Direction.EAST ? Blocks.STONE_SLAB : Blocks.STONE;
                test.setBlock(POS.below(), support);
                test.setBlock(POS, Blocks.AIR);
                player.setYRot(direction.toYRot());
                int before = held.getCount();
                double hitHeight = support == Blocks.STONE_SLAB ? 0.0 : 0.5;
                test.assertTrue(use(test, player, POS.below(), Direction.UP, hitHeight), "UP placement failed facing " + direction);
                test.assertBlockPresent(block, POS);
                test.assertBlockPresent(support, POS.below());
                test.assertValueEqual(held.getCount(), before - 1, "Survival consumes exactly one Bone Ribs");
                var state = test.getBlockState(POS);
                test.assertValueEqual(state.getValue(BlockStateProperties.HORIZONTAL_FACING), direction,
                        "Bone Ribs uses the player's direction, not its opposite");
                test.assertTrue(!Shapes.joinIsNotEmpty(state.getShape(level, absolute), box, BooleanOp.NOT_SAME),
                        "Selection must occupy exactly 16 x 10.5 x 16 model pixels");
                test.assertTrue(!Shapes.joinIsNotEmpty(state.getCollisionShape(level, absolute), box, BooleanOp.NOT_SAME),
                        "Collision must occupy exactly 16 x 10.5 x 16 model pixels");
                test.assertTrue(!state.canOcclude(), "Partial Bone Ribs must not cull neighboring faces");
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.assertTrue(Blocks.STONE.defaultBlockState().canOcclude(), "Stone retains its normal render occlusion");
        test.succeed();
    }

    private static void wrongFace(GameTestHelper test) {
        var held = stack(test, 2);
        var player = survivalPlayer(test, held);
        try {
            // Even with a valid support below the target, the clicked face itself must be UP.
            test.setBlock(POS.below(), Blocks.STONE);
            for (var face : List.of(Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)) {
                var clicked = POS.relative(face.getOpposite());
                test.setBlock(clicked, Blocks.STONE);
                test.assertBlockPresent(Blocks.AIR, POS);
                test.assertTrue(!use(test, player, clicked, face, 0.5), "Unexpected success from " + face);
                test.assertBlockPresent(Blocks.AIR, POS);
                test.assertBlockPresent(Blocks.STONE, clicked);
                test.assertBlockPresent(Blocks.STONE, POS.below());
                test.assertTrue(ItemStack.matches(player.getMainHandItem(), held.copyWithCount(2)),
                        "Rejected placement must preserve the held stack: " + face);
                test.setBlock(clicked, Blocks.AIR);
            }
            test.assertTrue(use(test, player, POS.below(), Direction.UP, 0.5), "UP control after rejected faces");
            test.assertValueEqual(player.getMainHandItem().getCount(), 1, "UP control consumes one Bone Ribs");
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void states(GameTestHelper test) {
        var block = block(test);
        var stack = stack(test, 1);
        test.assertTrue(stack.getItem() instanceof BlockItem placer && placer.getBlock() == block && block.asItem() == placer,
                "Source item replaces the implicit block item with a placer for the same ID");
        test.assertValueEqual(stack.getMaxStackSize(), 64, "source stack limit");
        test.assertTrue(block.getName().getContents() instanceof TranslatableContents name
                && name.getKey().equals("block.bg_vampirebiome.bone_ribs"), "source block display key");
        test.assertTrue(stack.getHoverName().getContents() instanceof TranslatableContents name
                && name.getKey().equals("item.bg_vampirebiome.bone_ribs"), "source item display key");
        test.assertValueEqual(block.getExplosionResistance(), 0.1F, "source explosion resistance");
        test.assertValueEqual(block.getStateDefinition().getPossibleStates().size(), 4, "four cardinal states only");
        var blocks = test.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
        for (var direction : HORIZONTAL) {
            var state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
            test.setBlock(POS, state);
            test.assertValueEqual(state.getDestroySpeed(test.getLevel(), test.absolutePos(POS)), 0.1F,
                    "Java hardness mapped from source destroy time (not a timing assertion)");
            var properties = new CompoundTag();
            properties.putString("facing", direction.getSerializedName());
            var expected = new CompoundTag();
            expected.putString("id", ID.toString());
            expected.put("properties", properties);
            var data = NbtUtils.writeBlockState(test.getBlockState(POS));
            test.assertValueEqual(data, expected, "serialized facing " + direction);
            test.assertValueEqual(NbtUtils.readBlockState(blocks, data), state, "NBT round trip " + direction);
        }
        test.succeed();
    }

    private static Block block(GameTestHelper test) {
        return BuiltInRegistries.BLOCK.getOptional(ID).orElseThrow(() -> test.assertionException(ID + " block not registered"));
    }

    private static ItemStack stack(GameTestHelper test, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered")), count);
    }

    private static ServerPlayer survivalPlayer(GameTestHelper test, ItemStack held) {
        var player = test.makeMockServerPlayerInLevel();
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        return player;
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, BlockPos pos, Direction face, double offset) {
        var clicked = test.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(clicked).relative(face, offset), face, clicked, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction();
    }
}
