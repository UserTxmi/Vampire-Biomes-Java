package com.vampirebiomes.gameplay.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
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
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Vector3f;

final class BoneRibsClientSmoke {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "bone_ribs");
    private static final List<Direction> FACINGS = List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);
    private static final List<Direction> FACES = List.of(Direction.DOWN, Direction.UP, Direction.NORTH,
            Direction.SOUTH, Direction.WEST, Direction.EAST);
    private static final float EPSILON = 0.0001F;
    // Original RP/models/blocks/bg/bone_ribs.json, not the Toolkit or Java model.
    // Three copies of each cuboid at the source Z origins -7, -2 and 3.
    // Each UV row is (u, v, signed du, signed dv) in original 16 x 16 sprite pixels.
    private static final List<Cuboid> SOURCE = List.of(
            new Cuboid(4, 0, 10, new int[][] {
                    {3, 16, -3, -3}, {9, 9, -3, -3}, {9, 6, 3, 10}, {9, 6, 3, 10}, {9, 6, 3, 10}, {12, 6, 3, 10}}),
            new Cuboid(1, 7, 3, new int[][] {
                    {9, 12, -3, -3}, {15, 9, -3, -3}, {6, 6, 3, 3}, {12, 6, 3, 3}, {6, 9, 3, 3}, {0, 13, 3, 3}}),
            new Cuboid(-7, 0, 10, new int[][] {
                    {0, 16, 3, -3}, {6, 9, 3, -3}, {12, 6, -3, 10}, {12, 6, -3, 10}, {15, 6, -3, 10}, {12, 6, -3, 10}}),
            new Cuboid(-4, 7, 3, new int[][] {
                    {6, 12, 3, -3}, {12, 9, 3, -3}, {9, 6, -3, 3}, {15, 6, -3, 3}, {3, 13, -3, 3}, {9, 9, -3, 3}}));
    private record Cuboid(int x, int y, int height, int[][] uv) {}
    private record Vertex(Vector3f pos, float u, float v) {}

    private CompletableFuture<List<BlockPos>> placed;

    boolean observePlacement(Minecraft client) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> new AssertionError("Missing Bone Ribs block " + ID));
        if (placed == null) {
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            placed = server.submit(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var level = player.level();
                var origin = player.blockPosition().offset(2, 3, 0);
                var positions = new ArrayList<BlockPos>(4);
                for (int i = 0; i < FACINGS.size(); i++) {
                    var pos = origin.south(i);
                    var state = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, FACINGS.get(i));
                    level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                    require(level.setBlockAndUpdate(pos, state), "could not place fixture at " + pos);
                    positions.add(pos);
                }
                return positions;
            });
            return false;
        }
        if (!placed.isDone()) return false;
        var positions = placed.join();
        for (int i = 0; i < positions.size(); i++) {
            var state = client.level.getBlockState(positions.get(i));
            if (!state.is(block)) return false;
            require(state.getValue(BlockStateProperties.HORIZONTAL_FACING) == FACINGS.get(i),
                    "client received wrong placed state at " + positions.get(i) + ": " + state);
        }
        return true;
    }

    void check(Minecraft client) {
        var spriteId = RunicBlocksClientSmoke.checkSprite(client, "bone_ribs",
                "609320a2e6ca3ec837271021cf0f0dabdea058f4dbc802a8e0e426586e08d110");
        for (var pos : placed.join()) {
            var state = client.level.getBlockState(pos);
            var facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
            var sprite = client.getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
            require(sprite.contents().name().equals(spriteId), state + ": wrong particle sprite");
            var quads = RunicBlocksClientSmoke.bakedQuads(client, state);
            require(quads.size() == 72, state + ": expected 72 baked faces, got " + quads.size());
            var remaining = new ArrayList<>(quads);
            // BP cardinal permutations: south 0, north 180, east +90, west +270.
            // In the source's X-east/Z-south coordinates a +90 mathematical Y turn maps x,z to z,-x.
            int turns = switch (facing) {
                case SOUTH -> 0;
                case NORTH -> 2;
                case EAST -> 1;
                case WEST -> 3;
                default -> throw new AssertionError("Unexpected Bone Ribs facing " + facing);
            };
            for (var cube : SOURCE) {
                for (int z : new int[] {-7, -2, 3}) {
                    for (int i = 0; i < FACES.size(); i++) {
                        var face = FACES.get(i);
                        var vertices = expectedFace(cube, z, face, cube.uv()[i], turns);
                        var normal = turn(face.getStepX(), face.getStepY(), face.getStepZ(), turns);
                        String label = state + " source face=" + face + " origin=" + cube.x() + "," + cube.y() + "," + z;
                        var positions = vertices.stream().map(Vertex::pos).toList();
                        var quad = remaining.stream().filter(q -> RunicBlocksClientSmoke.matchesFace(q, positions, normal))
                                .findFirst().orElseThrow(() -> new AssertionError(label + ": missing or incorrectly wound baked quad"));
                        remaining.remove(quad);
                        require(quad.materialInfo().sprite().contents().name().equals(spriteId), label + ": wrong terrain sprite");
                        for (int j = 0; j < BakedQuad.VERTEX_COUNT; j++) {
                            var vertex = quad.position(j);
                            var expected = vertices.stream().filter(v -> v.pos().distanceSquared(vertex) < EPSILON * EPSILON)
                                    .findFirst().orElseThrow();
                            var packed = quad.packedUV(j);
                            var atlas = quad.materialInfo().sprite();
                            float u = (UVPair.unpackU(packed) - atlas.getU0()) / (atlas.getU1() - atlas.getU0());
                            float v = (UVPair.unpackV(packed) - atlas.getV0()) / (atlas.getV1() - atlas.getV0());
                            require(Math.abs(u - expected.u()) < EPSILON && Math.abs(v - expected.v()) < EPSILON,
                                    label + " at " + vertex + ": signed UV expected " + expected.u() + "," + expected.v()
                                            + " got " + u + "," + v);
                        }
                    }
                }
            }
            require(remaining.isEmpty(), state + ": unexpected baked faces " + remaining.size());
        }
        var itemFaces = checkItem(client);
        System.out.println("Bone Ribs client smoke PASS: 4 synchronized placed states, 288 baked block faces with source vertices, "
                + "signed UVs and terrain sprite, " + itemFaces + " flat GUI faces with the separate source icon");
    }

    private static List<Vertex> expectedFace(Cuboid cube, int z, Direction face, int[] uv, int turns) {
        var vertices = new ArrayList<Vertex>(4);
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = (i >> 1) & 1, dz = (i >> 2) & 1;
            int axis = face.getAxis().choose(dx, dy, dz);
            if (axis != (face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) continue;
            // Attach the signed UV to the unrotated corner before turning its position.
            int u = switch (face) {
                case NORTH -> 1 - dx;
                case EAST -> 1 - dz;
                case WEST -> dz;
                default -> dx;
            };
            int v = switch (face) {
                case UP -> dz;
                case DOWN -> 1 - dz;
                default -> 1 - dy;
            };
            var pos = turn(cube.x() + 3 * dx, cube.y() + cube.height() * dy, z + 3 * dz, turns)
                    .add(8, 0, 8).div(16);
            vertices.add(new Vertex(pos, (uv[0] + uv[2] * u) / 16F, (uv[1] + uv[3] * v) / 16F));
        }
        return vertices;
    }

    private static Vector3f turn(int x, int y, int z, int turns) {
        return switch (turns) {
            case 0 -> new Vector3f(x, y, z);
            case 1 -> new Vector3f(z, y, -x);
            case 2 -> new Vector3f(-x, y, -z);
            case 3 -> new Vector3f(-z, y, x);
            default -> throw new AssertionError("Invalid quarter turn " + turns);
        };
    }

    private static int checkItem(Minecraft client) {
        var icon = RunicBlocksClientSmoke.checkSpritePath(client, "item/bone_ribs",
                "aa5333a65a8bce2fed85c12e066ccc542a13005274a27485cf1317b7a540fc06");
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> new AssertionError("Missing Bone Ribs item " + ID));
        var state = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(state, new ItemStack(item), ItemDisplayContext.GUI, client.level, null, 0);
        require(!state.isEmpty(), "empty GUI item render state");
        var quads = new ArrayList<BakedQuad>();
        state.submit(new PoseStack(), new SubmitNodeStorage() {
            @Override
            public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                                   int[] tints, ItemQuads submitted, ItemStackRenderState.FoilType foil) {
                quads.addAll(submitted.all());
            }
        }, 0, 0, 0);
        require(!quads.isEmpty(), "no submitted GUI quads");
        boolean front = false, back = false;
        for (var quad : quads) {
            require(quad.materialInfo().sprite().contents().name().equals(icon), "GUI quad did not use the separate item icon");
            front |= quad.direction() == Direction.SOUTH;
            back |= quad.direction() == Direction.NORTH;
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                require(Math.abs(quad.position(i).z() - 0.5F) <= 0.5F / 16F + EPSILON,
                        "GUI model is not a flat icon (plus native generated edge depth)");
            }
        }
        require(front && back, "flat GUI model is missing its front or back face");
        return quads.size();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Bone Ribs client smoke: " + message);
    }
}
