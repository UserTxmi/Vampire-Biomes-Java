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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class GothicCandlestickLightTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final int[] EMISSION = {6, 9, 12, 15};

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_light_survival"),
                test -> checkLighting(test, GameType.SURVIVAL));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_light_creative"),
                test -> checkLighting(test, GameType.CREATIVE));
    }

    private static void checkLighting(GameTestHelper test, GameType mode) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID).orElseThrow();
        var stand = POS.north(2);
        for (var cell : new BlockPos[] {POS.below(), POS, POS.above(), stand, stand.above()}) {
            test.assertTrue(test.getBounds().contains(Vec3.atCenterOf(test.absolutePos(cell))),
                    "lighting fixture cell outside its structure: " + cell);
        }
        var player = test.makeMockServerPlayerInLevel();
        player.gameMode.changeGameModeForPlayer(mode);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
        test.setBlock(POS.below(), Blocks.STONE);
        try {
            for (var facing : Direction.Plane.HORIZONTAL) {
                test.setBlock(POS, Blocks.AIR);
                player.setYRot(facing.toYRot());
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block, 4));
                test.assertTrue(use(test, player, POS.below()), "place candlestick from item");
                var offhand = new ItemStack(Items.STICK, 2);
                player.setItemInHand(InteractionHand.OFF_HAND, offhand);
                var lit = block.getStateDefinition().getProperty("is_lit");
                test.assertTrue(lit instanceof BooleanProperty, "missing is_lit state");
                var isLit = (BooleanProperty) lit;
                assertPose(test, facing, 0, isLit, false);
                for (int amount = 0; amount < EMISSION.length; amount++) {
                    var tool = new ItemStack(Items.FLINT_AND_STEEL);
                    player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                    for (int damage = 1; damage <= 2; damage++) {
                        test.assertTrue(use(test, player, POS), "ignition including repeat must consume interaction");
                        assertPose(test, facing, amount, isLit, true);
                        test.assertTrue(player.getMainHandItem().is(Items.FLINT_AND_STEEL), "tool remains equipped");
                        test.assertValueEqual(player.getMainHandItem().getDamageValue(), damage, "wear on every ignition");
                    }
                    if (amount == EMISSION.length - 1) {
                        tool.setDamageValue(tool.getMaxDamage() - 1);
                        test.assertTrue(use(test, player, POS), "last durability ignites even when already lit");
                        test.assertTrue(player.getMainHandItem().isEmpty(), "tool breaks on its last use");
                        assertPose(test, facing, amount, isLit, true);
                    }
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK, 2));
                    test.assertTrue(!use(test, player, POS), "unrelated main-hand item is ignored");
                    test.assertTrue(player.getMainHandItem().is(Items.STICK), "unrelated item unchanged");
                    test.assertValueEqual(player.getMainHandItem().getCount(), 2, "unrelated item count unchanged");
                    assertPose(test, facing, amount, isLit, true);
                    if (amount < EMISSION.length - 1) {
                        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(block, 2));
                        test.assertTrue(use(test, player, POS), "add one candle while lit");
                        test.assertValueEqual(player.getMainHandItem().getCount(), mode == GameType.CREATIVE ? 2 : 1,
                                "stacking retains its own consumption rule");
                        assertPose(test, facing, amount + 1, isLit, true);
                    }
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    for (int repeat = 0; repeat < 2; repeat++) {
                        test.assertTrue(use(test, player, POS), "empty hand extinguishes, including repeat");
                        assertPose(test, facing, Math.min(amount + 1, EMISSION.length - 1), isLit, false);
                        test.assertTrue(player.getMainHandItem().isEmpty(), "extinguish leaves main hand empty");
                        test.assertTrue(player.getOffhandItem().is(Items.STICK), "offhand untouched");
                        test.assertValueEqual(player.getOffhandItem().getCount(), 2, "offhand count unchanged");
                    }
                }
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void assertPose(GameTestHelper test, Direction facing, int amount, BooleanProperty lit, boolean expectedLit) {
        var state = test.getBlockState(POS);
        test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(state.getBlock()), ID, "candlestick remains in place");
        test.assertValueEqual(state.getValue(BlockStateProperties.HORIZONTAL_FACING), facing, "facing unchanged");
        var amountProperty = state.getBlock().getStateDefinition().getProperty("amount");
        test.assertTrue(amountProperty instanceof IntegerProperty, "missing amount state");
        test.assertValueEqual(state.getValue((IntegerProperty) amountProperty), amount, "additional candle count");
        test.assertValueEqual(state.getValue(lit), expectedLit, "lit state");
        test.assertValueEqual(state.getLightEmission(), expectedLit ? EMISSION[amount] : 0, "amount-dependent emission");
        test.assertBlockPresent(Blocks.AIR, POS.above());
        test.assertBlockPresent(Blocks.STONE, POS.below());
    }

    private static boolean use(GameTestHelper test, ServerPlayer player, BlockPos clicked) {
        var pos = test.absolutePos(clicked);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        return player.gameMode.useItemOn(player, test.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction();
    }
}
