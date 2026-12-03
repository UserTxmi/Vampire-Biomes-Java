package com.vampirebiomes.gameplay.test;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;

public final class GothicCandlestickParticleTests implements ModInitializer {
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    // Original main.js PARTICLE_LOCATIONS2.up, before rotation or block-center addition.
    private static final List<List<Vec3>> OFFSETS = List.of(
            List.of(new Vec3(0, .7, -.13)),
            List.of(new Vec3(-.5, .8, -.13), new Vec3(.5, .8, -.13)),
            List.of(new Vec3(-.5, .8, -.13), new Vec3(.5, .8, -.13), new Vec3(0, .85, -.13)),
            List.of(new Vec3(-.5, .8, -.13), new Vec3(.5, .8, -.13), new Vec3(0, .8, -.63), new Vec3(0, .8, .38)));
    private record Pose(BlockPos pos, int amount, int turns) {}
    private record Emission(long time, ClientboundLevelParticlesPacket packet) {}

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_gothic_candlestick_particles"),
                GothicCandlestickParticleTests::particles);
    }

    private static void particles(GameTestHelper test) {
        var level = test.getLevel();
        var block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick"))
                .orElseThrow();
        var definition = block.getStateDefinition();
        var amountProperty = (IntegerProperty) definition.getProperty("amount");
        var litProperty = (BooleanProperty) definition.getProperty("is_lit");
        var emissions = new ArrayList<Emission>();
        var poses = new ArrayList<Pose>();
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        var connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override
            public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
                if (packet instanceof ClientboundLevelParticlesPacket particles) {
                    emissions.add(new Emission(level.getGameTime(), particles));
                } else {
                    super.send(packet, listener, flush);
                }
            }
        };
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        Runnable cleanup = () -> {
            for (var pose : poses) {
                if (test.getBlockState(pose.pos()).is(block)) test.setBlock(pose.pos(), Blocks.AIR);
            }
            if (players.getPlayers().contains(player)) players.remove(player);
            channel.finishAndReleaseAll();
        };
        try {
            players.placeNewPlayer(connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
            var stand = new BlockPos(8, 3, 14);
            requireCell(test, stand.below());
            requireCell(test, stand);
            requireCell(test, stand.above());
            test.setBlock(stand.below(), Blocks.STONE);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            for (int turn = 0; turn < FACINGS.size(); turn++) {
                for (int amount = 0; amount < OFFSETS.size(); amount++) {
                    // The 1x1 lighting fixture writes at relative y=3 outside its
                    // bounds. Job28 shared a pose with it, inheriting its pending tick.
                    var pos = new BlockPos(2 + 3 * amount, 6, 2 + 3 * turn);
                    requireCell(test, pos.below());
                    requireCell(test, pos);
                    requireCell(test, pos.above());
                    test.assertFalse(level.getBlockTicks().hasScheduledTick(test.absolutePos(pos), block),
                            "candlestick tick already queued at particle fixture cell: " + test.absolutePos(pos));
                    test.setBlock(pos.below(), Blocks.STONE);
                    var state = block.defaultBlockState().setValue(amountProperty, amount)
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, FACINGS.get(turn)).setValue(litProperty, true);
                    test.setBlock(pos, state);
                    test.assertBlockState(pos, state);
                    poses.add(new Pose(pos, amount, turn));
                }
            }
            long start = level.getGameTime();
            test.onEachTick(() -> {
                try {
                    long elapsed = level.getGameTime() - start;
                    if (elapsed == 21) {
                        for (var pose : poses) {
                            test.assertBlockPresent(block, pose.pos());
                            test.setBlock(pose.pos(), test.getBlockState(pose.pos()).setValue(litProperty, false));
                        }
                    }
                    if (elapsed >= 32) {
                        for (var pose : poses) checkPose(test, pose, start, emissions);
                        cleanup.run();
                        test.succeed();
                    }
                } catch (RuntimeException | AssertionError failure) {
                    cleanup.run();
                    throw failure;
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            cleanup.run();
            throw failure;
        }
    }

    private static void requireCell(GameTestHelper test, BlockPos relative) {
        var center = Vec3.atCenterOf(test.absolutePos(relative));
        test.assertTrue(test.getBounds().contains(center), "particle fixture cell outside its structure: " + relative);
    }

    private static void checkPose(GameTestHelper test, Pose pose, long start, List<Emission> emissions) {
        var center = Vec3.atCenterOf(test.absolutePos(pose.pos()));
        var actual = emissions.stream().filter(e -> Math.abs(e.packet().x() - center.x) < 1
                && Math.abs(e.packet().y() - center.y) < 1 && Math.abs(e.packet().z() - center.z) < 1).toList();
        String label = "amount=" + pose.amount() + " facing=" + FACINGS.get(pose.turns());
        var offsets = OFFSETS.get(pose.amount());
        test.assertValueEqual(actual.size(), 4 * offsets.size(), label + ": exactly two cycles and no unlit or duplicate emissions");
        int i = 0;
        double angle = Math.PI * pose.turns() / 2;
        for (int tick : new int[] {10, 20}) {
            for (var offset : offsets) {
                double x = center.x + offset.x * Math.cos(angle) - offset.z * Math.sin(angle);
                double z = center.z + offset.x * Math.sin(angle) + offset.z * Math.cos(angle);
                for (var type : List.of(ParticleTypes.FLAME, ParticleTypes.SMOKE)) {
                    var emission = actual.get(i++);
                    var packet = emission.packet();
                    test.assertValueEqual(emission.time() - start, (long) tick, label + ": cadence");
                    test.assertValueEqual(packet.particle(), type, label + ": flame then smoke in source order");
                    test.assertTrue(Math.abs(packet.x() - x) < 1e-7 && Math.abs(packet.y() - (center.y + offset.y)) < 1e-7
                                    && Math.abs(packet.z() - z) < 1e-7, label + ": source emission coordinates");
                    test.assertTrue(packet.count() == 1 && packet.xDist() == 0 && packet.yDist() == 0 && packet.zDist() == 0
                                    && packet.xMaxSpeed() == 0 && packet.yMaxSpeed() == 0 && packet.zMaxSpeed() == 0,
                            label + ": one particle without packet spread or extra velocity");
                }
            }
        }
    }
}
