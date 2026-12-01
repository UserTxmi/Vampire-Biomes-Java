package com.vampirebiomes.gameplay.test;

import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class BoneRibsDropTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "bone_ribs");
    private static final BlockPos TARGET = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_drop_pickaxes"),
                test -> withPlayer(test, player -> pickaxes(test, player)));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_drop_last_durability"),
                test -> withPlayer(test, player -> lastDurability(test, player)));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_bone_ribs_drop_controls"),
                test -> withPlayer(test, player -> controls(test, player)));
    }

    private static void pickaxes(GameTestHelper test, ServerPlayer player) {
        var ribs = ribs(test);
        // main.js:11006–11025 and :12327: one self drop for the Bedrock is_pickaxe tag.
        for (var pickaxe : List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE,
                Items.GOLDEN_PICKAXE, Items.DIAMOND_PICKAXE, Items.NETHERITE_PICKAXE)) {
            var tool = new ItemStack(pickaxe);
            mine(test, player, ribs, tool, ribs.asItem(), "Survival " + pickaxe);
            test.assertValueEqual(tool.getDamageValue(), 1, "normal pickaxe wear: " + pickaxe);
        }
    }

    private static void lastDurability(GameTestHelper test, ServerPlayer player) {
        var ribs = ribs(test);
        var worn = new ItemStack(Items.WOODEN_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() - 1);
        mine(test, player, ribs, worn, ribs.asItem(), "Survival last-durability wooden pickaxe");
        test.assertTrue(player.getMainHandItem().isEmpty(), "the eligible tool broke during the same action");
    }

    private static void controls(GameTestHelper test, ServerPlayer player) {
        var ribs = ribs(test);
        var level = test.getLevel();
        var pos = test.absolutePos(TARGET);
        test.setBlock(TARGET, ribs);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        // Batch 14 hardness 0.1 and no native tool requirement yield the standard /30 divisor.
        test.assertValueEqual(level.getBlockState(pos).getDestroyProgress(player, level, pos),
                1.0F / 0.1F / 30.0F, "unchanged Survival hand-mining progress");
        int mined = player.getStats().getValue(Stats.BLOCK_MINED, ribs);
        float exhaustion = foodExhaustion(player);
        mine(test, player, ribs, ItemStack.EMPTY, null, "Survival empty hand");
        test.assertValueEqual(player.getStats().getValue(Stats.BLOCK_MINED, ribs), mined + 1,
                "unchanged native hand-mining stat increment");
        test.assertValueEqual(foodExhaustion(player), exhaustion + 0.005F, "unchanged native hand-mining exhaustion");
        mine(test, player, ribs, new ItemStack(Items.IRON_AXE), null, "Survival iron axe");
        var silk = new ItemStack(Items.IRON_PICKAXE);
        silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        mine(test, player, ribs, silk, null, "Survival Silk Touch iron pickaxe");
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        mine(test, player, ribs, new ItemStack(Items.IRON_PICKAXE), null, "Creative iron pickaxe");
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        level.getGameRules().set(GameRules.BLOCK_DROPS, false, level.getServer());
        mine(test, player, ribs, new ItemStack(Items.IRON_PICKAXE), null, "Survival with block drops disabled");
        level.getGameRules().set(GameRules.BLOCK_DROPS, true, level.getServer());
        mine(test, player, Blocks.STONE, new ItemStack(Items.IRON_PICKAXE), Items.COBBLESTONE, "vanilla Stone control");
    }

    private static Block ribs(GameTestHelper test) {
        return BuiltInRegistries.BLOCK.getOptional(ID).orElseThrow(() -> test.assertionException(ID + " not registered"));
    }

    private static void withPlayer(GameTestHelper test, Consumer<ServerPlayer> scenario) {
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        var pos = test.absolutePos(TARGET);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(pos)), "mining chunk not ready");
        boolean oldDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var stand = TARGET.north(3);
            test.setBlock(stand.below(), Blocks.STONE);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.setOnGround(true);
            scenario.accept(player);
        } finally {
            rules.set(GameRules.BLOCK_DROPS, oldDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, Block block, ItemStack tool, Item expected, String label) {
        var level = test.getLevel();
        var pos = test.absolutePos(TARGET);
        var area = new AABB(pos).inflate(1);
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
        test.setBlock(TARGET, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        try {
            test.assertTrue(player.gameMode.destroyBlock(pos), label + ": player break must succeed");
            test.assertBlockPresent(Blocks.AIR, TARGET);
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), expected == null ? 0 : 1, label + ": total drop entities");
            if (expected != null) {
                test.assertTrue(ItemStack.matches(drops.getFirst().getItem(), new ItemStack(expected)),
                        label + ": exactly one correct item");
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }

    private static float foodExhaustion(ServerPlayer player) {
        var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, player.level().registryAccess());
        player.getFoodData().addAdditionalSaveData(output);
        return output.buildResult().getFloat("foodExhaustionLevel").orElseThrow();
    }
}
