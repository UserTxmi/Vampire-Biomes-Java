package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class NativeDoorDropTests implements ModInitializer {
    private static final BlockPos LOWER = new BlockPos(8, 3, 8);
    private static final BlockPos UPPER = LOWER.above();

    @Override
    public void onInitialize() {
        for (String family : List.of("dead", "profane", "plasmatic")) {
            var testId = Identifier.fromNamespaceAndPath("vampirebiomes", "port_" + family + "_door_drop");
            Registry.register(BuiltInRegistries.TEST_FUNCTION, testId, test -> checkDrops(test, family));
        }
    }

    private static void checkDrops(GameTestHelper test, String family) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", family + "_door");
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> test.assertionException("Missing " + id));
        test.assertTrue(block instanceof DoorBlock, id + " must use native door halves");
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var area = new AABB(test.absolutePos(LOWER)).minmax(new AABB(test.absolutePos(UPPER))).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(test.absolutePos(LOWER))),
                "door mining chunk not ready");
        boolean oldDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            var stand = LOWER.north(3);
            test.setBlock(stand.below(), Blocks.STONE);
            test.setBlock(LOWER.below(), Blocks.STONE);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.setOnGround(true);
            for (var broken : List.of(LOWER, UPPER)) {
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                rules.set(GameRules.BLOCK_DROPS, true, server);
                mine(test, player, block, area, broken, ItemStack.EMPTY, true, "Survival bare hand");
                mine(test, player, block, area, broken, new ItemStack(Items.IRON_AXE), true, "Survival iron axe");
                var axe = new ItemStack(Items.IRON_AXE);
                axe.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
                mine(test, player, block, area, broken, axe, true, "Survival Silk Touch axe");
                rules.set(GameRules.BLOCK_DROPS, false, server);
                mine(test, player, block, area, broken, ItemStack.EMPTY, false, "Survival with block drops disabled");
                rules.set(GameRules.BLOCK_DROPS, true, server);
                player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                mine(test, player, block, area, broken, ItemStack.EMPTY, false, "Creative with block drops enabled");
            }
        } finally {
            rules.set(GameRules.BLOCK_DROPS, oldDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, Block block,
                             AABB area, BlockPos broken, ItemStack tool, boolean expectDrop, String scenario) {
        var level = test.getLevel();
        var label = scenario + " breaking " + (broken.equals(UPPER) ? "upper" : "lower");
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": drop area not empty");
        var state = block.defaultBlockState();
        var lower = state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        var upper = state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER);
        test.setBlock(LOWER, lower);
        test.setBlock(UPPER, upper);
        test.assertBlockState(LOWER, lower);
        test.assertBlockState(UPPER, upper);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        try {
            test.assertTrue(player.gameMode.destroyBlock(test.absolutePos(broken)), label + ": break rejected");
            test.assertBlockPresent(Blocks.AIR, LOWER);
            test.assertBlockPresent(Blocks.AIR, UPPER);
            test.assertBlockPresent(Blocks.STONE, LOWER.below());
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), expectDrop ? 1 : 0, label + ": drop count for both halves");
            if (expectDrop) {
                var drop = drops.getFirst();
                test.assertTrue(ItemStack.matches(drop.getItem(), new ItemStack(block)), label + ": expected one matching door");
                test.assertValueEqual(drop.blockPosition(), test.absolutePos(LOWER), label + ": drop belongs to lower half");
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }
}
