package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class ProfaneLeavesTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_leaves");
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    private ProfaneLeavesTests() {
    }

    static void placement(GameTestHelper test) {
        var block = leaves(test);
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                ID + " block/item mapping");
        var persistent = property(test, block, "persistent_bit");
        var updated = property(test, block, "updated_bit");
        test.setBlock(POS, block);
        test.assertFalse(test.getBlockState(POS).getValue(persistent), "natural leaf starts persistent");
        test.assertFalse(test.getBlockState(POS).getValue(updated), "natural leaf starts updated");

        test.setBlock(POS, Blocks.AIR);
        test.setBlock(POS.below(), Blocks.STONE);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var held = new ItemStack(item, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        test.placeAt(player, held, POS.below(), Direction.UP);
        test.assertBlockPresent(block, POS);
        test.assertTrue(test.getBlockState(POS).getValue(persistent), "player-placed leaf is not persistent");
        test.assertFalse(test.getBlockState(POS).getValue(updated), "player-placed leaf starts updated");
        test.assertValueEqual(held.getCount(), 1, "placement consumes one leaf");
        test.succeed();
    }

    static void shears(GameTestHelper test) {
        var leaf = leaves(test);
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var area = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(absolute)),
                "leaf mining chunk is not ready");
        test.setBlock(POS, leaf);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
            test.assertTrue(player.gameMode.destroyBlock(absolute), "shears did not break leaf");
            test.assertBlockPresent(Blocks.AIR, POS);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), 1, "exactly one drop entity from shearing");
            test.assertItemEntityCountIs(leaf.asItem(), POS, 1, 1);
            drops.forEach(ItemEntity::discard);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    static void decay(GameTestHelper test) {
        var leaf = leaves(test);
        var natural = leaf.defaultBlockState();
        var persistent = property(test, leaf, "persistent_bit");
        var updated = property(test, leaf, "updated_bit");
        var candidate = natural.setValue(persistent, false).setValue(updated, true);
        for (var state : List.of(candidate.setValue(updated, false), candidate.setValue(persistent, true))) {
            test.setBlock(POS, state);
            randomTick(test);
            test.assertBlockState(POS, state);
        }
        test.setBlock(POS, candidate);
        test.assertTrue(test.getBlockState(POS).isRandomlyTicking(), "activated leaf must receive random ticks");
        randomTick(test);
        test.assertBlockPresent(Blocks.AIR, POS);

        test.setBlock(POS, candidate);
        test.setBlock(POS.east(), leaf);
        test.setBlock(POS.east(2), leaf);
        test.setBlock(POS.east(3), Blocks.OAK_LOG);
        randomTick(test);
        test.assertBlockState(POS, candidate);

        // Job 103: enqueue only when newDistance < 4; the same chain at distance four cannot support it.
        test.setBlock(POS.east(3), leaf);
        test.setBlock(POS.east(4), Blocks.OAK_LOG);
        randomTick(test);
        test.assertBlockPresent(Blocks.AIR, POS);
        test.succeed();
    }

    private static void randomTick(GameTestHelper test) {
        var level = test.getLevel();
        test.getBlockState(POS).randomTick(level, test.absolutePos(POS), level.getRandom());
    }

    private static Block leaves(GameTestHelper test) {
        return BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " block not registered"));
    }

    private static BooleanProperty property(GameTestHelper test, Block block, String name) {
        if (block.getStateDefinition().getProperty(name) instanceof BooleanProperty property) {
            return property;
        }
        throw test.assertionException(ID + " missing boolean property " + name);
    }
}
