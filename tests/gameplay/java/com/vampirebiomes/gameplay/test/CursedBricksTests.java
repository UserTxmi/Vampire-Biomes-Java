package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class CursedBricksTests implements ModInitializer {
    private static final Identifier BRICKS = Identifier.fromNamespaceAndPath("bg_vampirebiome", "cursed_bricks");
    private static final BlockPos SUPPORT = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_cursed_bricks_placement"),
                CursedBricksTests::placement);
    }

    private static void placement(GameTestHelper test) {
        var block = BuiltInRegistries.BLOCK.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException(BRICKS + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(BRICKS)
                .orElseThrow(() -> test.assertionException(BRICKS + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                "Cursed Bricks must have a matching native BlockItem");
        // BP/blocks/vb/cursed_bricks.json declares no states or placement traits.
        test.assertTrue(block.getStateDefinition().getProperties().isEmpty(), "Cursed Bricks must have no state properties");
        test.assertValueEqual(block.getExplosionResistance(), 6.63F, "Cursed Bricks explosion resistance");

        test.setBlock(SUPPORT, Blocks.STONE);
        var target = SUPPORT.above();
        test.assertBlockPresent(Blocks.AIR, target);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertValueEqual(player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL, "placement mode");
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(SUPPORT.north(2))));
            var held = new ItemStack(item, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var support = test.absolutePos(SUPPORT);
            var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5), Direction.UP, support, false);
            test.assertTrue(player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit)
                    .consumesAction(), "Survival use places Cursed Bricks");
            test.assertBlockState(target, block.defaultBlockState());
            test.assertBlockPresent(Blocks.STONE, SUPPORT);
            test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(item)),
                    "Survival placement consumes exactly one Cursed Bricks item");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }
}
