package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RunicSackActivationTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final double INITIAL_PLASMA = 1.0;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("survival"),
                test -> activate(test, GameType.SURVIVAL, true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("creative"),
                test -> activate(test, GameType.CREATIVE, true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION, testId("non_sack"),
                test -> activate(test, GameType.SURVIVAL, false));
    }

    private static void activate(GameTestHelper test, GameType mode, boolean useSack) {
        var baseId = contentId("runic_block");
        var activatedId = contentId("runic_block_activated");
        var sackId = contentId("plasma_sack");
        var base = BuiltInRegistries.BLOCK.getOptional(baseId)
                .orElseThrow(() -> test.assertionException(baseId + " block not registered"));
        var activated = BuiltInRegistries.BLOCK.getOptional(activatedId)
                .orElseThrow(() -> test.assertionException(activatedId + " block not registered"));
        var sack = BuiltInRegistries.ITEM.getOptional(sackId)
                .orElseThrow(() -> test.assertionException(sackId + " item not registered"));
        var activatedDefault = activated.defaultBlockState();
        // runics.js uses setType without a permutation. The source archive does not name the
        // engine-provided default block_face; assert Java's registered default, not a guessed direction.
        var defaultFace = activatedDefault.getValue(BlockStateProperties.FACING);
        var original = base.defaultBlockState().setValue(BlockStateProperties.FACING, defaultFace.getOpposite());
        var face = defaultFace.getAxis() == Direction.Axis.Z ? Direction.WEST : Direction.NORTH;
        test.setBlock(POS, original);
        var stand = POS.relative(face, 2);
        test.setBlock(stand.below(), Blocks.STONE);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(mode);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.getFoodData().setFoodLevel(20);
            player.setAttached(VampirePlayerData.IS_VAMPIRE, true);
            player.setAttached(VampirePlayerData.LEVEL, 5);
            player.setAttached(VampirePlayerData.PLASMA, INITIAL_PLASMA);
            var held = new ItemStack(useSack ? sack : Items.STICK);
            var expectedHand = useSack && mode == GameType.SURVIVAL ? ItemStack.EMPTY : held.copy();
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var pos = test.absolutePos(POS);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
            var result = player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
            boolean startedUsing = player.isUsingItem();
            test.runAtTickTime(test.getTick() + 2, () -> {
                try {
                    test.assertBlockState(POS, useSack ? activatedDefault : original);
                    test.assertValueEqual(result.consumesAction(), useSack, "direct Runic Block interaction handled");
                    test.assertTrue(ItemStack.matches(player.getMainHandItem(), expectedHand),
                            "exact held item after Runic Block interaction in " + mode);
                    test.assertFalse(startedUsing || player.isUsingItem(), "block interaction must not start eating");
                    test.assertValueEqual(player.getAttached(VampirePlayerData.PLASMA), INITIAL_PLASMA, "player plasma unchanged");
                    var inventory = player.getInventory();
                    int sacks = 0;
                    for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                        var stack = inventory.getItem(slot);
                        if (stack.is(sack)) sacks += stack.getCount();
                        test.assertFalse(stack.is(Items.BUNDLE), "no Bundle in inventory slot " + slot);
                    }
                    test.assertValueEqual(sacks, useSack && mode == GameType.CREATIVE ? 1 : 0, "total held Sacks");
                    test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, test.getBounds(),
                            entity -> entity.getItem().is(Items.BUNDLE) || entity.getItem().is(sack)).isEmpty(),
                            "no dropped Bundle or Sack");
                    test.succeed();
                } finally {
                    level.getServer().getPlayerList().remove(player);
                }
            });
            scheduled = true;
        } finally {
            if (!scheduled) level.getServer().getPlayerList().remove(player);
        }
    }

    private static Identifier testId(String suffix) {
        return Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_sack_" + suffix);
    }

    private static Identifier contentId(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
