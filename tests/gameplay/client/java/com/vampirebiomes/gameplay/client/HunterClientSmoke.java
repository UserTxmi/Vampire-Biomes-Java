package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.TagValueInput;

public final class HunterClientSmoke implements ClientModInitializer {
    private static final Identifier HUNTER = id("vampire_hunter");
    private static final String[] SKINS = {"vampire_hunter", "vampire_hunter_green", "vampire_hunter_brown"};
    private static final int TRACKING_TIMEOUT_TICKS = 200;
    private boolean worldRequested;
    private boolean finished;
    private CompletableFuture<int[]> spawned;
    private int trackingTicks;
    private int groundedTicks;
    private CompletableFuture<Grounding> grounding;
    private Grounding serverGrounding;
    private HunterMeleeCheck melee;
    private HunterRangedCheck ranged;
    private HunterShootingCheck shooting;
    private CompletableFuture<int[]> jumpSpawned;
    private int jumpTrackingTicks;

    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean(RitualFountainClientSmoke.ENABLED) || Boolean.getBoolean(RunicBlocksClientSmoke.ENABLED)) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (finished || !client.isGameLoadFinished()) return;
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(HUNTER)
                    .orElseThrow(() -> new AssertionError("Hunter client smoke: missing entity type " + HUNTER));
            var lookup = new EntityRenderState();
            lookup.entityType = type;
            if (!(client.getEntityRenderDispatcher().getRenderer(lookup) instanceof LivingEntityRenderer<?, ?, ?> renderer)) {
                throw new AssertionError("Hunter client smoke: missing living renderer for " + HUNTER);
            }
            if (!worldRequested) {
                worldRequested = true;
                var settings = new LevelSettings("Hunter render smoke", GameType.CREATIVE,
                        new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true,
                        WorldDataConfiguration.DEFAULT);
                // An isolated, disposable integrated world gives the client real registry and entity contexts.
                client.createWorldOpenFlows().createFreshLevel("hunter-smoke-" + System.nanoTime(), settings,
                        new WorldOptions(73L, false, false), WorldPresets::createNormalWorldDimensions, new TitleScreen());
                return;
            }
            if (client.level == null || client.player == null) return;
            if (spawned == null) {
                var model = client.getResourceManager().getResource(id("models/entity/vampire_hunter.json"))
                        .orElseThrow(() -> new AssertionError("Hunter client smoke: geometry fixture missing"));
                HunterMeshCheck.assertMesh(renderer.getModel(), model);
                var server = client.getSingleplayerServer();
                var playerId = client.player.getUUID();
                spawned = server.submit(() -> spawn(type, server.getPlayerList().getPlayer(playerId), 3));
                return;
            }
            if (melee == null) trackingTicks++;
            if (!spawned.isDone()) {
                if (trackingTicks > TRACKING_TIMEOUT_TICKS) throw new AssertionError("Hunter client smoke: server spawn did not complete");
                return;
            }
            var ids = spawned.join();
            var hunters = new VampireHunter[SKINS.length];
            var tracking = new ArrayList<String>();
            for (int variant = 0; variant < SKINS.length; variant++) {
                var entity = client.level.getEntity(ids[variant]);
                if (entity instanceof VampireHunter hunter && hunter.getVariant() == variant) {
                    hunters[variant] = hunter;
                } else {
                    tracking.add("id=" + ids[variant] + " expectedVariant=" + variant + " actual="
                            + (entity instanceof VampireHunter hunter ? hunter.getVariant() : entity));
                }
            }
            if (!tracking.isEmpty()) {
                if (trackingTicks > TRACKING_TIMEOUT_TICKS || melee != null) {
                    throw new AssertionError("Hunter client smoke: tracked Hunter ID/variant mismatch " + tracking);
                }
                return;
            }
            var geometry = client.getResourceManager().getResource(id("models/entity/vampire_hunter.json"))
                    .orElseThrow(() -> new AssertionError("Hunter client smoke: geometry fixture missing"));
            if (melee == null) {
                if (grounding != null && grounding.isDone()) {
                    serverGrounding = grounding.join();
                    grounding = null;
                }
                if (grounding == null && (serverGrounding == null || !serverGrounding.ready())) {
                    var server = client.getSingleplayerServer();
                    var playerId = client.player.getUUID();
                    grounding = server.submit(() -> checkServerGrounding(server.getPlayerList().getPlayer(playerId), ids));
                }
                boolean clientReady = true;
                for (var hunter : hunters) clientReady &= hunter.onGround() && hasFloorSupport(hunter);
                // Let the source's 0.10-second landing blend finish before taking idle samples.
                groundedTicks = clientReady && serverGrounding != null && serverGrounding.ready() ? groundedTicks + 1 : 0;
                if (groundedTicks < 3) {
                    if (trackingTicks > TRACKING_TIMEOUT_TICKS) {
                        throw new AssertionError("Hunter client smoke: tracked variants lack stable ground: server="
                                + serverGrounding + ", client=" + java.util.Arrays.stream(hunters)
                                        .map(HunterClientSmoke::describeGround).toList());
                    }
                    return;
                }
                checkCreativeEgg(client);
                for (int variant = 0; variant < SKINS.length; variant++) {
                    var expected = id("textures/entity/" + SKINS[variant] + ".png");
                    var selected = texture(renderer, hunters[variant]);
                    if (!expected.equals(selected) || client.getResourceManager().getResource(selected).isEmpty()) {
                        throw new AssertionError("Hunter client smoke: variant " + variant + " expected " + expected + ", got " + selected);
                    }
                }
                melee = new HunterMeleeCheck();
            }
            if (ranged == null) {
                if (!melee.tick(client, renderer, hunters, geometry)) return;
                ranged = new HunterRangedCheck();
            }
            if (shooting == null) {
                if (!ranged.tick(client, renderer, hunters, geometry)) return;
                shooting = new HunterShootingCheck();
            }
            if (jumpSpawned == null) {
                if (!shooting.tick(client, renderer, hunters, geometry)) return;
                var server = client.getSingleplayerServer();
                var playerId = client.player.getUUID();
                // Keep synthetic locomotion and jump inputs off the live action fixtures' render clocks.
                jumpSpawned = server.submit(() -> spawn(type, server.getPlayerList().getPlayer(playerId), -10));
                return;
            }
            if (++jumpTrackingTicks > TRACKING_TIMEOUT_TICKS) {
                throw new AssertionError("Hunter client smoke: timed out tracking jump fixture variants");
            }
            if (!jumpSpawned.isDone()) return;
            var jumpIds = jumpSpawned.join();
            for (int variant = 0; variant < SKINS.length; variant++) {
                if (!(client.level.getEntity(jumpIds[variant]) instanceof VampireHunter hunter)
                        || hunter.getVariant() != variant) return;
                hunters[variant] = hunter;
            }
            HunterLocomotionCheck.check(renderer, hunters, geometry);
            HunterJumpCheck.check(renderer, hunters, geometry);
            finished = true;
            System.out.println("Hunter client smoke PASS: dispatcher, 320 rest faces, three variant textures, locomotion, jump, melee, reload and shooting samples");
            client.stop();
        });
    }

    private static int[] spawn(EntityType<?> type, net.minecraft.server.level.ServerPlayer player, int offsetX) {
        if (player == null) throw new AssertionError("Hunter client smoke: integrated server player missing");
        var level = player.level();
        var floor = player.blockPosition().offset(offsetX, 3, 0);
        for (var pos : BlockPos.betweenClosed(floor.offset(0, 0, -1), floor.offset(6, 0, 1))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            for (int height = 1; height <= 3; height++) {
                level.setBlockAndUpdate(pos.above(height), Blocks.AIR.defaultBlockState());
            }
        }
        var ids = new int[SKINS.length];
        for (int variant = 0; variant < ids.length; variant++) {
            if (!(type.create(level, EntitySpawnReason.COMMAND) instanceof VampireHunter hunter)) {
                throw new AssertionError("Hunter client smoke: expected a server Vampire Hunter");
            }
            var tag = new CompoundTag();
            tag.putInt("variant", variant);
            hunter.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
            // No combat role is loaded, so the action goals stay inactive without disabling gravity/travel.
            hunter.snapTo(floor.getX() + 1.5 + variant * 2, floor.getY() + 1.25, floor.getZ() + 0.5);
            if (!level.addFreshEntity(hunter)) {
                throw new AssertionError("Hunter client smoke: could not spawn variant " + variant);
            }
            ids[variant] = hunter.getId();
        }
        return ids;
    }

    private record Grounding(boolean ready, List<String> entities) {}

    private static Grounding checkServerGrounding(net.minecraft.server.level.ServerPlayer player, int[] ids) {
        var details = new ArrayList<String>();
        var hunters = new ArrayList<VampireHunter>();
        for (int id : ids) {
            if (player.level().getEntity(id) instanceof VampireHunter hunter) {
                details.add(describeGround(hunter));
                if (hunter.onGround() && hasFloorSupport(hunter)) hunters.add(hunter);
            } else {
                details.add("missing id=" + id);
            }
        }
        boolean ready = hunters.size() == ids.length;
        if (ready) {
            // A stationary tracked mob may not receive another movement packet. Send its actual
            // server rotation and ground bit through vanilla's normal client movement handler.
            for (var hunter : hunters) {
                player.connection.send(new ClientboundMoveEntityPacket.Rot(hunter.getId(),
                        Mth.packDegrees(hunter.getYRot()), Mth.packDegrees(hunter.getXRot()), hunter.onGround()));
            }
        }
        return new Grounding(ready, details);
    }

    private static boolean hasFloorSupport(VampireHunter hunter) {
        var bounds = hunter.getBoundingBox();
        return hunter.level().noBlockCollision(hunter, bounds)
                && !hunter.level().noBlockCollision(hunter, bounds.move(0, -0.02, 0));
    }

    static String describeGround(VampireHunter hunter) {
        return "id=" + hunter.getId() + " variant=" + hunter.getVariant() + " pos=" + hunter.position()
                + " velocity=" + hunter.getDeltaMovement() + " groundBit=" + hunter.onGround()
                + " support=" + hasFloorSupport(hunter) + " below="
                + hunter.level().getBlockState(BlockPos.containing(hunter.getX(), hunter.getY() - 0.02, hunter.getZ()));
    }

    private static void checkCreativeEgg(net.minecraft.client.Minecraft client) {
        var eggId = id("vampire_hunter_spawn_egg");
        var egg = BuiltInRegistries.ITEM.getOptional(eggId)
                .orElseThrow(() -> new AssertionError("Hunter client smoke: missing item " + eggId));
        CreativeModeTabs.tryRebuildTabContents(client.level.enabledFeatures(), false, client.level.registryAccess());
        var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(Identifier.withDefaultNamespace("spawn_eggs"))
                .orElseThrow(() -> new AssertionError("Hunter client smoke: missing Creative Spawn Eggs tab"));
        if (tab.getDisplayItems().stream().noneMatch(stack -> stack.is(egg))) {
            throw new AssertionError("Hunter client smoke: " + eggId + " missing from Creative Spawn Eggs tab");
        }
    }

    @SuppressWarnings("unchecked")
    private static Identifier texture(LivingEntityRenderer<?, ?, ?> renderer, LivingEntity hunter) {
        var living = (LivingEntityRenderer<LivingEntity, LivingEntityRenderState, ?>) renderer;
        return living.getTextureLocation(living.createRenderState(hunter, 0F));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
