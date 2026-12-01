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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class GothicCandlestickClientSmoke {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final List<Direction> FACES = List.of(Direction.DOWN, Direction.UP, Direction.NORTH,
            Direction.SOUTH, Direction.WEST, Direction.EAST);
    private static final float EPSILON = 0.0001F;

    // Original RP/models/blocks/bg/gothic_candlesticks_floor.json, ground_0.
    // Its bone pivot is (0,1,0), but neither the bone nor its cubes rotate locally.
    // UV rows are (u,v,signed du,signed dv) in the original 32x32 terrain sprite.
    private static final List<Cube> SOURCE = List.of(
            new Cube(-1, 5, -1, 2, 3, 2, new float[][] {
                    {6, 20, 2, -2}, {6, 16, 2, 2}, {0, 16, 2, 4.28571F}, {2, 16, 2, 4.28571F},
                    {4, 16, 2, 4.28571F}, {16, 0, 2, 4.28571F}}),
            new Cube(-1, 1, -1, 2, 4, 2, new float[][] {
                    {6, 20, 2, -2}, {6, 16, 2, 2}, {0, 20.28571F, 2, 5.71429F}, {2, 20.28571F, 2, 5.71429F},
                    {4, 20.28571F, 2, 5.71429F}, {16, 4.28571F, 2, 5.71429F}}),
            new Cube(-0.5F, 15, 0, 1, 1, 0, new float[][] {
                    {0, 0, 1, 0}, {0, 0, 1, 0}, {30, 21, 1, 1}, {30, 21, 1, 1}, {0, 0, 0, 1}, {0, 0, 0, 1}}),
            new Cube(-1, 9, -1, 2, 6, 2, new float[][] {
                    {30, 32, 2, -2}, {30, 22.2F, 2, 1.8F}, {30, 24, 2, 6}, {30, 24, 2, 6},
                    {30, 24, 2, 6}, {30, 24, 2, 6}}),
            new Cube(-4, 0, -4, 8, 1, 8, new float[][] {
                    {0, 16, 8, -8}, {0, 0, 8, 8}, {24, 0, 8, 1}, {24, 2, 8, 1}, {24, 3, 8, 1}, {24, 1, 8, 1}}),
            new Cube(-2, 8, -2, 4, 1, 4, new float[][] {
                    {6, 24, 4, -4}, {16, 18, 4, 4}, {24, 11, 4, 1}, {24, 13, 4, 1}, {24, 14, 4, 1}, {24, 12, 4, 1}}));

    // Original BP/blocks/vb/gothic_candlestick.json: right-handed Y quarter turns
    // around the block center, followed by world-axis translations (blocks).
    private static final List<Orientation> ORIENTATIONS = List.of(
            new Orientation(Direction.NORTH, 0, 0, -0.13F),
            new Orientation(Direction.EAST, 3, 0.13F, 0),
            new Orientation(Direction.SOUTH, 2, 0, 0.13F),
            new Orientation(Direction.WEST, 1, -0.13F, 0));

    private record Cube(float x, int y, int z, int dx, int dy, int dz, float[][] uv) {}
    private record Orientation(Direction facing, int turns, float tx, float tz) {}
    private record Vertex(Vector3f pos, float u, float v) {}

    private CompletableFuture<List<BlockPos>> placed;

    boolean observePlacement(Minecraft client) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> new AssertionError("Missing Gothic Candlestick block " + ID));
        if (placed == null) {
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            placed = server.submit(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                var level = player.level();
                var origin = player.blockPosition().offset(-3, 3, -1);
                var oldStack = player.getMainHandItem();
                float oldYaw = player.getYRot();
                var positions = new ArrayList<BlockPos>(ORIENTATIONS.size());
                try {
                    for (var orientation : ORIENTATIONS) {
                        var pos = origin.south(positions.size());
                        var support = pos.below();
                        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
                        player.setYRot(orientation.facing().toYRot());
                        var stack = new ItemStack(block);
                        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                        var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5),
                                Direction.UP, support, false);
                        require(player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit).consumesAction(),
                                "player placement rejected for " + orientation.facing());
                        var state = level.getBlockState(pos);
                        require(state.is(block) && state.getValue(BlockStateProperties.HORIZONTAL_FACING) == orientation.facing(),
                                "wrong server placement for " + orientation.facing() + ": " + state);
                        positions.add(pos);
                    }
                } finally {
                    player.setYRot(oldYaw);
                    player.setItemInHand(InteractionHand.MAIN_HAND, oldStack);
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
            require(state.getValue(BlockStateProperties.HORIZONTAL_FACING) == ORIENTATIONS.get(i).facing(),
                    "client received wrong facing at " + positions.get(i) + ": " + state);
        }
        return true;
    }

    void check(Minecraft client) {
        // The source block's candle and pedestal materials both bind this terrain PNG.
        var terrain = RunicBlocksClientSmoke.checkSprite(client, "gothic_candlestick",
                "843a945a5af19bc8f1356558f7894cb82ec57515aa065fa9b2ad705c344e20d3");
        var positions = placed.join();
        for (int i = 0; i < positions.size(); i++) {
            var state = client.level.getBlockState(positions.get(i));
            var orientation = ORIENTATIONS.get(i);
            var particle = client.getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
            require(particle.contents().name().equals(terrain), state + ": wrong particle sprite");
            var quads = RunicBlocksClientSmoke.bakedQuads(client, state);
            require(quads.size() == 32, state + ": expected 32 baked faces including both wick faces, got " + quads.size());
            checkFaces(quads, orientation, terrain, state.toString(), false);
            if (orientation.facing().getAxis() == Direction.Axis.X) {
                checkFaces(quads, orientation, terrain, state.toString(), true);
            }
        }
        int itemFaces = checkItem(client, terrain);
        System.out.println("Gothic Candlestick client smoke PASS: 4 synchronized player placements, 128 baked block faces, "
                + "source vertices, signed UVs and terrain sprite, reversed east/west rotation rejected, "
                + itemFaces + " flat GUI faces using the separate source icon");
    }

    private static void checkFaces(List<BakedQuad> quads, Orientation orientation, Identifier terrain, String state,
                                   boolean reversed) {
        // The negative control changes only the rotation: it retains the correct translated center.
        int turns = reversed ? 4 - orientation.turns() : orientation.turns();
        var remaining = new ArrayList<>(quads);
        for (var cube : SOURCE) {
            for (int i = 0; i < FACES.size(); i++) {
                var face = FACES.get(i);
                var uv = cube.uv()[i];
                if (uv[2] == 0 || uv[3] == 0) continue;
                var vertices = expectedFace(cube, face, uv, orientation, turns);
                var positions = vertices.stream().map(Vertex::pos).toList();
                var normal = turn(face.getStepX(), face.getStepY(), face.getStepZ(), turns);
                var quad = remaining.stream().filter(q -> RunicBlocksClientSmoke.matchesFace(q, positions, normal)
                                && q.materialInfo().sprite().contents().name().equals(terrain) && matchesUV(q, vertices))
                        .findFirst();
                if (reversed && quad.isEmpty()) return;
                require(quad.isPresent(), state + ": no matching " + face + " quad with source winding, sprite and signed UVs at " + vertices);
                remaining.remove(quad.orElseThrow());
            }
        }
        require(!reversed, state + ": reversed east/west source rotation unexpectedly matched");
        require(remaining.isEmpty(), state + ": unexpected baked faces " + remaining.size());
    }

    private static boolean matchesUV(BakedQuad quad, List<Vertex> vertices) {
        var sprite = quad.materialInfo().sprite();
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            var position = quad.position(i);
            var expected = vertices.stream().filter(v -> v.pos().distanceSquared(position) < EPSILON * EPSILON)
                    .findFirst().orElseThrow();
            var packed = quad.packedUV(i);
            float u = (UVPair.unpackU(packed) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(packed) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            if (!(Math.abs(u - expected.u()) < EPSILON && Math.abs(v - expected.v()) < EPSILON)) return false;
        }
        return true;
    }

    private static List<Vertex> expectedFace(Cube cube, Direction face, float[] uv, Orientation orientation, int turns) {
        var vertices = new ArrayList<Vertex>(4);
        for (int i = 0; i < 8; i++) {
            int dx = i & 1, dy = (i >> 1) & 1, dz = (i >> 2) & 1;
            if (face.getAxis().choose(dx, dy, dz) != (face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0)) continue;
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
            var pos = turn(cube.x() + cube.dx() * dx, cube.y() + cube.dy() * dy, cube.z() + cube.dz() * dz, turns)
                    .div(16).add(0.5F + orientation.tx(), 0, 0.5F + orientation.tz());
            vertices.add(new Vertex(pos, (uv[0] + uv[2] * u) / 32, (uv[1] + uv[3] * v) / 32));
        }
        return vertices;
    }

    private static Vector3f turn(float x, float y, float z, int turns) {
        return switch (turns) {
            case 0 -> new Vector3f(x, y, z);
            case 1 -> new Vector3f(z, y, -x);
            case 2 -> new Vector3f(-x, y, -z);
            case 3 -> new Vector3f(-z, y, x);
            default -> throw new AssertionError("Invalid source quarter turn " + turns);
        };
    }

    private static int checkItem(Minecraft client, Identifier terrain) {
        var icon = RunicBlocksClientSmoke.checkSpritePath(client, "item/gothic_candlestick",
                "2bdba3464cd731d607f1ca737641beddb08089fd595edc0cd47d854e087ba230");
        require(!icon.equals(terrain), "inventory and terrain sprites must be distinct");
        var item = BuiltInRegistries.ITEM.getOptional(ID)
                .orElseThrow(() -> new AssertionError("Missing Gothic Candlestick item " + ID));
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
        boolean front = false, back = false;
        for (var quad : quads) {
            require(quad.materialInfo().sprite().contents().name().equals(icon), "GUI quad did not use the separate item icon");
            front |= quad.direction() == Direction.SOUTH;
            back |= quad.direction() == Direction.NORTH;
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                require(Math.abs(quad.position(i).z() - 0.5F) <= 0.5F / 16F + EPSILON, "GUI model is not a flat icon");
            }
        }
        require(front && back, "flat GUI model is missing its front or back face");
        return quads.size();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Gothic Candlestick client smoke: " + message);
    }
}
