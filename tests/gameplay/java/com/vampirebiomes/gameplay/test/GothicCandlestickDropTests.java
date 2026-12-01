package com.vampirebiomes.gameplay.test;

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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GothicCandlestickDropTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final BlockPos TARGET = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_drop_amounts"),
                test -> withPlayer(test, false));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_drop_controls"),
                test -> withPlayer(test, true));
    }

    private static void withPlayer(GameTestHelper test, boolean controls) {
        var level = test.getLevel();
        var server = level.getServer();
        var rules = level.getGameRules();
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(test.absolutePos(TARGET))),
                "mining chunk not ready");
        boolean oldDrops = rules.get(GameRules.BLOCK_DROPS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            var stand = TARGET.north(3);
            test.setBlock(stand.below(), Blocks.STONE);
            test.setBlock(TARGET.below(), Blocks.STONE);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.setOnGround(true);
            if (controls) {
                var silk = new ItemStack(Items.WOODEN_PICKAXE);
                silk.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
                silk.setDamageValue(silk.getMaxDamage() - 1);
                mine(test, player, 3, false, silk, 4, "Survival pre-break Silk Touch on last durability");
                test.assertTrue(player.getMainHandItem().isEmpty(), "Silk Touch tool broke during mining");
                rules.set(GameRules.BLOCK_DROPS, false, server);
                mine(test, player, 2, true, ItemStack.EMPTY, 3, "Survival with block drops disabled");
                rules.set(GameRules.BLOCK_DROPS, true, server);
                player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                mine(test, player, 3, true, ItemStack.EMPTY, 0, "Creative");
            } else {
                for (int amount = 0; amount <= 3; amount++) {
                    for (boolean lit : new boolean[] {false, true}) {
                        mine(test, player, amount, lit, ItemStack.EMPTY, amount + 1,
                                "Survival bare hand, amount=" + amount + ", lit=" + lit);
                    }
                }
            }
        } finally {
            rules.set(GameRules.BLOCK_DROPS, oldDrops, server);
            server.getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, int amount, boolean lit,
                             ItemStack tool, int count, String label) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID).orElseThrow();
        var definition = block.getStateDefinition();
        var state = block.defaultBlockState().setValue((IntegerProperty) definition.getProperty("amount"), amount)
                .setValue((BooleanProperty) definition.getProperty("is_lit"), lit);
        var level = test.getLevel();
        var pos = test.absolutePos(TARGET);
        var area = new AABB(pos).inflate(1);
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
        test.setBlock(TARGET, state);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        test.assertValueEqual(test.getBlockState(TARGET), state, label + ": intended state before breaking");
        test.assertBlockPresent(Blocks.STONE, TARGET.below());
        test.assertValueEqual(player.gameMode.getGameModeForPlayer(), count == 0 ? GameType.CREATIVE : GameType.SURVIVAL,
                label + ": mining controller mode");
        if (count > 0) {
            test.assertFalse(player.preventsBlockDrops(), label + ": native player drop path enabled");
            test.assertTrue(player.hasCorrectToolForDrops(state), label + ": no harvest-tool requirement");
        }
        try {
            test.assertTrue(player.gameMode.destroyBlock(pos), label + ": player break must succeed");
            test.assertBlockPresent(Blocks.AIR, TARGET);
            test.assertBlockPresent(Blocks.STONE, TARGET.below());
            var drops = level.getEntitiesOfClass(ItemEntity.class, area);
            test.assertValueEqual(drops.size(), count == 0 ? 0 : 1, label + ": total drop entities");
            if (count != 0) {
                test.assertTrue(ItemStack.matches(drops.getFirst().getItem(), new ItemStack(block, count)),
                        label + ": exact item and count");
            }
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
        }
    }
}
