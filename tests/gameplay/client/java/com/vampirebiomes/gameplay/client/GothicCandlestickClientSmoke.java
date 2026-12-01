package com.vampirebiomes.gameplay.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class GothicCandlestickClientSmoke {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "gothic_candlestick");
    private static final List<Direction> FACES = List.of(Direction.DOWN, Direction.UP, Direction.NORTH,
            Direction.SOUTH, Direction.WEST, Direction.EAST);
    private static final float EPSILON = 0.0001F;

    // Original RP/models/blocks/bg/gothic_candlesticks_floor.json, ground_0 through ground_3.
    // UV rows are (u,v,signed du,signed dv) in source 32x32 pixels, in FACES order.
    private static final float[][][] UV = {
            {{6, 20, 2, -2}, {6, 16, 2, 2}, {0, 16, 2, 4.28571F}, {2, 16, 2, 4.28571F}, {4, 16, 2, 4.28571F}, {16, 0, 2, 4.28571F}},
            {{6, 20, 2, -2}, {6, 16, 2, 2}, {0, 20.28571F, 2, 5.71429F}, {2, 20.28571F, 2, 5.71429F}, {4, 20.28571F, 2, 5.71429F}, {16, 4.28571F, 2, 5.71429F}},
            {{0, 0, 1, 0}, {0, 0, 1, 0}, {30, 21, 1, 1}, {30, 21, 1, 1}, {0, 0, 0, 1}, {0, 0, 0, 1}},
            {{30, 32, 2, -2}, {30, 22.2F, 2, 1.8F}, {30, 24, 2, 6}, {30, 24, 2, 6}, {30, 24, 2, 6}, {30, 24, 2, 6}},
            {{0, 16, 8, -8}, {0, 0, 8, 8}, {24, 0, 8, 1}, {24, 2, 8, 1}, {24, 3, 8, 1}, {24, 1, 8, 1}},
            {{6, 24, 4, -4}, {16, 18, 4, 4}, {24, 11, 4, 1}, {24, 13, 4, 1}, {24, 14, 4, 1}, {24, 12, 4, 1}},
            {{6, 20, 2, -2}, {6, 16, 2, 2}, {0, 16, 2, 10}, {2, 16, 2, 10}, {4, 16, 2, 10}, {16, 0, 2, 10}},
            {{0, 0, 8, 0}, {0, 0, 8, 0}, {8, 10, 8, 5}, {8, 15, 8, 5}, {0, 0, 0, 5}, {0, 0, 0, 5}},
            {{0, 0, 8, 0}, {0, 0, 8, 0}, {8, 0, 8, 5}, {8, 5, 8, 5}, {0, 0, 0, 5}, {0, 0, 0, 5}},
            {{8, 0, -8, 0}, {8, 0, -8, 0}, {16, 0, -8, 5}, {16, 5, -8, 5}, {0, 0, 0, 5}, {0, 0, 0, 5}}
    };
    private static final List<List<Cube>> SOURCE = List.of(
            List.of(
                    new Cube(-1, 5, -1, 2, 3, 2, 0),
                    new Cube(-1, 1, -1, 2, 4, 2, 1),
                    new Cube(-0.5F, 15, 0, 1, 1, 0, 2),
                    new Cube(-1, 9, -1, 2, 6, 2, 3),
                    new Cube(-4, 0, -4, 8, 1, 8, 4),
                    new Cube(-2, 8, -2, 4, 1, 4, 5)),
            List.of(
                    new Cube(-1, 1, -1, 2, 10, 2, 6),
                    new Cube(-4, 0, -4, 8, 1, 8, 4),
                    new Cube(-10, 10, -2, 4, 1, 4, 5),
                    new Cube(6, 10, -2, 4, 1, 4, 5),
                    new Cube(-9, 5, 0, 8, 5, 0, 7),
                    new Cube(1, 5, 0, 8, 5, 0, 8),
                    new Cube(7, 11, -1, 2, 6, 2, 3),
                    new Cube(-9, 11, -1, 2, 6, 2, 3),
                    new Cube(7.5F, 17, 0, 1, 1, 0, 2),
                    new Cube(-8.5F, 17, 0, 1, 1, 0, 2)),
            List.of(
                    new Cube(-1, 1, -1, 2, 10, 2, 6),
                    new Cube(-4, 0, -4, 8, 1, 8, 4),
                    new Cube(1, 5, 0, 8, 5, 0, 8),
                    new Cube(-9, 5, 0, 8, 5, 0, 7),
                    new Cube(-2, 11, -2, 4, 1, 4, 5),
                    new Cube(6, 10, -2, 4, 1, 4, 5),
                    new Cube(-10, 10, -2, 4, 1, 4, 5),
                    new Cube(-9, 11, -1, 2, 6, 2, 3),
                    new Cube(-8.5F, 17, 0, 1, 1, 0, 2),
                    new Cube(-1, 12, -1, 2, 6, 2, 3),
                    new Cube(-0.5F, 18, 0, 1, 1, 0, 2),
                    new Cube(7, 11, -1, 2, 6, 2, 3),
                    new Cube(7.5F, 17, 0, 1, 1, 0, 2)),
            List.of(
                    new Cube(-1, 1, -1, 2, 10, 2, 6),
                    new Cube(-4, 0, -4, 8, 1, 8, 4),
                    new Cube(-2, 10, 6, 4, 1, 4, 5),
                    new Cube(-9, 5, 0, 8, 5, 0, 7),
                    new Cube(0, 5, 3, 8, 5, 0, 8, new Vector3f(1, 8, 2)),
                    new Cube(6, 10, -2, 4, 1, 4, 5),
                    new Cube(1, 5, 0, 8, 5, 0, 8),
                    new Cube(-2, 10, -10, 4, 1, 4, 5),
                    new Cube(-10, 10, -2, 4, 1, 4, 5),
                    new Cube(-1, 11, 7, 2, 6, 2, 3),
                    new Cube(-0.5F, 17, 8, 1, 1, 0, 2),
                    new Cube(7, 11, -1, 2, 6, 2, 3),
                    new Cube(7.5F, 17, 0, 1, 1, 0, 2),
                    new Cube(-1, 11, -9, 2, 6, 2, 3),
                    new Cube(-0.5F, 17, -8, 1, 1, 0, 2),
                    new Cube(-9, 11, -1, 2, 6, 2, 3),
                    new Cube(-8.5F, 17, 0, 1, 1, 0, 2),
                    new Cube(-6, 5, -1, 8, 5, 0, 9, new Vector3f(1, 8, -2))));
    private static final int[] FACE_COUNTS = {32, 44, 58, 76};

    // Original BP/blocks/vb/gothic_candlestick.json: right-handed Y quarter turns
    // around the block center, followed by world-axis translations (blocks).
    private static final List<Orientation> ORIENTATIONS = List.of(
            new Orientation(Direction.NORTH, 0, 0, -0.13F),
            new Orientation(Direction.EAST, 3, 0.13F, 0),
            new Orientation(Direction.SOUTH, 2, 0, 0.13F),
            new Orientation(Direction.WEST, 1, -0.13F, 0));

    // The four bone pivots (0,1,0) are unrotated. Only two arms rotate locally:
    // source -90 degrees about Y around the specified cube pivot.
    private record Cube(float x, int y, int z, int dx, int dy, int dz, int uv, Vector3f pivot) {
        Cube(float x, int y, int z, int dx, int dy, int dz, int uv) {
            this(x, y, z, dx, dy, dz, uv, null);
        }
    }
    private record Pose(BlockPos pos, Orientation orientation, int amount) {}
    private record Orientation(Direction facing, int turns, float tx, float tz) {}
    private record Vertex(Vector3f pos, float u, float v) {}
    private record Face(BakedQuad quad, boolean candle) {}

    private static final long PLACEMENT_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(15);
    private CompletableFuture<List<Pose>> placed;
    private CompletableFuture<Void> ignited;
    private final List<List<Face>> unlitFaces = new ArrayList<>();
    private Identifier terrain;
    private long placementStarted;

    boolean observePlacement(Minecraft client) {
        var block = BuiltInRegistries.BLOCK.getOptional(ID)
                .orElseThrow(() -> new AssertionError("Missing Gothic Candlestick block " + ID));
        if (placed == null) {
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            placementStarted = System.nanoTime();
            placed = server.submit(() -> {
                var player = server.getPlayerList().getPlayer(playerId);
                require(player != null, "missing integrated server player");
                var level = player.level();
                var feet = player.blockPosition();
                // Keep the entire 4×4 grid in the player's tracked chunk, and
                // place it above the grass fixture's upper halves and the Bone Ribs.
                var origin = new BlockPos(gridStart(feet.getX()), feet.getY() + 6, gridStart(feet.getZ()));
                var oldStack = player.getMainHandItem();
                float oldYaw = player.getYRot();
                var poses = new ArrayList<Pose>(ORIENTATIONS.size() * SOURCE.size());
                try {
                    for (int row = 0; row < ORIENTATIONS.size(); row++) {
                        var orientation = ORIENTATIONS.get(row);
                        player.setYRot(orientation.facing().toYRot());
                        for (int amount = 0; amount < SOURCE.size(); amount++) {
                            var pos = origin.east(amount).south(row);
                            var support = pos.below();
                            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                            level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
                            var stack = new ItemStack(block, amount + 1);
                            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                            for (int step = 0; step <= amount; step++) {
                                var clicked = step == 0 ? support : pos;
                                var hit = new BlockHitResult(Vec3.atCenterOf(clicked).relative(Direction.UP, 0.5),
                                        Direction.UP, clicked, false);
                                require(player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, hit).consumesAction(),
                                        "player item use rejected for " + orientation.facing() + " amount=" + step);
                                var state = level.getBlockState(pos);
                                require(state.is(block), "wrong server placement at " + pos + ": " + state);
                                checkState(state, new Pose(pos, orientation, step), false);
                            }
                            poses.add(new Pose(pos, orientation, amount));
                        }
                    }
                } finally {
                    player.setYRot(oldYaw);
                    player.setItemInHand(InteractionHand.MAIN_HAND, oldStack);
                }
                return poses;
            });
            return false;
        }
        boolean expired = System.nanoTime() - placementStarted >= PLACEMENT_TIMEOUT_NANOS;
        if (!placed.isDone()) {
            require(!expired, "server placement task did not finish within 15 seconds");
            return false;
        }
        if (ignited != null && !ignited.isDone()) {
            require(!expired, "server ignition task did not finish within 15-second fixture limit");
            return false;
        }
        boolean expectLit = ignited != null;
        if (expectLit) ignited.join();
        if (!statesSynchronized(client, block, expectLit, expired)) return false;
        if (expectLit) return true;

        // Check actual unlit client models before submitting any ignition interactions.
        terrain = RunicBlocksClientSmoke.checkSprite(client, "gothic_candlestick",
                "843a945a5af19bc8f1356558f7894cb82ec57515aa065fa9b2ad705c344e20d3");
        for (var pose : placed.join()) {
            var state = client.level.getBlockState(pose.pos());
            var quads = bakedFaces(client, state, pose);
            unlitFaces.add(checkFaces(quads, pose, terrain, state.toString(), false));
            if (pose.orientation().facing().getAxis() == Direction.Axis.X) {
                checkFaces(quads, pose, terrain, state.toString(), true);
            }
        }
        var server = client.getSingleplayerServer();
        var playerId = client.player.getUUID();
        var poses = placed.join();
        ignited = server.submit(() -> {
            var player = server.getPlayerList().getPlayer(playerId);
            require(player != null, "missing integrated server player for ignition");
            var level = player.level();
            var oldStack = player.getMainHandItem();
            var tool = new ItemStack(Items.FLINT_AND_STEEL);
            try {
                player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                for (var pose : poses) {
                    var pos = pose.pos();
                    var state = level.getBlockState(pos);
                    require(state.is(block), "missing server candlestick before ignition: " + pos + ": " + state);
                    checkState(state, pose, false);
                    var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
                    require(player.gameMode.useItemOn(player, level, tool, InteractionHand.MAIN_HAND, hit).consumesAction(),
                            "flint and steel interaction rejected at " + pos);
                    state = level.getBlockState(pos);
                    require(state.is(block), "ignition replaced candlestick at " + pos + ": " + state);
                    checkState(state, pose, true);
                }
            } finally {
                player.setItemInHand(InteractionHand.MAIN_HAND, oldStack);
            }
        });
        return false;
    }

    private boolean statesSynchronized(Minecraft client, Block block, boolean expectLit, boolean expired) {
        var pending = new ArrayList<String>();
        for (var pose : placed.join()) {
            var pos = pose.pos();
            var state = client.level.getBlockState(pos);
            // The server verified each resulting state before completing the task.
            // Placement and stacking updates can reach the client on separate ticks.
            if (!state.is(block) || amount(state) != pose.amount() || lit(state) != expectLit) {
                if (!expired) return false;
                pending.add(pos + " [client chunk loaded=" + client.level.hasChunkAt(pos)
                        + ", expected facing=" + pose.orientation().facing() + ", amount=" + pose.amount()
                        + ", expected lit=" + expectLit + ", client state=" + state + "]");
            } else {
                checkState(state, pose, expectLit);
            }
        }
        require(pending.isEmpty(), "client did not synchronize server-verified floor poses within 15 seconds: " + pending);
        return true;
    }

    private static int gridStart(int coordinate) {
        int local = Math.floorMod(coordinate, 16);
        return coordinate - local + Math.clamp(local - 1, 0, 12);
    }

    private static int amount(BlockState state) {
        var property = state.getBlock().getStateDefinition().getProperty("amount");
        require(property instanceof IntegerProperty, "missing integer amount property");
        return state.getValue((IntegerProperty) property);
    }

    private static boolean lit(BlockState state) {
        var property = state.getBlock().getStateDefinition().getProperty("is_lit");
        require(property instanceof BooleanProperty, "missing boolean is_lit property");
        return state.getValue((BooleanProperty) property);
    }

    private static void checkState(BlockState state, Pose pose, boolean expectLit) {
        require(state.getValue(BlockStateProperties.HORIZONTAL_FACING) == pose.orientation().facing()
                        && amount(state) == pose.amount(), "wrong floor pose at " + pose.pos() + ": " + state);
        int expected = expectLit ? 6 + 3 * pose.amount() : 0;
        require(lit(state) == expectLit && state.getLightEmission() == expected,
                pose.pos() + ": expected lit=" + expectLit + " and emission=" + expected + ", got "
                        + state + " and emission=" + state.getLightEmission());
    }

    void check(Minecraft client) {
        int index = 0;
        for (var pose : placed.join()) {
            var state = client.level.getBlockState(pose.pos());
            checkState(state, pose, true);
            var litFaces = checkFaces(bakedFaces(client, state, pose), pose, terrain, state.toString(), false);
            var baseline = unlitFaces.get(index++);
            for (int i = 0; i < litFaces.size(); i++) {
                var face = litFaces.get(i);
                var before = baseline.get(i).quad().materialInfo();
                var after = face.quad().materialInfo();
                var hint = face.candle() ? Direction.UP : before.shadeDirectionOverride();
                // UP geometric normals are not UP material overrides. The matched
                // unlit quad supplies the baseline independently of its normal.
                require(before.shadeDirectionOverride() == null && after.shadeDirectionOverride() == hint
                                && after.layer() == before.layer() && after.lightEmission() == before.lightEmission(),
                        state + ": wrong " + (face.candle() ? "candle" : "pedestal") + " face material on " + face.quad().direction()
                                + "; shade hint " + before.shadeDirectionOverride() + " -> " + after.shadeDirectionOverride());
            }
        }
        int itemFaces = checkItem(client, terrain);
        System.out.println("Gothic Candlestick client smoke PASS: 16 synchronized floor poses from player item use, 840 baked block faces, "
                + "source vertices, signed UVs and terrain sprite, reversed east/west rotation rejected, "
                + itemFaces + " flat GUI faces using the separate source icon");
        System.out.println("Gothic Candlestick lit client smoke PASS: 16 synchronized ignitions, emission 6/9/12/15, "
                + "840 baked faces with source geometry and signed UVs, candle-only UP shade overrides");
    }

    private List<BakedQuad> bakedFaces(Minecraft client, BlockState state, Pose pose) {
        var particle = client.getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
        require(particle.contents().name().equals(terrain), state + ": wrong particle sprite");
        var quads = RunicBlocksClientSmoke.bakedQuads(client, state);
        int count = FACE_COUNTS[pose.amount()];
        require(quads.size() == count, state + ": expected " + count + " baked faces, got " + quads.size());
        return quads;
    }

    private static List<Face> checkFaces(List<BakedQuad> quads, Pose pose, Identifier terrain, String state, boolean reversed) {
        // The negative control changes only the rotation: it retains the correct translated center.
        var orientation = pose.orientation();
        int turns = reversed ? 4 - orientation.turns() : orientation.turns();
        var remaining = new ArrayList<>(quads);
        var matched = new ArrayList<Face>();
        for (var cube : SOURCE.get(pose.amount())) {
            for (int i = 0; i < FACES.size(); i++) {
                var face = FACES.get(i);
                var uv = UV[cube.uv()][i];
                if (uv[2] == 0 || uv[3] == 0) continue;
                var vertices = expectedFace(cube, face, uv, orientation, turns);
                var positions = vertices.stream().map(Vertex::pos).toList();
                int normalTurns = (turns + (cube.pivot() == null ? 0 : 3)) % 4;
                var normal = turn(face.getStepX(), face.getStepY(), face.getStepZ(), normalTurns);
                var quad = remaining.stream().filter(q -> RunicBlocksClientSmoke.matchesFace(q, positions, normal)
                                && q.materialInfo().sprite().contents().name().equals(terrain) && matchesUV(q, vertices))
                        .findFirst();
                if (reversed && quad.isEmpty()) return List.of();
                require(quad.isPresent(), state + ": no matching " + face + " quad with source winding, sprite and signed UVs at " + vertices);
                var baked = quad.orElseThrow();
                remaining.remove(baked);
                // Source UV rows 2 and 3 belong to the candle material (wick and wax).
                matched.add(new Face(baked, cube.uv() == 2 || cube.uv() == 3));
            }
        }
        require(!reversed, state + ": reversed east/west source rotation unexpectedly matched");
        require(remaining.isEmpty(), state + ": unexpected baked faces " + remaining.size());
        return matched;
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
            var pos = new Vector3f(cube.x() + cube.dx() * dx, cube.y() + cube.dy() * dy, cube.z() + cube.dz() * dz);
            if (cube.pivot() != null) {
                pos.sub(cube.pivot());
                pos = turn(pos.x(), pos.y(), pos.z(), 3).add(cube.pivot());
            }
            pos = turn(pos.x(), pos.y(), pos.z(), turns).div(16).add(0.5F + orientation.tx(), 0, 0.5F + orientation.tz());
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
