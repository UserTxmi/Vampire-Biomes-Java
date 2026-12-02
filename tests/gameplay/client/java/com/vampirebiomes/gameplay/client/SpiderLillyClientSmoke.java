package com.vampirebiomes.gameplay.client;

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
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.AtlasIds;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class SpiderLillyClientSmoke {
    private static final String NAME = "red_spider_lilly";
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", NAME);
    private static final float EPSILON = 0.0001F;
    private record Vertex(Vector3f pos, float u, float v) {}
    private CompletableFuture<BlockPos> placement;

    boolean observePlacement(Minecraft client) {
        var item = item();
        if (placement == null) {
            var server = client.getSingleplayerServer();
            var uuid = client.player.getUUID();
            placement = server.submit(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                require(player != null, "missing integrated server player");
                var level = player.level();
                // Separate from the candlestick (+6) and the door (+11 to +13) fixtures.
                var pos = player.blockPosition().above(16);
                var support = pos.below();
                require(level.getBlockState(pos).isAir() && level.getBlockState(support).isAir(),
                        "fixture would overwrite an occupied cell at " + pos);
                require(level.setBlockAndUpdate(support, Blocks.DIRT.defaultBlockState()), "could not place dirt support");
                var saved = player.getMainHandItem();
                try {
                    var stack = new ItemStack(item);
                    player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                    var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5), Direction.UP, support, false);
                    require(player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit).consumesAction(),
                            "player BlockItem placement rejected");
                    require(level.getBlockState(pos).is(item.getBlock()), "wrong server state after placement at " + pos);
                    return pos;
                } finally {
                    player.setItemInHand(InteractionHand.MAIN_HAND, saved);
                }
            });
            return false;
        }
        return placement.isDone() && client.level.getBlockState(placement.join()).is(item.getBlock());
    }

    void check(Minecraft client, Path archive) {
        var item = item();
        var state = client.level.getBlockState(placement.join());
        require(state.is(item.getBlock()), "placed client state changed before baking");
        var sprite = sourceSprite(client, archive, item);
        var models = client.getModelManager().getBlockStateModelSet();
        require(models.getParticleMaterial(state).sprite() == sprite, "placed state uses the wrong particle sprite");
        var parts = new ArrayList<BlockStateModelPart>();
        models.get(state).collectParts(RandomSource.create(0L), parts);
        require(parts.size() == 1 && !parts.getFirst().useAmbientOcclusion(), "expected one cross part without ambient occlusion");
        var quads = RunicBlocksClientSmoke.bakedQuads(client, state);
        require(quads.size() == 4 && parts.getFirst().getQuads(null).size() == 4,
                "expected four unculled directed cross faces, got " + quads.size());
        require(quads.stream().allMatch(q -> q.materialInfo().layer() == ChunkSectionLayer.CUTOUT && !q.materialInfo().isTinted()),
                "cross should use untinted alpha-tested faces");
        var remaining = new ArrayList<>(quads);
        // The archive names the Bedrock built-in cross, not explicit vertices.
        // Pin the independent Java vanilla-cross equivalent: two planes from
        // 0.05 to 0.95 after rescale and 45-degree Y rotation, full height.
        checkCrossFace(remaining, sprite, 0.95F, 0.05F, 0.05F, 0.95F, -1, -1, "north");
        checkCrossFace(remaining, sprite, 0.05F, 0.95F, 0.95F, 0.05F, 1, 1, "south");
        checkCrossFace(remaining, sprite, 0.05F, 0.05F, 0.95F, 0.95F, -1, 1, "west");
        checkCrossFace(remaining, sprite, 0.95F, 0.95F, 0.05F, 0.05F, 1, -1, "east");
        require(remaining.isEmpty(), "unexpected extra cross faces");
        int gui = checkGui(client, item, sprite);
        System.out.println("Red Spider Lilly client smoke PASS: synchronized player placement, 4 directed cross faces, "
                + gui + " GUI quads with directed front/back UVs, shared source PNG and distinct en_us keys");
    }

    private static void checkCrossFace(List<BakedQuad> remaining, TextureAtlasSprite sprite,
                                       float x0, float z0, float x1, float z1, int nx, int nz, String label) {
        var vertices = List.of(new Vertex(new Vector3f(x0, 1, z0), 0, 0), new Vertex(new Vector3f(x0, 0, z0), 0, 1),
                new Vertex(new Vector3f(x1, 0, z1), 1, 1), new Vertex(new Vector3f(x1, 1, z1), 1, 0));
        removeFace(remaining, sprite, vertices, new Vector3f(nx, 0, nz), "cross " + label);
    }

    private static int checkGui(Minecraft client, BlockItem item, TextureAtlasSprite sprite) {
        var state = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(state, new ItemStack(item), ItemDisplayContext.GUI, client.level, null, 0);
        require(!state.isEmpty(), "empty GUI render state");
        var quads = new ArrayList<BakedQuad>();
        state.submit(new PoseStack(), new SubmitNodeStorage() {
            @Override
            public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                                   int[] tints, ItemQuads submitted, ItemStackRenderState.FoilType foil) {
                require(context == ItemDisplayContext.GUI, "wrong submitted display context");
                quads.addAll(submitted.all());
            }
        }, 0, 0, 0);
        var edges = new ArrayList<>(quads);
        for (var face : List.of(Direction.SOUTH, Direction.NORTH)) {
            float z = face == Direction.SOUTH ? 8.5F / 16 : 7.5F / 16;
            // The native generated item reverses the north UV rectangle so
            // both broad faces sample u=x, v=1-y in model coordinates.
            var vertices = List.of(new Vertex(new Vector3f(0, 0, z), 0, 1), new Vertex(new Vector3f(0, 1, z), 0, 0),
                    new Vertex(new Vector3f(1, 1, z), 1, 0), new Vertex(new Vector3f(1, 0, z), 1, 1));
            removeFace(edges, sprite, vertices, new Vector3f(face.step()), "GUI " + face);
        }
        require(!edges.isEmpty(), "no generated icon edge quads");
        for (var quad : edges) {
            require(quad.materialInfo().sprite() == sprite && quad.direction().getAxis() != Direction.Axis.Z
                            && normal(quad).dot(quad.direction().step()) > 0,
                    "unexpected material or winding on generated GUI edge");
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                var pos = quad.position(i);
                require(Math.abs(pos.z() - 0.5F) <= 0.5F / 16F + EPSILON, "GUI edge exceeds the generated icon depth");
            }
        }
        return quads.size();
    }

    private static void removeFace(List<BakedQuad> quads, TextureAtlasSprite sprite, List<Vertex> vertices,
                                   Vector3f outward, String label) {
        var match = quads.stream().filter(q -> q.materialInfo().sprite() == sprite
                        && normal(q).dot(outward) > 0 && matchesVertices(q, sprite, vertices)).findFirst();
        require(match.isPresent(), "missing directed " + label + " face or signed UVs: " + vertices);
        quads.remove(match.orElseThrow());
    }

    private static Vector3f normal(BakedQuad q) {
        return new Vector3f(q.position1()).sub(q.position0()).cross(new Vector3f(q.position2()).sub(q.position0()));
    }

    private static boolean matchesVertices(BakedQuad quad, TextureAtlasSprite sprite, List<Vertex> vertices) {
        int used = 0;
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            int j = 0;
            while (j < vertices.size() && vertices.get(j).pos().distanceSquared(quad.position(i)) >= EPSILON * EPSILON) j++;
            if (j == vertices.size() || (used & (1 << j)) != 0) return false;
            used |= 1 << j;
            var expected = vertices.get(j);
            var uv = quad.packedUV(i);
            float u = (UVPair.unpackU(uv) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(uv) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            if (!(Math.abs(u - expected.u()) < EPSILON && Math.abs(v - expected.v()) < EPSILON)) return false;
        }
        return true;
    }

    private static TextureAtlasSprite sourceSprite(Minecraft client, Path archive, BlockItem item) {
        try (var zip = new ZipFile(archive.toFile())) {
            var blockPath = "blocks/vb/nature/" + NAME + ".json";
            var rp = root(zip, " RP/textures/terrain_texture.json");
            var bp = root(zip, " BP/" + blockPath);
            var block = json(zip, bp + "/" + blockPath).getAsJsonObject("minecraft:block").getAsJsonObject("components");
            require("minecraft:geometry.cross".equals(block.get("minecraft:geometry").getAsString()), "source is not a built-in cross");
            var material = block.getAsJsonObject("minecraft:material_instances").getAsJsonObject("*");
            require("alpha_test_single_sided".equals(material.get("render_method").getAsString())
                            && !material.get("ambient_occlusion").getAsBoolean(), "unexpected source cross material");
            var sourceItem = json(zip, bp + "/items/bg/nature/" + NAME + ".json").getAsJsonObject("minecraft:item");
            var icon = sourceItem.getAsJsonObject("components").getAsJsonObject("minecraft:icon")
                    .getAsJsonObject("textures").get("default").getAsString();
            var terrainPath = texture(zip, rp, "terrain", material.get("texture").getAsString());
            require(terrainPath.equals(texture(zip, rp, "item", icon)), "source block/item sprite binding differs");
            var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes(zip, rp + "/" + terrainPath + ".png")));
            var spriteId = RunicBlocksClientSmoke.checkSprite(client, NAME, digest);
            var atlas = client.getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
            var sprite = atlas.getSprite(spriteId);
            require(sprite != atlas.missingSprite() && sprite.contents().name().equals(spriteId), "source sprite is absent from the blocks atlas");
            require("en_us".equals(client.getLanguageManager().getSelected()), "label smoke requires en_us");
            var english = new String(bytes(zip, rp + "/texts/en_US.lang"), StandardCharsets.UTF_8);
            checkName(item.getBlock().getName(), "block.bg_vampirebiome." + NAME, english, "tile." + ID + ".name");
            checkName(new ItemStack(item).getItemName(), "item.bg_vampirebiome." + NAME, english, "item." + ID);
            return sprite;
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new AssertionError("Could not read original Red Spider Lilly assets", e);
        }
    }

    private static void checkName(Component name, String key, String english, String sourceKey) {
        var prefix = sourceKey + "=";
        var labels = english.lines().filter(line -> line.startsWith(prefix)).toList();
        require(labels.size() == 1 && name.getContents() instanceof TranslatableContents translatable
                        && key.equals(translatable.getKey()) && Language.getInstance().has(key)
                        && labels.getFirst().substring(prefix.length()).equals(name.getString()),
                "wrong registered en_us name or key: " + key + " -> " + name);
    }

    private static BlockItem item() {
        var item = BuiltInRegistries.ITEM.getOptional(ID).orElseThrow(() -> new AssertionError("Missing " + ID));
        require(item instanceof BlockItem blockItem && blockItem.getBlock().asItem() == item
                        && ID.equals(BuiltInRegistries.BLOCK.getKey(blockItem.getBlock())), "expected a matching registered BlockItem");
        return (BlockItem) item;
    }

    private static String texture(ZipFile zip, String rp, String atlas, String key) throws IOException {
        return json(zip, rp + "/textures/" + atlas + "_texture.json").getAsJsonObject("texture_data")
                .getAsJsonObject(key).get("textures").getAsString();
    }

    private static String root(ZipFile zip, String suffix) {
        var roots = zip.stream().map(entry -> entry.getName()).filter(name -> name.endsWith(suffix)).toList();
        require(roots.size() == 1, "expected one archive entry ending in " + suffix);
        return roots.getFirst().split("/", 2)[0];
    }

    private static JsonObject json(ZipFile zip, String path) throws IOException {
        return JsonParser.parseString(new String(bytes(zip, path), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static byte[] bytes(ZipFile zip, String path) throws IOException {
        var entry = zip.getEntry(path);
        require(entry != null, "missing archive entry " + path);
        try (var stream = zip.getInputStream(entry)) {
            return stream.readAllBytes();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Red Spider Lilly client smoke: " + message);
    }
}
