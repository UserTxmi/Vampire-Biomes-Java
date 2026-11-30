package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;

public final class RunicClothMiningTests implements ModInitializer {
    private static final Identifier CLOTH = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block_cloth");
    private static final BlockPos TARGET = new BlockPos(8, 3, 8);
    private static final BlockPos STAND = TARGET.north(2);
    // A bound, not a timing assertion. The unprotected control must finish within it.
    private static final int HOLD_TICKS = 320;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_mining_protected"),
                test -> mine(test, true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_mining_unprotected"),
                test -> mine(test, false));
    }

    private static void mine(GameTestHelper test, boolean protectedBlock) {
        var cloth = BuiltInRegistries.BLOCK.getOptional(CLOTH)
                .orElseThrow(() -> test.assertionException(CLOTH + " block not registered"));
        var definition = cloth.getStateDefinition();
        if (!(definition.getProperty("accepts_offers") instanceof BooleanProperty offers)
                || !(definition.getProperty("item_index") instanceof IntegerProperty index)
                || !(definition.getProperty("undestroyable") instanceof BooleanProperty protection)) {
            throw test.assertionException("Missing cloth Runic Block states");
        }
        // BP/blocks/vb/construction/runic_cloth.json disables mining for undestroyable=true.
        // Both cases use identical non-default state and tool inputs apart from that flag.
        var rune = cloth.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN)
                .setValue(offers, true).setValue(index, 3).setValue(protection, protectedBlock);
        test.setBlock(STAND.below(), Blocks.STONE);
        test.setBlock(TARGET, rune);
        var level = test.getLevel();
        var target = test.absolutePos(TARGET);
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertValueEqual(player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL, "native player mode");
            test.assertFalse(player.getAbilities().instabuild, "must use timed mining");
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(STAND)));
            player.setOnGround(true);
            test.assertTrue(player.isWithinBlockInteractionRange(target, 1.0) && level.mayInteract(player, target),
                    "mining target must be reachable and permitted");
            test.assertBlockState(TARGET, rune);
            var pickaxe = new ItemStack(Items.NETHERITE_PICKAXE);
            player.setItemInHand(InteractionHand.MAIN_HAND, pickaxe);
            var originalTool = pickaxe.copy();
            player.gameMode.handleBlockBreakAction(target, Action.START_DESTROY_BLOCK, Direction.NORTH, level.getMaxY(), 1);
            test.assertBlockState(TARGET, rune);

            // The server player ticks its native destroy-progress controller while the action is held.
            // STOP goes through the same progress gate; never force removal with destroyBlock().
            test.runAtTickTime(test.getTick() + HOLD_TICKS, () -> {
                boolean finishing = false;
                try {
                    player.gameMode.handleBlockBreakAction(target, Action.STOP_DESTROY_BLOCK,
                            Direction.NORTH, level.getMaxY(), 2);
                    test.runAtTickTime(test.getTick() + 2, () -> {
                        try {
                            if (protectedBlock) {
                                test.assertBlockState(TARGET, rune);
                                test.assertTrue(ItemStack.matches(player.getMainHandItem(), originalTool),
                                        "protected mining leaves the held pickaxe unchanged");
                            } else {
                                test.assertBlockPresent(Blocks.AIR, TARGET);
                                var expectedTool = originalTool.copy();
                                expectedTool.setDamageValue(originalTool.getDamageValue() + 1);
                                test.assertTrue(ItemStack.matches(player.getMainHandItem(), expectedTool),
                                        "unprotected control completes one break with the same pickaxe");
                            }
                            test.assertBlockPresent(Blocks.STONE, STAND.below());
                            test.succeed();
                        } finally {
                            level.getServer().getPlayerList().remove(player);
                        }
                    });
                    finishing = true;
                } finally {
                    if (!finishing) level.getServer().getPlayerList().remove(player);
                }
            });
            scheduled = true;
        } finally {
            if (!scheduled) level.getServer().getPlayerList().remove(player);
        }
    }
}
