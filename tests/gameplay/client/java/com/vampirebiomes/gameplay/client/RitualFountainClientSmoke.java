package com.vampirebiomes.gameplay.client;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.joml.Vector3f;

public final class RitualFountainClientSmoke implements ClientModInitializer {
    static final String ENABLED = "vampirebiomes.smoke.ritualFountain";
    // Source geometry: 36 nonzero-UV shell faces plus 10/12/10/10/8 liquid faces.
    private static final int[] FACES = {46, 48, 46, 46, 44};
    private static final int[] MIXED_ALPHA_FACES = {4, 5, 4, 4, 0};
    private static final Identifier BLOCK = id("ritual_fountain");
    private static final Identifier FOUNTAIN_SPRITE = id("block/ritual_fountain");
    private static final Identifier PARTICLE_SPRITE = id("block/runic_block");
    private boolean finished;

    @Override
    public void onInitializeClient() {
        if (!Boolean.getBoolean(ENABLED)) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (finished || !client.isGameLoadFinished()) return;
            checkModels(client);
            finished = true;
            System.out.println("Ritual Fountain client smoke PASS: ten baked states, source face counts, cutout faces and Runic particle sprite");
            client.stop();
        });
    }

    private static void checkModels(Minecraft client) {
        var fountain = BuiltInRegistries.BLOCK.getOptional(BLOCK)
                .orElseThrow(() -> new AssertionError("Missing Ritual Fountain block " + BLOCK));
        if (!(fountain.getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty liquid)
                || !(fountain.getStateDefinition().getProperty("half_level") instanceof BooleanProperty half)) {
            throw new AssertionError("Ritual Fountain liquid and half-level state properties missing");
        }
        var models = client.getModelManager().getBlockStateModelSet();
        for (int level = 0; level < FACES.length; level++) {
            List<BakedQuad> wholeQuads = null;
            for (boolean halfLevel : new boolean[]{false, true}) {
                String label = "Ritual Fountain level=" + level + " half=" + halfLevel;
                var state = fountain.defaultBlockState().setValue(liquid, level).setValue(half, halfLevel);
                var model = models.get(state);
                require(model != models.missingModel(), label + ": missing baked model");
                var particle = models.getParticleMaterial(state).sprite().contents().name();
                require(PARTICLE_SPRITE.equals(particle), label + ": expected Runic particle sprite, got " + particle);
                var parts = new ArrayList<BlockStateModelPart>();
                model.collectParts(RandomSource.create(0L), parts);
                var quads = new ArrayList<BakedQuad>();
                for (var part : parts) {
                    quads.addAll(part.getQuads(null));
                    for (Direction direction : Direction.values()) quads.addAll(part.getQuads(direction));
                }
                require(quads.size() == FACES[level], label + ": expected " + FACES[level] + " baked faces, got " + quads.size());
                int cutout = 0;
                for (var quad : quads) {
                    var material = quad.materialInfo();
                    var sprite = material.sprite();
                    require(FOUNTAIN_SPRITE.equals(sprite.contents().name()), label + ": wrong face sprite " + sprite.contents().name());
                    var edge1 = new Vector3f(quad.position1()).sub(quad.position0());
                    var edge2 = new Vector3f(quad.position2()).sub(quad.position0());
                    require(edge1.cross(edge2).lengthSquared() > 0, label + ": degenerate baked face " + quad.direction());
                    require(material.layer() != ChunkSectionLayer.TRANSLUCENT, label + ": source uses alpha test, not blending");
                    if (material.layer() == ChunkSectionLayer.CUTOUT) cutout++;
                }
                // The source PNG has binary alpha. Mixed-alpha regions must be cutout; a fully
                // transparent UV region may also bake as cutout, so do not require an exact total.
                require(cutout >= MIXED_ALPHA_FACES[level], label + ": expected at least " + MIXED_ALPHA_FACES[level]
                        + " cutout faces, got " + cutout);
                if (halfLevel) require(quads.equals(wholeQuads), label + ": half flag changed baked geometry or materials");
                else wholeQuads = quads;
            }
        }
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
