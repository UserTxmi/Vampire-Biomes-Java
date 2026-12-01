package com.vampirebiomes.gameplay.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import org.joml.Vector3f;

/** Uses virtual block states: no placements, asynchronous waits, or shared fixture cells. */
final class NativeTrapdoorClientSmoke {
    private static final String NS = "bg_vampirebiome";
    private static final List<String> FAMILIES = List.of("dead", "profane", "plasmatic");
    private static final float EPSILON = 0.0001F;
    private record Vertex(Vector3f position, float u, float v) {}

    private NativeTrapdoorClientSmoke() {}

    static void check(Minecraft client, Path archive) {
        try (var zip = new ZipFile(archive.toFile())) {
            // Toolkit 0.7.4 #19 rejects the GUI-only display transform. Read
            // the original geometry, permutations and terrain atlas directly.
            var rp = packRoot(zip, " RP/models/blocks/bg/trapdoor.json");
            var bp = packRoot(zip, " BP/blocks/vb/dead/trapdoor.json");
            var geometry = onlyObject(json(zip, rp + "/models/blocks/bg/trapdoor.json").getAsJsonArray("minecraft:geometry"));
            var desc = geometry.getAsJsonObject("description");
            var bone = onlyObject(geometry.getAsJsonArray("bones"));
            var cube = onlyObject(bone.getAsJsonArray("cubes"));
            require(!bone.has("rotation") && !cube.has("rotation") && !cube.has("inflate"), "unexpected source local transform");
            var gui = geometry.getAsJsonObject("item_display_transforms").getAsJsonObject("gui");
            require(gui.size() == 2 && !gui.get("fit_to_frame").getAsBoolean(), "unexpected source GUI display");
            var guiTranslation = vector(gui.getAsJsonArray("translation")).div(16);
            int width = desc.get("texture_width").getAsInt(), height = desc.get("texture_height").getAsInt();
            var terrain = json(zip, rp + "/textures/terrain_texture.json").getAsJsonObject("texture_data");
            var icons = json(zip, rp + "/textures/item_texture.json").getAsJsonObject("texture_data");
            int bindings = 0, blockFaces = 0, itemFaces = 0;
            for (var family : FAMILIES) {
                var name = family + "_trapdoor";
                var id = Identifier.fromNamespaceAndPath(NS, name);
                var block = json(zip, bp + "/blocks/vb/" + family + "/trapdoor.json").getAsJsonObject("minecraft:block");
                var components = block.getAsJsonObject("components");
                require(components.get("minecraft:geometry").equals(desc.get("identifier")), id + ": wrong archive geometry binding");
                var material = components.getAsJsonObject("minecraft:material_instances").getAsJsonObject("*");
                var sourceSprite = terrain.getAsJsonObject(material.get("texture").getAsString()).get("textures").getAsString();
                var digest = MessageDigest.getInstance("SHA-256").digest(bytes(zip, rp + "/" + sourceSprite + ".png"));
                var sprite = RunicBlocksClientSmoke.checkSprite(client, name, HexFormat.of().formatHex(digest));
                var item = BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> new AssertionError("Missing " + id));
                require(item instanceof BlockItem blockItem && blockItem.getBlock() instanceof TrapDoorBlock
                        && id.equals(BuiltInRegistries.BLOCK.getKey(blockItem.getBlock())), id + ": not a matching trapdoor BlockItem");
                var nativeBlock = ((BlockItem) item).getBlock();
                var permutations = block.getAsJsonArray("permutations");
                require(permutations.size() == 16, id + ": expected sixteen source visual permutations");
                for (var facing : Direction.Plane.HORIZONTAL) {
                    for (var half : Half.values()) {
                        for (boolean open : new boolean[] {false, true}) {
                            var state = nativeBlock.defaultBlockState().setValue(TrapDoorBlock.FACING, facing)
                                    .setValue(TrapDoorBlock.HALF, half).setValue(TrapDoorBlock.OPEN, open)
                                    .setValue(TrapDoorBlock.POWERED, false).setValue(TrapDoorBlock.WATERLOGGED, false);
                            var rotation = rotation(permutations, facing.getOpposite(), half, open);
                            var particle = client.getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
                            require(sprite.equals(particle.contents().name()), state + ": wrong particle sprite");
                            blockFaces += checkFaces(RunicBlocksClientSmoke.bakedQuads(client, state), cube, rotation,
                                    width, height, sprite, state.toString());
                            bindings++;
                        }
                    }
                }
                var sourceItem = json(zip, bp + "/items/bg/" + family + "/trapdoor.json").getAsJsonObject("minecraft:item");
                var sourceItemComponents = sourceItem.getAsJsonObject("components");
                require(id.toString().equals(sourceItemComponents.getAsJsonObject("minecraft:block_placer").get("block").getAsString())
                                && !sourceItemComponents.has("minecraft:icon") && !icons.has(name) && !icons.has(id.toString()),
                        id + ": inventory should use the block mesh and terrain sprite");
                var guiQuads = guiQuads(client, new ItemStack(item), guiTranslation, name);
                itemFaces += checkFaces(guiQuads, cube, rotation(permutations, Direction.NORTH, Half.BOTTOM, false),
                        width, height, sprite, name + " GUI");
            }
            require(bindings == 48 && blockFaces == 288 && itemFaces == 18, "unexpected visual coverage");
            System.out.println("Native trapdoor client smoke PASS: 48 visual bindings, 288 archive-matched directed block faces, "
                    + "3 GUI meshes (18 directed faces), source terrain sprites and GUI translation");
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new AssertionError("Could not read original trapdoor art from " + archive, e);
        }
    }

    private static Vector3f rotation(JsonArray permutations, Direction sourceFacing, Half half, boolean open) {
        var condition = "q.block_state('minecraft:vertical_half') == '" + half.getSerializedName()
                + "' && q.block_state('minecraft:cardinal_direction') == '" + sourceFacing.getSerializedName()
                + "' && " + (open ? "" : "!") + "q.block_state('" + NS + ":open')";
        for (var entry : permutations) {
            var permutation = entry.getAsJsonObject();
            if (condition.equals(permutation.get("condition").getAsString())) {
                var transform = permutation.getAsJsonObject("components").getAsJsonObject("minecraft:transformation");
                require(transform.size() == 1 && transform.has("rotation"), condition + ": expected only source rotation");
                return vector(transform.getAsJsonArray("rotation"));
            }
        }
        throw new AssertionError("Missing source trapdoor permutation: " + condition);
    }

    private static int checkFaces(List<BakedQuad> quads, JsonObject cube, Vector3f rotation, int width, int height,
                                  Identifier sprite, String label) {
        var faces = cube.getAsJsonObject("uv");
        require(faces.size() == 6 && quads.size() == 6, label + ": expected exactly six baked faces, got " + quads.size());
        var origin = vector(cube.getAsJsonArray("origin"));
        var size = vector(cube.getAsJsonArray("size"));
        var remaining = new ArrayList<>(quads);
        for (var entry : faces.entrySet()) {
            var face = Direction.valueOf(entry.getKey().toUpperCase(Locale.ROOT));
            var uv = entry.getValue().getAsJsonObject();
            var start = uv.getAsJsonArray("uv");
            var span = uv.getAsJsonArray("uv_size");
            var vertices = new ArrayList<Vertex>(4);
            for (int i = 0; i < 8; i++) {
                int x = i & 1, y = (i >> 1) & 1, z = (i >> 2) & 1;
                if (face.getAxis().choose(x, y, z) != (face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) continue;
                int u = switch (face) {
                    case NORTH -> 1 - x;
                    case EAST -> 1 - z;
                    case WEST -> z;
                    default -> x;
                };
                int v = switch (face) {
                    case UP -> z;
                    case DOWN -> 1 - z;
                    default -> 1 - y;
                };
                var point = new Vector3f(x, y, z).mul(size).add(origin).sub(0, 8, 0);
                vertices.add(new Vertex(rotate(point, rotation).div(16).add(0.5F, 0.5F, 0.5F),
                        (start.get(0).getAsFloat() + u * span.get(0).getAsFloat()) / width,
                        (start.get(1).getAsFloat() + v * span.get(1).getAsFloat()) / height));
            }
            var normal = rotate(new Vector3f(face.step()), rotation);
            var positions = vertices.stream().map(Vertex::position).toList();
            var quad = remaining.stream().filter(q -> sprite.equals(q.materialInfo().sprite().contents().name())
                            && RunicBlocksClientSmoke.matchesFace(q, positions, normal) && matchesUV(q, vertices))
                    .findFirst().orElseThrow(() -> new AssertionError(label + ": missing directed source face " + face
                            + ", rotation=" + rotation + ", expected sprite=" + sprite + ", vertices=" + vertices));
            remaining.remove(quad);
        }
        require(remaining.isEmpty(), label + ": extra baked faces");
        return quads.size();
    }

    private static boolean matchesUV(BakedQuad quad, List<Vertex> vertices) {
        var sprite = quad.materialInfo().sprite();
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            var pos = quad.position(i);
            var expected = vertices.stream().filter(v -> v.position().distanceSquared(pos) < EPSILON * EPSILON).findFirst();
            if (expected.isEmpty()) return false;
            var packed = quad.packedUV(i);
            float u = (UVPair.unpackU(packed) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(packed) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            if (!(Math.abs(u - expected.get().u()) < EPSILON && Math.abs(v - expected.get().v()) < EPSILON)) return false;
        }
        return true;
    }

    private static List<BakedQuad> guiQuads(Minecraft client, ItemStack stack, Vector3f translation, String label) {
        var state = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.GUI, client.level, null, 0);
        var quads = new ArrayList<BakedQuad>();
        state.submit(new PoseStack(), new SubmitNodeStorage() {
            @Override
            public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                                   int[] tints, ItemQuads submitted, ItemStackRenderState.FoilType foil) {
                require(context == ItemDisplayContext.GUI, label + ": wrong display context");
                // Java first applies the authored translation in model pixels,
                // then centers the unit model; no added rotation or fit scale.
                for (var point : List.of(new Vector3f(), new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), new Vector3f(0, 0, 1))) {
                    var expected = new Vector3f(point).sub(0.5F, 0.5F, 0.5F).add(translation);
                    require(pose.last().pose().transformPosition(point).distanceSquared(expected) < EPSILON * EPSILON,
                            label + ": wrong submitted GUI display transform");
                }
                quads.addAll(submitted.all());
            }
        }, 0, 0, 0);
        return quads;
    }

    private static Vector3f rotate(Vector3f point, Vector3f rotation) {
        return point.rotateX((float) Math.toRadians(rotation.x)).rotateY((float) Math.toRadians(rotation.y))
                .rotateZ((float) Math.toRadians(rotation.z));
    }

    private static Vector3f vector(JsonArray values) {
        return new Vector3f(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat());
    }

    private static JsonObject onlyObject(JsonArray values) {
        require(values.size() == 1, "expected one archive geometry, bone, or cuboid");
        return values.get(0).getAsJsonObject();
    }

    private static String packRoot(ZipFile zip, String suffix) {
        var matching = zip.stream().map(entry -> entry.getName()).filter(name -> name.endsWith(suffix)).toList();
        require(matching.size() == 1, "expected one archive entry ending with " + suffix);
        return matching.getFirst().split("/", 2)[0];
    }

    private static JsonObject json(ZipFile zip, String name) throws IOException {
        return JsonParser.parseString(new String(bytes(zip, name), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static byte[] bytes(ZipFile zip, String name) throws IOException {
        var entry = zip.getEntry(name);
        require(entry != null, "missing archive entry " + name);
        try (var stream = zip.getInputStream(entry)) {
            return stream.readAllBytes();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Native trapdoor client smoke: " + message);
    }
}
