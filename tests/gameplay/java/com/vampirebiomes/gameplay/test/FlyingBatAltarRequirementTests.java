package com.vampirebiomes.gameplay.test;

import com.vampirebiomes.gameplay.VampirePlayerData;
import io.netty.channel.ChannelFutureListener;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class FlyingBatAltarRequirementTests implements ModInitializer {
    private static final BlockPos ALTAR = new BlockPos(8, 4, 8);
    private static final String DENIAL = "You do not meet the requirements to initiate the ritual using this ritual scroll. Read the Vampire Guide Book.";

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_flying_bat_altar_requirement_level_four"),
                test -> denied(test, 4));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_flying_bat_altar_requirement_missing_level"),
                test -> denied(test, null));
    }

    private static void denied(GameTestHelper test, Integer storedLevel) {
        var altarId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_altar");
        var altar = BuiltInRegistries.BLOCK.getOptional(altarId)
                .orElseThrow(() -> test.assertionException(altarId + " block not registered"));
        var scrollId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_scroll_flying_bat");
        var scroll = BuiltInRegistries.ITEM.getOptional(scrollId)
                .orElseThrow(() -> test.assertionException(scrollId + " item not registered"));
        var stand = ALTAR.north(2);
        test.setBlock(ALTAR, altar.defaultBlockState());
        test.setBlock(stand.below(), Blocks.STONE);
        // Include the complete footprint of the ritual structure anchored at altar - (4, 2, 4).
        var neighborhood = new LinkedHashMap<BlockPos, BlockState>();
        for (var pos : BlockPos.betweenClosed(ALTAR.offset(-4, -2, -4), ALTAR.offset(4, 2, 4))) {
            neighborhood.put(pos.immutable(), test.getBlockState(pos));
        }

        var level = test.getLevel();
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        List<ClientboundSystemChatPacket> feedback = new ArrayList<>();
        // Observe the real packet emitted by ServerPlayer.sendSystemMessage without a live client.
        new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override
            public void send(Packet<?> packet, ChannelFutureListener listener) {
                if (packet instanceof ClientboundSystemChatPacket chat) feedback.add(chat);
            }
        };
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
        player.setAttached(VampirePlayerData.IS_VAMPIRE, true);
        if (storedLevel != null) player.setAttached(VampirePlayerData.LEVEL, storedLevel);
        player.setExperienceLevels(30);
        test.assertTrue(Objects.equals(player.getAttached(VampirePlayerData.LEVEL), storedLevel)
                && player.experienceLevel == 30, "fixture must distinguish stored vampire level from vanilla XP");
        feedback.clear();

        var held = new ItemStack(scroll);
        var original = held.copy();
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var pos = test.absolutePos(ALTAR);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.NORTH, 0.5), Direction.NORTH, pos, false);
        player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
        test.runAtTickTime(test.getTick() + 2, () -> {
            test.assertTrue(ItemStack.matches(player.getMainHandItem(), original), "denied scroll must stay in hand");
            test.assertTrue(Objects.equals(player.getAttached(VampirePlayerData.LEVEL), storedLevel)
                    && player.experienceLevel == 30, "denial must preserve vampire level and vanilla XP");
            neighborhood.forEach(test::assertBlockState);
            test.assertValueEqual(feedback.stream().filter(packet -> !packet.overlay())
                    .map(packet -> packet.content().getString()).toList(), List.of(DENIAL),
                    "exact Flying Bat ritual denial in system chat");
            test.succeed();
        });
    }
}
