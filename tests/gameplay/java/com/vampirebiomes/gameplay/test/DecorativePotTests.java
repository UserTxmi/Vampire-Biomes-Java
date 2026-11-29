package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class DecorativePotTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "pot");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private DecorativePotTests() {
    }

    static void placement(GameTestHelper test) {
        var pot = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == pot && pot.asItem() == item,
                ID + " block/item mapping");
        test.assertValueEqual(pot.getStateDefinition().getPossibleStates().size(), 1, "decorative pot has one state");
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            var hand = InteractionHand.MAIN_HAND;
            var held = new ItemStack(item, 2);
            test.assertValueEqual(held.getMaxStackSize(), 64, "decorative pot stack size");
            player.setItemInHand(hand, held);
            for (var face : List.of(Direction.UP, Direction.WEST)) {
                var support = POS.relative(face.getOpposite());
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(support, Blocks.STONE);
                int before = held.getCount();
                var clicked = test.absolutePos(support);
                var hit = new BlockHitResult(Vec3.atCenterOf(clicked).relative(face, 0.5), face, clicked, false);
                test.assertTrue(player.gameMode.useItemOn(player, level, held, hand, hit).consumesAction(),
                        "decorative pot could not place against " + face);
                test.assertBlockState(POS, pot.defaultBlockState());
                test.assertBlockPresent(Blocks.STONE, support);
                test.assertValueEqual(held.getCount(), before - 1, "Survival placement consumes one pot");
                var state = test.getBlockState(POS);
                var bounds = new AABB(2 / 16.0, 0, 2 / 16.0, 14 / 16.0, 12 / 16.0, 14 / 16.0);
                test.assertValueEqual(state.getShape(level, absolute).bounds(), bounds, "decorative pot selection bounds");
                test.assertValueEqual(state.getCollisionShape(level, absolute).bounds(), bounds, "decorative pot collision bounds");
                test.setBlock(support, Blocks.AIR);
            }
            test.assertValueEqual(pot.getExplosionResistance(), 0.5F, "decorative pot blast resistance");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }
}
