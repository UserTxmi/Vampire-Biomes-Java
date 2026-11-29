package com.vampirebiomes.gameplay.test;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;

final class HunterTargetTests {
    private static final String VAMPIRE_TAG = "isVampire";
    private static final int TAG_TICK = 40;
    private static final int CHECK_TICK = 100;

    private HunterTargetTests() {}

    static void taggedPlayerAcquisition(GameTestHelper test) {
        var level = test.getLevel();
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 6; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                for (int y = 2; y <= 4; y++) test.setBlock(x, y, z, Blocks.AIR);
            }
        }
        var hunters = new Mob[3];
        var connection = new Connection(PacketFlow.SERVERBOUND);
        // The connected helper always reports Creative; connect the Survival mock instead.
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        Runnable cleanup = () -> {
            for (var hunter : hunters) if (hunter != null) hunter.discard();
            if (players.getPlayers().contains(player)) players.remove(player);
            channel.finishAndReleaseAll();
        };
        try {
            players.placeNewPlayer(connection, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 6))));
            test.assertTrue(level.players().contains(player) && !player.isCreative() && !player.isSpectator(),
                    "target fixture requires a tracked Survival player");
            // Deliberately mismatch the active roles and skins; a visual variant is not a combat role.
            hunters[0] = spawn(test, 1, 0, "melee");
            hunters[1] = spawn(test, 3, 1, "ranged");
            hunters[2] = spawn(test, 5, 2, null);
            for (var hunter : hunters) {
                test.assertTrue(hunter.hasLineOfSight(player) && hunter.distanceToSqr(player) < 16 * 16,
                        "target fixture requires an unobstructed player within 16 blocks");
            }
            float health = player.getHealth();
            test.onEachTick(() -> {
                try {
                    long tick = test.getTick();
                    for (int i = 0; i < hunters.length; i++) {
                        var hunter = hunters[i];
                        test.assertTrue(hunter.getLastHurtByMob() == null, "fixture must not trigger retaliation");
                        if (tick <= TAG_TICK || i == 2) {
                            test.assertTrue(hunter.getTarget() == null,
                                    i == 2 ? "role-absent Hunter acquired a target" : "Hunter targeted an ordinary player");
                        }
                    }
                    test.assertValueEqual(player.getHealth(), health, "target acquisition must not damage the player");
                    if (tick == TAG_TICK) player.addTag(VAMPIRE_TAG);
                    if (tick == CHECK_TICK) {
                        for (var hunter : hunters) test.assertTrue(hunter.tickCount >= TAG_TICK, "Hunter did not tick in the world");
                        test.assertTrue(hunters[0].getTarget() == player, "melee Hunter did not acquire the tagged player");
                        test.assertTrue(hunters[1].getTarget() == player, "ranged Hunter did not acquire the tagged player");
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

    private static Mob spawn(GameTestHelper test, int x, int skin, String role) {
        var level = test.getLevel();
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter"))
                .orElseThrow(() -> test.assertionException("Vampire Hunter is not registered"));
        if (!(type.create(level, EntitySpawnReason.COMMAND) instanceof Mob hunter)) {
            throw test.assertionException("Vampire Hunter did not create a mob");
        }
        var data = new CompoundTag();
        data.putInt("variant", skin);
        if (role != null) data.putString("combat_role", role);
        hunter.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
        hunter.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(x, 2, 1))));
        hunter.setPersistenceRequired();
        test.assertTrue(level.addFreshEntity(hunter), "could not add Hunter to the ticking level");
        return hunter;
    }
}
