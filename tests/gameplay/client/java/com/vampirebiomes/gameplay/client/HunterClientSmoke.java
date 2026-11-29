package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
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
    private HunterMeleeCheck melee;
    private HunterRangedCheck ranged;
    private HunterShootingCheck shooting;

    @Override
    public void onInitializeClient() {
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
                spawned = server.submit(() -> spawn(type, server.getPlayerList().getPlayer(playerId)));
                return;
            }
            if (++trackingTicks > TRACKING_TIMEOUT_TICKS) {
                throw new AssertionError("Hunter client smoke: timed out tracking all three synchronized variants");
            }
            if (!spawned.isDone()) return;
            var ids = spawned.join();
            var hunters = new VampireHunter[SKINS.length];
            for (int variant = 0; variant < SKINS.length; variant++) {
                if (!(client.level.getEntity(ids[variant]) instanceof VampireHunter hunter)
                        || hunter.getVariant() != variant) {
                    return; // The entity spawn and synchronized data can arrive in separate packets.
                }
                hunters[variant] = hunter;
            }
            for (int variant = 0; variant < SKINS.length; variant++) {
                var expected = id("textures/entity/" + SKINS[variant] + ".png");
                var selected = texture(renderer, hunters[variant]);
                if (!expected.equals(selected) || client.getResourceManager().getResource(selected).isEmpty()) {
                    throw new AssertionError("Hunter client smoke: variant " + variant + " expected " + expected + ", got " + selected);
                }
            }
            var geometry = client.getResourceManager().getResource(id("models/entity/vampire_hunter.json"))
                    .orElseThrow(() -> new AssertionError("Hunter client smoke: geometry fixture missing"));
            if (melee == null) {
                HunterLocomotionCheck.check(renderer, hunters, geometry);
                HunterJumpCheck.check(renderer, hunters, geometry);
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
            if (!shooting.tick(client, renderer, hunters, geometry)) return;
            finished = true;
            System.out.println("Hunter client smoke PASS: dispatcher, 320 rest faces, three variant textures, locomotion, jump, melee, reload and shooting samples");
            client.stop();
        });
    }

    private static int[] spawn(EntityType<?> type, net.minecraft.server.level.ServerPlayer player) {
        if (player == null) throw new AssertionError("Hunter client smoke: integrated server player missing");
        var level = player.level();
        var position = player.position();
        var ids = new int[SKINS.length];
        for (int variant = 0; variant < ids.length; variant++) {
            if (!(type.create(level, EntitySpawnReason.COMMAND) instanceof VampireHunter hunter)) {
                throw new AssertionError("Hunter client smoke: expected a server Vampire Hunter");
            }
            var tag = new CompoundTag();
            tag.putInt("variant", variant);
            hunter.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
            hunter.setNoAi(true);
            hunter.snapTo(position.x + variant - 1, position.y + 3, position.z);
            if (!level.addFreshEntity(hunter)) {
                throw new AssertionError("Hunter client smoke: could not spawn variant " + variant);
            }
            ids[variant] = hunter.getId();
        }
        return ids;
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
