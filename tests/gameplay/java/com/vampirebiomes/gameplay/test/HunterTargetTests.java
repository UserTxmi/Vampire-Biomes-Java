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
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
            connectPlayer(test, connection, player, 6);
            // Deliberately mismatch the active roles and skins; a visual variant is not a combat role.
            hunters[0] = spawn(test, 1, 0, "melee");
            hunters[1] = spawn(test, 3, 1, "ranged");
            // A non-crossbow item prevents firing without blocking target visibility.
            hunters[1].setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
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
            connectPlayer(test, connection, player, 6);
            test.assertFalse(player.entityTags().contains(VAMPIRE_TAG), "retaliation fixture needs an ordinary player");
            // Leave floor behind the victims for native knockback.
            hunters[0] = spawn(test, 2, 3, 0, "melee");
            hunters[1] = spawn(test, 3, 3, 1, "ranged");
            hunters[2] = spawn(test, 4, 3, 2, null);
            hunters[3] = spawn(test, 2, 2, 0, "melee");
            hunters[4] = spawn(test, 4, 2, 1, "ranged");
            hunters[1].setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
            hunters[4].setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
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

    static void meleeAction(GameTestHelper test, String role) {
        prepareRoom(test);
        var level = test.getLevel();
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        var hunter = spawn(test, 3, 0, role);
        Runnable cleanup = () -> {
            hunter.discard();
            if (players.getPlayers().contains(player)) players.remove(player);
            channel.finishAndReleaseAll();
        };
        try {
            connectPlayer(test, connection, player, 2);
            // The same sword and skin in every case isolate the persisted role gate.
            hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            var start = hunter.position();
            double distance = hunter.distanceToSqr(player);
            float health = player.getHealth();
            boolean melee = "melee".equals(role);
            test.assertTrue(player.getHealth() > 0 && !player.entityTags().contains(VAMPIRE_TAG)
                            && !hunter.isWithinMeleeAttackRange(player) && hunter.hasLineOfSight(player),
                    "melee fixture requires a visible ordinary player initially beyond reach");
            var approached = new boolean[1];
            test.onEachTick(() -> {
                try {
                    long tick = test.getTick();
                    test.assertTrue(hunter.getLastHurtByMob() == null, "melee fixture must not provoke retaliation");
                    if (tick <= TAG_TICK) {
                        test.assertTrue(hunter.getTarget() == null, "Hunter targeted an ordinary unprovoking player");
                        test.assertValueEqual(player.getHealth(), health, "Hunter damaged an ordinary unprovoking player");
                        if (tick == TAG_TICK) {
                            test.assertTrue(hunter.tickCount >= TAG_TICK - 1, "Hunter did not tick in the world");
                            player.addTag(VAMPIRE_TAG);
                        }
                    } else if (melee) {
                        if (player.getHealth() < health) {
                            test.assertTrue(approached[0], "melee Hunter inflicted damage before approaching");
                            test.assertTrue(player.getLastHurtByMob() == hunter, "melee damage was not attributed to the Hunter");
                            test.assertValueEqual(hunter.getAttributeBaseValue(Attributes.ATTACK_DAMAGE), 6.0,
                                    "melee Hunter base damage before the Java sword modifier");
                            cleanup.run();
                            test.succeed();
                            return;
                        }
                        approached[0] |= hunter.getTarget() == player && hunter.position().distanceToSqr(start) > 1
                                && hunter.distanceToSqr(player) < distance;
                    } else {
                        test.assertValueEqual(player.getHealth(), health, "non-melee Hunter damaged the tagged player");
                    }
                    if (tick == CHECK_TICK) {
                        if (melee) {
                            test.assertTrue(hunter.getTarget() == player, "melee Hunter did not select the tagged player");
                            test.assertTrue(approached[0], "melee Hunter did not approach the tagged player");
                            test.fail("melee Hunter did not damage the tagged player");
                        }
                        test.assertTrue(hunter.getTarget() == (role == null ? null : player),
                                "non-melee fixture did not preserve the expected target selection");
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

    static void rangedAction(GameTestHelper test, String role, boolean crossbow) {
        int tagTick = 100;
        int endTick = 300;
        int minimumShotInterval = 50; // Both Bedrock interval endpoints are 2.5 seconds.
        prepareRoom(test, 12);
        if ("melee".equals(role)) {
            // Span the arena so melee pathfinding cannot close the gap or duck under the floating step.
            // The eye ray to the raised player passes above the fence's collision shape.
            for (int x = 0; x < 20; x++) test.setBlock(x, 2, 5, Blocks.OAK_FENCE);
        }
        var level = test.getLevel();
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var player = (ServerPlayer) test.makeMockServerPlayer(GameType.SURVIVAL);
        var channel = new EmbeddedChannel(connection);
        var players = level.getServer().getPlayerList();
        var hunter = spawn(test, 3, 1, role);
        var bounds = test.getBounds();
        Runnable cleanup = () -> {
            level.getEntitiesOfClass(Projectile.class, bounds,
                    projectile -> projectile.getOwner() == hunter).forEach(projectile -> projectile.discard());
            hunter.discard();
            if (players.getPlayers().contains(player)) players.remove(player);
            channel.finishAndReleaseAll();
        };
        try {
            // The raised support rules out melee contact without occluding a crossbow shot.
            connectPlayer(test, connection, player, new BlockPos(3, 6, 12));
            hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(crossbow ? Items.CROSSBOW : Items.STICK));
            test.assertTrue(!player.entityTags().contains(VAMPIRE_TAG) && hunter.hasLineOfSight(player)
                            && hunter.distanceToSqr(player) < 16 * 16 && !hunter.isWithinMeleeAttackRange(player),
                    "ranged fixture requires a visible ordinary player within 16 blocks and beyond melee reach");
            boolean shouldFire = "ranged".equals(role) && crossbow;
            float startingHealth = player.getHealth();
            long[] firstShot = {-1};
            test.onEachTick(() -> {
                try {
                    long tick = test.getTick();
                    test.assertTrue(hunter.getLastHurtByMob() == null, "ranged fixture must not provoke retaliation");
                    if ("melee".equals(role)) {
                        test.assertValueEqual(player.getHealth(), startingHealth, "separated melee fixture lost player health");
                        test.assertTrue(hunter.hasLineOfSight(player) && hunter.distanceToSqr(player) < 16 * 16
                                        && !hunter.isWithinMeleeAttackRange(player),
                                "separated melee fixture must remain visible and within range without melee contact");
                    }
                    if (tick <= tagTick) {
                        test.assertTrue(hunter.getTarget() == null, "Hunter targeted an ordinary unprovoking player");
                    }
                    for (var shot : level.getEntitiesOfClass(Projectile.class,
                            bounds, projectile -> projectile.getOwner() == hunter)) {
                        test.assertTrue(shouldFire && tick > tagTick, "Hunter fired without the required role, crossbow, and target");
                        test.assertValueEqual(shot.getType(), EntityTypes.ARROW, "Hunter projectile type");
                        test.assertTrue(hunter.getTarget() == player && hunter.distanceToSqr(player) <= 16 * 16,
                                "Hunter fired without the tagged player target within 16 blocks");
                        // Remove only after observing the real shot; keep the target alive for cadence measurement.
                        shot.discard();
                        if (firstShot[0] < 0) {
                            firstShot[0] = tick;
                        } else {
                            test.assertTrue(tick - firstShot[0] >= minimumShotInterval,
                                    "Hunter fired again in less than 50 ticks: " + (tick - firstShot[0]));
                            cleanup.run();
                            test.succeed();
                            return;
                        }
                    }
                    if (tick == tagTick) {
                        test.assertTrue(hunter.tickCount >= tagTick - 1, "Hunter did not tick in the world");
                        player.addTag(VAMPIRE_TAG);
                    } else if (tick == endTick) {
                        test.assertTrue(hunter.getTarget() == (role == null ? null : player),
                                "ranged fixture did not preserve expected target selection");
                        if (shouldFire) {
                            test.assertTrue(firstShot[0] >= 0, "ranged Hunter did not fire a native arrow");
                            test.fail("ranged Hunter did not fire a second arrow within the observation window");
                        }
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
        prepareRoom(test, 6);
    }

    private static void prepareRoom(GameTestHelper test, int endZ) {
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= endZ; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                for (int y = 2; y <= 4; y++) test.setBlock(x, y, z, Blocks.AIR);
            }
        }
    }

    private static void connectPlayer(GameTestHelper test, Connection connection, ServerPlayer player, int y) {
        connectPlayer(test, connection, player, new BlockPos(3, y, 6));
    }

    private static void connectPlayer(GameTestHelper test, Connection connection, ServerPlayer player, BlockPos pos) {
        var level = test.getLevel();
        level.getServer().getPlayerList().placeNewPlayer(connection, player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false));
        // The floating step is above melee reach but keeps the player's eyes below the GameTest barrier ceiling.
        if (pos.getY() > 2) test.setBlock(pos.below(), Blocks.STONE);
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(pos)));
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
