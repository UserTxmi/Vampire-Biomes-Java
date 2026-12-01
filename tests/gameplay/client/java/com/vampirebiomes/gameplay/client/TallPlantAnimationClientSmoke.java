package com.vampirebiomes.gameplay.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;

/** Checks the live blocks atlas even when no plant block is registered. */
final class TallPlantAnimationClientSmoke {
    private static final String NS = "bg_vampirebiome";
    private record Binding(String name, String definition, boolean upper, boolean animated) {}
    private record Cycle(Identifier sprite, Object state, int frames, int ticks, int start) {}
    private static final List<Binding> BINDINGS = List.of(
            new Binding("eye_tall_plant", "nature/eye_plant.json", false, false),
            new Binding("eye_tall_plant", "nature/eye_plant.json", true, true),
            new Binding("soul_plant", "plasmatic/soul_plant.json", false, true),
            new Binding("soul_plant", "plasmatic/soul_plant.json", true, true));

    private TallPlantAnimationClientSmoke() {}

    static void check(Minecraft client, Path archive) {
        try (var zip = new ZipFile(archive.toFile())) {
            var bp = packRoot(zip, " BP/blocks/vb/nature/eye_plant.json");
            var rp = packRoot(zip, " RP/textures/flipbook_textures.json");
            var terrain = json(zip, rp + "/textures/terrain_texture.json").getAsJsonObject().getAsJsonObject("texture_data");
            var flipbooks = json(zip, rp + "/textures/flipbook_textures.json").getAsJsonArray();
            var atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
            // 26.3 exposes unique indices but not durations or the active cursor.
            // Match the atlas-owned animation state by its SpriteContents animation identity.
            var liveStates = (List<?>) field(atlas, "animatedTexturesStates");
            var cycles = new ArrayList<Cycle>();
            for (var binding : BINDINGS) {
                var half = binding.upper() ? "upper" : "lower";
                var block = json(zip, bp + "/blocks/vb/" + binding.definition()).getAsJsonObject().getAsJsonObject("minecraft:block");
                var blockId = Identifier.fromNamespaceAndPath(NS, binding.name());
                require(block.getAsJsonObject("description").get("identifier").getAsString().equals(blockId.toString()),
                        "unexpected source block binding " + blockId);
                var condition = (binding.upper() ? "" : "!") + "q.block_state('bg_vampirebiome:upper_block_bit')";
                JsonObject components = null;
                for (var entry : block.getAsJsonArray("permutations")) {
                    var perm = entry.getAsJsonObject();
                    if (perm.get("condition").getAsString().equals(condition)) components = perm.getAsJsonObject("components");
                }
                require(components != null, "missing source half binding " + blockId + "/" + half);
                var key = components.getAsJsonObject("minecraft:material_instances").getAsJsonObject("*").get("texture").getAsString();
                var path = terrain.getAsJsonObject(key).get("textures").getAsString();
                var png = bytes(zip, rp + "/" + path + ".png");
                var nativePath = "batch_tall_plant_" + binding.name() + "_" + half;
                var spriteId = RunicBlocksClientSmoke.checkSprite(client, nativePath,
                        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png)));
                var sprite = atlas.getSprite(spriteId);
                require(sprite != atlas.missingSprite() && sprite.contents().name().equals(spriteId),
                        "blocks atlas did not stitch " + spriteId + " from textures/block/" + nativePath + ".png");
                var contents = sprite.contents();
                require(contents.width() == 16 && contents.height() == 16 && contents.isAnimated() == binding.animated(),
                        spriteId + ": wrong live sprite dimensions or animation classification");
                var strip = ByteBuffer.wrap(png, 16, 8);
                int width = strip.getInt(), height = strip.getInt();
                var matching = new ArrayList<JsonObject>();
                for (var entry : flipbooks) {
                    var flip = entry.getAsJsonObject();
                    if (key.equals(flip.get("atlas_tile").getAsString())) matching.add(flip);
                }
                require(width == 16 && height % 16 == 0 && matching.size() == (binding.animated() ? 1 : 0),
                        key + ": unexpected original flipbook/strip");
                if (binding.animated()) {
                    var source = matching.getFirst();
                    require(source.size() == 3 && path.equals(source.get("flipbook_texture").getAsString()),
                            key + ": expected implicit strip order without custom frame/blend settings");
                    cycles.add(cycle(contents, liveStates, height / 16, source.get("ticks_per_frame").getAsInt()));
                } else {
                    require(height == 16, key + ": static source sprite must have one frame");
                }
                if (BuiltInRegistries.BLOCK.getOptional(blockId).isEmpty()) {
                    System.out.println("Tall plant animation scope: " + blockId + "/" + half
                            + " is atlas-only; native block/model selection requires block registration and blockstate binding");
                }
            }
            // Advance the real client atlas clock synchronously, not a replacement timer.
            int longest = cycles.stream().mapToInt(c -> c.frames() * c.ticks()).max().orElseThrow();
            for (int tick = 1; tick <= longest; tick++) {
                atlas.tick();
                for (var cycle : cycles) {
                    int cursor = (cycle.start() + tick) % (cycle.frames() * cycle.ticks());
                    require((int) field(cycle.state(), "frame") == cursor / cycle.ticks()
                                    && (int) field(cycle.state(), "subFrame") == cursor % cycle.ticks(),
                            cycle.sprite() + ": incorrect live frame at atlas tick " + tick);
                }
            }
            System.out.println("Tall plant animation client smoke PASS: 4 archive-selected atlas sprites; "
                    + "Eye lower static, Eye upper 7 frames at 4 ticks, Soul lower/upper 32 frames at 3 ticks; live atlas cycles checked");
        } catch (IOException | NoSuchAlgorithmException | ReflectiveOperationException e) {
            throw new AssertionError("Tall plant animation client smoke could not inspect the archive or 26.3 atlas", e);
        }
    }

    private static Cycle cycle(SpriteContents sprite, List<?> liveStates, int frames, int ticks) throws ReflectiveOperationException {
        require(frames > 1 && ticks > 0, sprite.name() + ": invalid original frame count/time");
        var animation = field(sprite, "animatedTexture");
        var schedule = (List<?>) field(animation, "frames");
        require(schedule.size() == frames && !(boolean) field(animation, "interpolateFrames"), sprite.name() + ": wrong loaded schedule");
        for (int i = 0; i < frames; i++) {
            var frame = schedule.get(i);
            require((int) field(frame, "index") == i && (int) field(frame, "time") == ticks,
                    sprite.name() + ": wrong source index or duration at frame " + i);
        }
        Object found = null;
        for (var state : liveStates) {
            if (field(state, "animationInfo") != animation) continue;
            require(found == null, sprite.name() + ": multiple atlas animation states");
            found = state;
        }
        require(found != null, sprite.name() + ": stitched sprite has no live atlas animation state");
        return new Cycle(sprite.name(), found, frames, ticks, (int) field(found, "frame") * ticks + (int) field(found, "subFrame"));
    }

    private static Object field(Object object, String name) throws ReflectiveOperationException {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static String packRoot(ZipFile zip, String suffix) {
        var names = zip.stream().map(entry -> entry.getName()).filter(name -> name.endsWith(suffix)).toList();
        require(names.size() == 1, "expected one archive entry ending with " + suffix);
        return names.getFirst().split("/", 2)[0];
    }

    private static JsonElement json(ZipFile zip, String path) throws IOException {
        var raw = new String(bytes(zip, path), StandardCharsets.UTF_8);
        return JsonParser.parseString(String.join("\n", raw.lines().filter(line -> !line.stripLeading().startsWith("//")).toList()));
    }

    private static byte[] bytes(ZipFile zip, String path) throws IOException {
        var entry = zip.getEntry(path);
        require(entry != null, "missing archive entry " + path);
        try (var stream = zip.getInputStream(entry)) {
            return stream.readAllBytes();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Tall plant animation client smoke: " + message);
    }
}
