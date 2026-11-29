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
    private static final int HIT_TICK = 40;
    private static final int CHECK_TICK = 100;

    private HunterTargetTests() {}

    static void taggedPlayerAcquisition(GameTestHelper test) {
        var level = test.getLevel();
        prepareRoom(test);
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
            connectPlayer(test, connection, player);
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

    static void playerRetaliation(GameTestHelper test) {
        var level = test.getLevel();
        prepareRoom(test);
        var hunters = new Mob[6];
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        Runnable cleanup = () -> {
            for (var hunter : hunters) if (hunter != null) hunter.discard();
            if (players.getPlayers().contains(player)) players.remove(player);
            channel.finishAndReleaseAll();
        };
        try {
            connectPlayer(test, connection, player);
            test.assertFalse(player.entityTags().contains(VAMPIRE_TAG), "retaliation fixture needs an ordinary player");
            // Leave floor behind the victims for native knockback.
            hunters[0] = spawn(test, 2, 3, 0, "melee");
            hunters[1] = spawn(test, 3, 3, 1, "ranged");
            hunters[2] = spawn(test, 4, 3, 2, null);
            hunters[3] = spawn(test, 2, 2, 0, "melee");
            hunters[4] = spawn(test, 4, 2, 1, "ranged");
            hunters[5] = spawn(test, 3, 5, 2, null);
            var nonplayer = hunters[5];
            float playerHealth = player.getHealth();
            var healthAfterHit = new float[5];
            test.onEachTick(() -> {
                try {
                    long tick = test.getTick();
                    test.assertValueEqual(player.getHealth(), playerHealth, "retaliation targeting must not damage the player");
                    for (int i = 0; i < healthAfterHit.length; i++) {
                        var hunter = hunters[i];
                        if (tick <= HIT_TICK || i >= 2) {
                            test.assertTrue(hunter.getTarget() == null, "unexpected retaliation target on Hunter " + i);
                        }
                        if (tick == HIT_TICK) {
                            test.assertTrue(hunter.tickCount >= HIT_TICK - 1, "Hunter did not tick in the world");
                            float before = hunter.getHealth();
                            var damage = i < 3 ? level.damageSources().playerAttack(player)
                                    : level.damageSources().mobAttack(nonplayer);
                            test.assertTrue(hunter.hurtServer(level, damage, 2F), "native hit was rejected on Hunter " + i);
                            healthAfterHit[i] = hunter.getHealth();
                            test.assertTrue(healthAfterHit[i] < before, "native hit did not lower Hunter health " + i);
                            test.assertTrue(hunter.getLastHurtByMob() == (i < 3 ? player : nonplayer),
                                    "native hit did not record the correct aggressor on Hunter " + i);
                        } else if (tick > HIT_TICK) {
                            test.assertValueEqual(hunter.getHealth(), healthAfterHit[i], "unexpected additional Hunter damage " + i);
                        }
                    }
                    if (tick == CHECK_TICK) {
                        test.assertTrue(hunters[0].getTarget() == player, "melee Hunter did not target its ordinary player attacker");
                        test.assertTrue(hunters[1].getTarget() == player, "ranged Hunter did not target its ordinary player attacker");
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

    private static void prepareRoom(GameTestHelper test) {
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 6; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                for (int y = 2; y <= 4; y++) test.setBlock(x, y, z, Blocks.AIR);
            }
        }
    }

    private static void connectPlayer(GameTestHelper test, Connection connection, ServerPlayer player) {
        var level = test.getLevel();
        level.getServer().getPlayerList().placeNewPlayer(connection, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false));
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 6))));
        test.assertTrue(level.players().contains(player) && !player.isCreative() && !player.isSpectator(),
                "target fixture requires a tracked Survival player");
    }

    private static Mob spawn(GameTestHelper test, int x, int skin, String role) {
        return spawn(test, x, 1, skin, role);
    }

    private static Mob spawn(GameTestHelper test, int x, int z, int skin, String role) {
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
        hunter.setPos(Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(x, 2, z))));
        hunter.setPersistenceRequired();
        test.assertTrue(level.addFreshEntity(hunter), "could not add Hunter to the ticking level");
        return hunter;
    }
}
