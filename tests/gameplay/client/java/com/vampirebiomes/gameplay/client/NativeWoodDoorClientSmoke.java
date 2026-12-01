package com.vampirebiomes.gameplay.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** One instance per disposable integrated world. Tick on the client thread until true. */
final class NativeWoodDoorClientSmoke {
    private static final String NS = "bg_vampirebiome";
    private static final List<String> FAMILIES = List.of("dead", "profane", "plasmatic");
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final float EPSILON = 0.0001F;
    private static final long TIMEOUT = TimeUnit.SECONDS.toNanos(15);

    private record Pose(BlockPos pos, String family, Direction facing, DoorHingeSide hinge) {}
    private record Vertex(Vector3f pos, float u, float v) {}
    private record SourceFace(Vector3f normal, List<Vertex> vertices) {}
    private record Part(String suffix, JsonObject geometry, String material) {}
    private record Art(Map<String, JsonObject> blocks, Map<DoubleBlockHalf, Part> parts, Map<String, Identifier> sprites) {}

    private final Path archive;
    private Art art;
    private CompletableFuture<List<Pose>> pending;
    private long started;
    private boolean opening;
    private boolean finished;
    private int blockFaces;

    NativeWoodDoorClientSmoke(Path archive) {
        this.archive = archive;
    }

    boolean tick(Minecraft client) {
        if (finished) return true;
        var server = client.getSingleplayerServer();
        if (server == null || client.level == null || client.player == null) return false;
        var uuid = client.player.getUUID();
        if (pending == null) {
            art = readArt(client);
            started = System.nanoTime();
            pending = server.submit(() -> place(server.getPlayerList().getPlayer(uuid)));
            return false;
        }
        var label = opening ? "open" : "closed";
        require(pending.isDone() || System.nanoTime() - started < TIMEOUT, label + " server task timed out");
        if (!pending.isDone()) return false;
        var poses = pending.join();
        for (var pose : poses) {
            for (var half : DoubleBlockHalf.values()) {
                var pos = at(pose, half);
                var state = client.level.getBlockState(pos);
                if (!matchesState(state, pose, half, opening)) {
                    require(System.nanoTime() - started < TIMEOUT, label + " client synchronization timed out at "
                            + pos + " for " + pose + " / " + half + "; got " + state);
                    return false;
                }
            }
        }
        for (var pose : poses) {
            for (var half : DoubleBlockHalf.values()) {
                blockFaces += checkHalf(client, client.level.getBlockState(at(pose, half)), pose, half, opening);
            }
        }
        if (!opening) {
            opening = true;
            started = System.nanoTime();
            pending = server.submit(() -> open(server.getPlayerList().getPlayer(uuid), poses));
            return false;
        }
        int itemFaces = 0;
        for (var family : FAMILIES) itemFaces += checkGui(client, family);
        System.out.println("Native wood door client smoke PASS: " + poses.size()
                + " placed doors synchronized closed and open, " + blockFaces
                + " archive-matched baked block faces, 3 separate GUI icons (" + itemFaces + " quads)");
        finished = true;
        return true;
    }

    private static List<Pose> place(ServerPlayer player) {
        require(player != null, "integrated server player missing");
        var level = player.level();
        // Existing Runic-world placements top out at the Candlestick tier (+6).
        // Reserve +11 through +13 for door supports and halves, two columns per cell.
        var origin = player.blockPosition().offset(0, 12, 0);
        var hand = InteractionHand.MAIN_HAND;
        var saved = player.getMainHandItem();
        float yaw = player.getYRot();
        var poses = new ArrayList<Pose>();
        try {
            for (int row = 0; row < FAMILIES.size(); row++) {
                var family = FAMILIES.get(row);
                var item = item(family);
                for (int column = 0; column < FACINGS.size(); column++) {
                    var facing = FACINGS.get(column);
                    var left = origin.east(4 * column).south(4 * row);
                    var right = left.relative(facing.getCounterClockWise());
                    for (var pos : List.of(right, left)) {
                        for (var cell : List.of(pos.below(), pos, pos.above())) {
                            require(level.getBlockState(cell).isAir(), "door fixture would overwrite occupied cell " + cell);
                        }
                        require(level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState()),
                                "could not place door fixture support at " + pos.below());
                    }
                    player.setYRot(facing.toYRot());
                    for (var pose : List.of(new Pose(right, family, facing, DoorHingeSide.RIGHT),
                            new Pose(left, family, facing, DoorHingeSide.LEFT))) {
                        player.setItemInHand(hand, new ItemStack(item));
                        require(use(player, pose.pos().below(), Direction.UP), "BlockItem placement rejected: " + pose);
                        checkServerPair(player, pose, false);
                        poses.add(pose);
                    }
                }
            }
        } finally {
            player.setYRot(yaw);
            player.setItemInHand(hand, saved);
        }
        return poses;
    }

    private static List<Pose> open(ServerPlayer player, List<Pose> poses) {
        require(player != null, "integrated server player missing before opening");
        var saved = player.getMainHandItem();
        try {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            for (var pose : poses) {
                checkServerPair(player, pose, false);
                var clicked = pose.hinge() == DoorHingeSide.LEFT ? pose.pos().above() : pose.pos();
                require(use(player, clicked, pose.facing().getOpposite()), "empty-hand open rejected: " + pose);
                checkServerPair(player, pose, true);
            }
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, saved);
        }
        return poses;
    }

    private static boolean use(ServerPlayer player, BlockPos pos, Direction side) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(side, 0.5), side, pos, false);
        return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit)
                .consumesAction();
    }

    private static void checkServerPair(ServerPlayer player, Pose pose, boolean opened) {
        for (var half : DoubleBlockHalf.values()) {
            var state = player.level().getBlockState(at(pose, half));
            require(matchesState(state, pose, half, opened), "wrong server pose " + pose + " / " + half
                    + " open=" + opened + ": " + state);
        }
    }

    private static boolean matchesState(BlockState state, Pose pose, DoubleBlockHalf half, boolean opened) {
        return state.is(item(pose.family()).getBlock()) && state.getValue(DoorBlock.HALF) == half
                && state.getValue(DoorBlock.FACING) == pose.facing() && state.getValue(DoorBlock.HINGE) == pose.hinge()
                && state.getValue(DoorBlock.OPEN) == opened && !state.getValue(DoorBlock.POWERED);
    }

    private static BlockPos at(Pose pose, DoubleBlockHalf half) {
        return half == DoubleBlockHalf.UPPER ? pose.pos().above() : pose.pos();
    }

    private static BlockItem item(String family) {
        var id = Identifier.fromNamespaceAndPath(NS, family + "_door");
        var item = BuiltInRegistries.ITEM.getOptional(id).orElseThrow(() -> new AssertionError("Missing door item " + id));
        require(item instanceof BlockItem blockItem && blockItem.getBlock() instanceof DoorBlock
                && id.equals(BuiltInRegistries.BLOCK.getKey(blockItem.getBlock())), "not a matching native DoorBlock item: " + id);
        return (BlockItem) item;
    }

    private Art readArt(Minecraft client) {
        try (var zip = new ZipFile(archive.toFile())) {
            var bp = packRoot(zip, " BP/blocks/vb/dead/door.json");
            var rp = packRoot(zip, " RP/models/blocks/bg/door_lower.json");
            var terrain = json(zip, rp + "/textures/terrain_texture.json").getAsJsonObject("texture_data");
            var inventory = json(zip, rp + "/textures/item_texture.json").getAsJsonObject("texture_data");
            var parts = Map.of(DoubleBlockHalf.LOWER, new Part("bottom", geometry(zip, rp, "lower"), "bottom_half"),
                    DoubleBlockHalf.UPPER, new Part("top", geometry(zip, rp, "upper"), "upper_half"));
            var blocks = new LinkedHashMap<String, JsonObject>();
            var sprites = new LinkedHashMap<String, Identifier>();
            for (var family : FAMILIES) {
                var name = family + "_door";
                var block = json(zip, bp + "/blocks/vb/" + family + "/door.json").getAsJsonObject("minecraft:block");
                blocks.put(family, block);
                for (var half : DoubleBlockHalf.values()) {
                    var part = parts.get(half);
                    var texture = permutation(block, half, Direction.NORTH).getAsJsonObject("minecraft:material_instances")
                            .getAsJsonObject(part.material()).get("texture").getAsString();
                    var path = "block/" + name + "_" + part.suffix();
                    sprites.put(path, verifySprite(client, zip, rp, terrain, texture, path));
                }
                var item = json(zip, bp + "/items/bg/" + family + "/door.json").getAsJsonObject("minecraft:item");
                var icon = item.getAsJsonObject("components").getAsJsonObject("minecraft:icon")
                        .getAsJsonObject("textures").get("default").getAsString();
                var path = "item/" + name;
                sprites.put(path, verifySprite(client, zip, rp, inventory, icon, path));
            }
            return new Art(blocks, parts, sprites);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new AssertionError("Could not read original door art from " + archive, e);
        }
    }

    private static Identifier verifySprite(Minecraft client, ZipFile zip, String rp, JsonObject atlas, String texture,
                                           String nativePath) throws IOException, NoSuchAlgorithmException {
        var source = atlas.getAsJsonObject(texture).get("textures").getAsString();
        var sha = MessageDigest.getInstance("SHA-256").digest(bytes(zip, rp + "/" + source + ".png"));
        return RunicBlocksClientSmoke.checkSpritePath(client, nativePath, HexFormat.of().formatHex(sha));
    }

    private static String packRoot(ZipFile zip, String suffix) {
        var members = zip.stream().map(entry -> entry.getName()).filter(name -> name.endsWith(suffix)).toList();
        require(members.size() == 1, "expected one archive member ending with " + suffix);
        return members.getFirst().split("/", 2)[0];
    }

    private static byte[] bytes(ZipFile zip, String name) throws IOException {
        var entry = zip.getEntry(name);
        require(entry != null, "missing archive member " + name);
        try (var stream = zip.getInputStream(entry)) {
            return stream.readAllBytes();
        }
    }

    private static JsonObject json(ZipFile zip, String name) throws IOException {
        return JsonParser.parseString(new String(bytes(zip, name), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static JsonObject geometry(ZipFile zip, String rp, String half) throws IOException {
        var entries = json(zip, rp + "/models/blocks/bg/door_" + half + ".json").getAsJsonArray("minecraft:geometry");
        require(entries.size() == 1, "expected single source mesh for " + half);
        return entries.get(0).getAsJsonObject();
    }

    private static JsonObject permutation(JsonObject block, DoubleBlockHalf half, Direction facing) {
        var condition = (half == DoubleBlockHalf.UPPER ? "" : "!") + "q.block_state('bg_vampirebiome:upper_block_bit')"
                + " && query.block_state('minecraft:cardinal_direction') == '" + facing.getSerializedName() + "'";
        for (var entry : block.getAsJsonArray("permutations")) {
            var permutation = entry.getAsJsonObject();
            if (permutation.get("condition").getAsString().equals(condition)) return permutation.getAsJsonObject("components");
        }
        throw new AssertionError("Missing archive door permutation " + condition);
    }

    private int checkHalf(Minecraft client, BlockState state, Pose pose, DoubleBlockHalf half, boolean opened) {
        var part = art.parts().get(half);
        var sprite = art.sprites().get("block/" + pose.family() + "_door_" + part.suffix());
        var particle = client.getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
        require(sprite.equals(particle.contents().name()), state + ": wrong particle sprite");
        var active = permutation(art.blocks().get(pose.family()), half, pose.facing());
        boolean flipped = pose.hinge() == DoorHingeSide.LEFT;
        var boneName = (opened ? "door_open" : "door_closed") + (flipped ? "_flipped" : "");
        var geometry = part.geometry();
        var binding = active.getAsJsonObject("minecraft:geometry");
        var visibility = binding.getAsJsonObject("bone_visibility");
        var predicate = (opened ? "" : "!") + "q.block_state('bg_vampirebiome:open_bit') && "
                + (flipped ? "" : "!") + "q.block_state('bg_vampirebiome:door_hinge_bit')";
        require(binding.get("identifier").equals(geometry.getAsJsonObject("description").get("identifier"))
                        && predicate.equals(visibility.get(boneName).getAsString()) && !visibility.get("null").getAsBoolean(),
                state + ": wrong archive mesh or visibility binding");
        var bones = geometry.getAsJsonArray("bones");
        JsonObject bone = null;
        for (var entry : bones) {
            if (entry.getAsJsonObject().get("name").getAsString().equals(boneName)) bone = entry.getAsJsonObject();
        }
        require(bone != null, "missing archive bone " + boneName);
        var transform = active.getAsJsonObject("minecraft:transformation");
        var remaining = new ArrayList<>(RunicBlocksClientSmoke.bakedQuads(client, state));
        int count = remaining.size();
        var desc = geometry.getAsJsonObject("description");
        int width = desc.get("texture_width").getAsInt(), height = desc.get("texture_height").getAsInt();
        for (var entry : bone.getAsJsonArray("cubes")) {
            var cube = entry.getAsJsonObject();
            for (var face : cube.getAsJsonObject("uv").entrySet()) {
                var data = face.getValue().getAsJsonObject();
                require(part.material().equals(data.get("material_instance").getAsString()), "unexpected archive face material");
                var direction = Direction.valueOf(face.getKey().toUpperCase(java.util.Locale.ROOT));
                var expected = sourceFace(cube, bone, transform, direction, data, width, height);
                var positions = expected.vertices().stream().map(Vertex::pos).toList();
                var matched = remaining.stream().filter(q -> sprite.equals(q.materialInfo().sprite().contents().name())
                        && RunicBlocksClientSmoke.matchesFace(q, positions, expected.normal()) && matchesUV(q, expected.vertices()))
                        .findFirst().orElseThrow(() -> new AssertionError(state + ": missing source face " + face.getKey()
                                + " in " + boneName + "; expected sprite=" + sprite + " " + expected
                                + "; source cube=" + cube + "; permutation=" + transform
                                + "; remaining baked quads (ordered vertices, sprite-relative UVs, geometric normals)="
                                + remaining.stream().map(NativeWoodDoorClientSmoke::describeQuad).toList()));
                remaining.remove(matched);
            }
        }
        require(remaining.isEmpty(), state + ": extra baked faces: " + remaining.size());
        return count;
    }

    private static SourceFace sourceFace(JsonObject cube, JsonObject bone, JsonObject transform, Direction face,
                                         JsonObject uv, int width, int height) {
        var origin = vector(cube.getAsJsonArray("origin"));
        var size = vector(cube.getAsJsonArray("size"));
        var uvOrigin = uv.getAsJsonArray("uv");
        var uvSize = uv.getAsJsonArray("uv_size");
        var normal = transform(new Vector3f(face.step()), cube, bone, transform, true).normalize();
        var points = new ArrayList<Vertex>(4);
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
            var point = new Vector3f(x, y, z).mul(size).add(origin);
            points.add(new Vertex(transform(point, cube, bone, transform, false).div(16).add(0.5F, 0, 0.5F),
                    (uvOrigin.get(0).getAsFloat() + u * uvSize.get(0).getAsFloat()) / width,
                    (uvOrigin.get(1).getAsFloat() + v * uvSize.get(1).getAsFloat()) / height));
        }
        return new SourceFace(normal, points);
    }

    private static Vector3f transform(Vector3f point, JsonObject cube, JsonObject bone, JsonObject permutation, boolean normal) {
        rotatePart(point, cube, normal);
        rotatePart(point, bone, normal);
        var scale = vector(permutation.getAsJsonArray("scale"));
        if (normal) {
            point.div(scale); // Inverse transpose for the reflected/stretched block transform.
        } else {
            point.sub(0, 8, 0).mul(scale).add(0, 8, 0);
        }
        rotatePart(point, permutation, true); // The default block rotation pivot is its center.
        if (!normal) point.add(vector(permutation.getAsJsonArray("translation")).mul(16));
        return point;
    }

    private static void rotatePart(Vector3f point, JsonObject part, boolean normal) {
        if (!part.has("rotation")) return;
        var r = vector(part.getAsJsonArray("rotation"));
        var pivot = normal ? new Vector3f() : vector(part.getAsJsonArray("pivot"));
        point.sub(pivot).rotateX((float) Math.toRadians(r.x())).rotateY((float) Math.toRadians(r.y()))
                .rotateZ((float) Math.toRadians(r.z())).add(pivot);
    }

    private static Vector3f vector(JsonArray value) {
        return new Vector3f(value.get(0).getAsFloat(), value.get(1).getAsFloat(), value.get(2).getAsFloat());
    }

    private static boolean matchesUV(BakedQuad quad, List<Vertex> vertices) {
        var sprite = quad.materialInfo().sprite();
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            var position = quad.position(i);
            var vertex = vertices.stream().filter(v -> v.pos().distanceSquared(position) < EPSILON * EPSILON).findFirst();
            if (vertex.isEmpty()) return false;
            var packed = quad.packedUV(i);
            float u = (UVPair.unpackU(packed) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(packed) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            if (Math.abs(u - vertex.get().u()) >= EPSILON || Math.abs(v - vertex.get().v()) >= EPSILON) return false;
        }
        return true;
    }

    private static String describeQuad(BakedQuad quad) {
        var sprite = quad.materialInfo().sprite();
        var edge = new Vector3f(quad.position1()).sub(quad.position0());
        var normal = edge.cross(new Vector3f(quad.position2()).sub(quad.position0()));
        var vertices = new ArrayList<Vertex>(BakedQuad.VERTEX_COUNT);
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            var packed = quad.packedUV(i);
            vertices.add(new Vertex(new Vector3f(quad.position(i)),
                    (UVPair.unpackU(packed) - sprite.getU0()) / (sprite.getU1() - sprite.getU0()),
                    (UVPair.unpackV(packed) - sprite.getV0()) / (sprite.getV1() - sprite.getV0())));
        }
        return "direction=" + quad.direction() + ", cross=" + normal + ", sprite=" + sprite.contents().name()
                + ", vertices=" + vertices;
    }

    private int checkGui(Minecraft client, String family) {
        var stack = new ItemStack(item(family));
        var model = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(model, stack, ItemDisplayContext.GUI, client.level, null, 0);
        require(!model.isEmpty(), family + ": empty GUI model");
        var quads = new ArrayList<BakedQuad>();
        model.submit(new PoseStack(), new SubmitNodeStorage() {
            @Override
            public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                                   int[] tints, ItemQuads submitted, ItemStackRenderState.FoilType foil) {
                quads.addAll(submitted.all());
            }
        }, 0, 0, 0);
        var icon = art.sprites().get("item/" + family + "_door");
        boolean front = false, back = false;
        for (var quad : quads) {
            require(icon.equals(quad.materialInfo().sprite().contents().name()), family + ": GUI quad did not use the dedicated inventory sprite");
            front |= quad.direction() == Direction.SOUTH;
            back |= quad.direction() == Direction.NORTH;
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                require(Math.abs(quad.position(i).z() - 0.5F) <= 0.5F / 16F + EPSILON, family + ": GUI model is not flat");
            }
        }
        require(front && back, family + ": GUI model lacks its front or back face");
        return quads.size();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Native wood door client smoke: " + message);
    }
}
