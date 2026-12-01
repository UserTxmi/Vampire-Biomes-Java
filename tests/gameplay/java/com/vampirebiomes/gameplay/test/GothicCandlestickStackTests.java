package com.vampirebiomes.gameplay.test;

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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class GothicCandlestickStackTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_stack_survival"),
                test -> stack(test, GameType.SURVIVAL));
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_stack_creative"),
                test -> stack(test, GameType.CREATIVE));
    }

    private static void stack(GameTestHelper test, GameType mode) {
        var item = (BlockItem) BuiltInRegistries.ITEM.getOptional(ID).orElseThrow();
        var player = test.makeMockServerPlayerInLevel();
        player.gameMode.changeGameModeForPlayer(mode);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(POS.north(2))));
        try {
            for (var facing : Direction.Plane.HORIZONTAL) {
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(POS.above(), Blocks.AIR);
                test.setBlock(POS.below(), Blocks.STONE);
                player.setYRot(facing.toYRot());
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 4));
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item, 2));
                test.assertTrue(use(test, player, POS.below(), InteractionHand.MAIN_HAND), "place floor candle facing " + facing);
                var property = item.getBlock().getStateDefinition().getProperty("amount");
                test.assertTrue(property instanceof IntegerProperty, "missing integer amount property");
                var amount = (IntegerProperty) property;
                int count = mode == GameType.CREATIVE ? 4 : 3;
                check(test, player, item, amount, facing, 0, count);
                player.setYRot(facing.getOpposite().toYRot());
                test.assertTrue(!use(test, player, POS, InteractionHand.OFF_HAND), "offhand must not add a candle");
                check(test, player, item, amount, facing, 0, count);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK, 2));
                test.assertTrue(!use(test, player, POS, InteractionHand.MAIN_HAND), "stick must not add a candle");
                test.assertTrue(player.getMainHandItem().is(Items.STICK), "stick remains selected");
                test.assertValueEqual(player.getMainHandItem().getCount(), 2, "stick stack unchanged");
                check(test, player, item, amount, facing, 0, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, count + 1));
                count++;
                for (int next = 1; next <= 3; next++) {
                    test.assertTrue(use(test, player, POS, InteractionHand.MAIN_HAND), "add candle at amount " + next);
                    if (mode != GameType.CREATIVE) count--;
                    check(test, player, item, amount, facing, next, count);
                }
                test.assertTrue(!use(test, player, POS, InteractionHand.MAIN_HAND), "reject over-capacity candle without placing above");
                check(test, player, item, amount, facing, 3, count);
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void check(GameTestHelper test, ServerPlayer player, BlockItem item, IntegerProperty amount,
                              Direction facing, int expectedAmount, int expectedCount) {
        test.assertBlockPresent(item.getBlock(), POS);
        test.assertBlockPresent(Blocks.STONE, POS.below());
        test.assertBlockPresent(Blocks.AIR, POS.above());
        var state = test.getBlockState(POS);
        test.assertValueEqual(state.getValue(amount), expectedAmount, "additional candle count");
        test.assertValueEqual(state.getValue(BlockStateProperties.HORIZONTAL_FACING), facing, "facing unchanged");
        test.assertValueEqual(state.getLightEmission(), 0, "floor stack remains unlit");
        test.assertValueEqual(player.getMainHandItem().getCount(), expectedCount, "main hand count");
        test.assertTrue(player.getOffhandItem().is(item), "offhand item unchanged");
        test.assertValueEqual(player.getOffhandItem().getCount(), 2, "offhand count unchanged");
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, BlockPos clicked, InteractionHand hand) {
        var pos = test.absolutePos(clicked);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(hand), hand, hit).consumesAction();
    }
}
