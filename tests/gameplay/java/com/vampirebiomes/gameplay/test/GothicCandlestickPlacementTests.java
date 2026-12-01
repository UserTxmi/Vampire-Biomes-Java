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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class GothicCandlestickPlacementTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_placement"), GothicCandlestickPlacementTests::placement);
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_support"), GothicCandlestickPlacementTests::support);
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_support_loss"), GothicCandlestickPlacementTests::supportLoss);
    }

    private static void placement(GameTestHelper test) {
        var player = player(test);
        try {
            var item = (BlockItem) player.getMainHandItem().getItem();
            test.assertValueEqual(item.getBlock().asItem(), item, "native item binding");
            test.assertValueEqual(player.getMainHandItem().getMaxStackSize(), 64, "source stack size");
            test.assertValueEqual(item.getBlock().getStateDefinition().getPossibleStates().size(), 32, "four floor facings and four amounts for both lit states");
            test.setBlock(POS.below(), Blocks.STONE);
            for (var face : List.of(Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                var clicked = POS.relative(face.getOpposite());
                test.setBlock(clicked, Blocks.STONE);
                test.assertTrue(!use(test, player, clicked, face), "reject " + face);
                test.assertBlockPresent(Blocks.AIR, POS);
                test.assertBlockPresent(Blocks.STONE, clicked);
                test.assertValueEqual(player.getMainHandItem().getCount(), 32, "rejected stack unchanged");
                test.setBlock(clicked, Blocks.AIR);
            }
            for (var direction : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                player.setYRot(direction.toYRot());
                checkUp(test, player, Blocks.STONE.defaultBlockState(), true);
                var state = test.getBlockState(POS);
                test.assertValueEqual(state.getValue(BlockStateProperties.HORIZONTAL_FACING), direction, "player facing");
                test.assertValueEqual(state.getLightEmission(), 0, "unlit");
                test.assertTrue(!state.canOcclude(), "non-occluding partial block");
                var p = test.absolutePos(POS);
                for (var box : List.of(state.getShape(test.getLevel(), p).bounds(), state.getCollisionShape(test.getLevel(), p).bounds())) {
                    double x = 3 + direction.getStepX() * 2.98;
                    double z = 3 + direction.getStepZ() * 2.98;
                    test.assertTrue(Math.abs(box.minX * 16 - x) < 1e-6 && Math.abs(box.maxX * 16 - x - 10) < 1e-6
                            && Math.abs(box.minZ * 16 - z) < 1e-6 && Math.abs(box.maxZ * 16 - z - 10) < 1e-6
                            && box.minY == 0 && box.maxY * 16 == 14, "derived outline/collision for " + direction + ": " + box);
                }
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void support(GameTestHelper test) {
        var player = player(test);
        try {
            for (var name : List.of("minecraft:stone_slab", "bg_vampirebiome:rocks_slab")) {
                var slab = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(name)).orElseThrow().defaultBlockState();
                for (var type : SlabType.values()) {
                    checkUp(test, player, slab.setValue(BlockStateProperties.SLAB_TYPE, type), type != SlabType.BOTTOM);
                }
            }
            for (var name : List.of("minecraft:oak_fence", "minecraft:cobblestone_wall", "bg_vampirebiome:dead_planks_fence", "bg_vampirebiome:rocks_wall")) {
                checkUp(test, player, BuiltInRegistries.BLOCK.getOptional(Identifier.parse(name)).orElseThrow().defaultBlockState(), true);
            }
            for (var block : List.of(Blocks.AIR, Blocks.WATER, Blocks.OAK_STAIRS, Blocks.OAK_TRAPDOOR, Blocks.GLASS_PANE)) {
                checkUp(test, player, block.defaultBlockState(), false);
            }
            var path = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_path"))
                    .orElseThrow();
            checkUp(test, player, path.defaultBlockState(), true);
            var redShulker = Blocks.DYED_SHULKER_BOX.red();
            test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(redShulker),
                    Identifier.withDefaultNamespace("red_shulker_box"), "registered red shulker box");
            checkUp(test, player, redShulker.defaultBlockState(), false);
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void supportLoss(GameTestHelper test) {
        var player = player(test);
        try {
            checkUp(test, player, Blocks.STONE.defaultBlockState(), true);
            test.setBlock(POS.below(), Blocks.AIR);
            test.assertBlockPresent(((BlockItem) player.getMainHandItem().getItem()).getBlock(), POS);
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.runAfterDelay(2, () -> {
            test.assertBlockPresent(Blocks.AIR, POS);
            test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, test.getBounds()).isEmpty(),
                    "support loss does not spawn item drops");
            test.succeed();
        });
    }

    private static ServerPlayer player(GameTestHelper test) {
        var item = BuiltInRegistries.ITEM.getOptional(ID).orElseThrow(() -> test.assertionException(ID + " item not registered"));
        var player = test.makeMockServerPlayerInLevel();
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        // Exercise BlockItem placement rather than toggling an interactive support.
        player.setShiftKeyDown(true);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 32));
        return player;
    }

    private static void checkUp(GameTestHelper test, ServerPlayer player, BlockState support, boolean allowed) {
        // Air and other replaceable clicked states can make BlockItem target the
        // clicked cell itself. Clear its support as well as the cell above it.
        test.setBlock(POS.below(2), Blocks.AIR);
        test.setBlock(POS, Blocks.AIR);
        test.setBlock(POS.below(), support);
        var before = test.getBlockState(POS.below());
        test.assertTrue(before.is(support.getBlock()), "fixture has requested clicked block: " + support);
        var stack = player.getMainHandItem();
        var hit = hitAt(test, POS.below(), Direction.UP);
        if (support.isAir()) {
            var context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
            test.assertValueEqual(context.getClickedPos(), test.absolutePos(POS.below()), "air click targets the replaceable clicked cell");
            test.assertBlockPresent(Blocks.AIR, POS.below(2));
        }
        int count = stack.getCount();
        test.assertValueEqual(player.gameMode.useItemOn(player, test.getLevel(), stack, InteractionHand.MAIN_HAND, hit)
                .consumesAction(), allowed, "UP on " + support);
        test.assertValueEqual(player.getMainHandItem().getCount(), count - (allowed ? 1 : 0), "Survival item count on " + support);
        test.assertBlockPresent(allowed ? ((BlockItem) player.getMainHandItem().getItem()).getBlock() : Blocks.AIR, POS);
        test.assertValueEqual(test.getBlockState(POS.below()), before, "support remains unchanged");
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, BlockPos clicked, Direction face) {
        return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                hitAt(test, clicked, face)).consumesAction();
    }

    private static BlockHitResult hitAt(GameTestHelper test, BlockPos clicked, Direction face) {
        var pos = test.absolutePos(clicked);
        return new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
    }
}
