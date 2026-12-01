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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

final class TallGrassFamilyClientSmoke {
    private static final float EPSILON = 0.0001F;
    private static final float DIAGONAL = (float) Math.sqrt(0.5);
    // Source RP terrain atlas bindings for the lower and upper permutations, respectively.
    private static final List<Species> SPECIES = List.of(
            new Species("dead_tall_grass", "63a87cee4b3e50edac1988ea3ffa6e70595574d30626d5a095bf5bdfb1b27d13",
                    "52f5e48c9582eb9a9a5a74600b3d14376a56ec298c8e129a79cc0b7d4f7a6653"),
            new Species("profane_tall_grass", "7facd50d7777c1118bad9d0b107345fd374d41d1c9a9a290d4ef35002d7ced32",
                    "2139b0ae635f4b2e88922a7cb6b45801e12121ade5f220190a075a6b023e0834"));
    private static final List<Direction> SIDES = List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST);

    private record Species(String name, String lowerDigest, String upperDigest) {
        Block block() {
            var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
            return BuiltInRegistries.BLOCK.getOptional(id)
                    .orElseThrow(() -> new AssertionError("Missing tall grass block " + id));
        }

        Identifier sprite(Minecraft client, DoubleBlockHalf half) {
            return RunicBlocksClientSmoke.checkSprite(client, "batch_tall_plant_" + name + "_" + half.getSerializedName(),
                    half == DoubleBlockHalf.LOWER ? lowerDigest : upperDigest);
        }
    }

    private record Pair(Species species, BlockPos pos, BlockState lower, BlockState upper) {}
    private record Vertex(Vector3f pos, float u, float v) {}

    private CompletableFuture<List<Pair>> placed;

    // Tick on the client thread in an isolated integrated world; the caller owns the timeout.
    boolean observePlacement(Minecraft client) {
        var server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) return false;
        if (placed == null) {
            var playerId = client.player.getUUID();
            placed = server.submit(() -> placePairs(server.getPlayerList().getPlayer(playerId)));
            return false;
        }
        if (!placed.isDone()) return false;
        for (var pair : placed.join()) {
            var lower = client.level.getBlockState(pair.pos());
            var upper = client.level.getBlockState(pair.pos().above());
            if (!lower.is(pair.lower().getBlock()) || !upper.is(pair.upper().getBlock())) return false;
            require(lower == pair.lower() && upper == pair.upper(), pair.pos() + ": client halves differ from server: "
                    + lower + " / " + upper);
        }
        return true;
    }

    String placementDetails(Minecraft client) {
        if (placed == null) return "server placement not submitted";
        if (!placed.isDone()) return "server placement task still pending";
        return placed.join().stream().map(pair -> pair.species().name() + " at " + pair.pos()
                + ": expected " + pair.lower() + " / " + pair.upper() + ", client has "
                + client.level.getBlockState(pair.pos()) + " / " + client.level.getBlockState(pair.pos().above()))
                .toList().toString();
    }

    private static List<Pair> placePairs(ServerPlayer player) {
        require(player != null, "missing integrated server player");
        var level = player.level();
        // Keep both columns north of the Candlestick grid (z offsets -1 through 2).
        var origin = player.blockPosition().offset(-3, 2, -3);
        var hand = InteractionHand.MAIN_HAND;
        var saved = player.getMainHandItem();
        var pairs = new ArrayList<Pair>(SPECIES.size());
        try {
            for (var species : SPECIES) {
                var block = species.block();
                var lower = origin.east(2 * pairs.size());
                var soil = lower.below();
                level.setBlockAndUpdate(lower.above(), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(lower, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(soil, Blocks.DIRT.defaultBlockState());
                var stack = new ItemStack(block);
                player.setItemInHand(hand, stack);
                var hit = new BlockHitResult(Vec3.atCenterOf(soil).relative(Direction.UP, 0.5), Direction.UP, soil, false);
                require(player.gameMode.useItemOn(player, level, stack, hand, hit).consumesAction(),
                        species.name() + ": native server placement rejected");
                var bottom = level.getBlockState(lower);
                var top = level.getBlockState(lower.above());
                require(bottom.is(block) && top.is(block)
                                && bottom.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER
                                && top.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER,
                        species.name() + ": expected native lower/upper pair, got " + bottom + " / " + top);
                pairs.add(new Pair(species, lower, bottom, top));
            }
        } finally {
            player.setItemInHand(hand, saved);
        }
        return pairs;
    }

    // Call only after observePlacement returns true. Resolve the client states, not synthetic default states.
    void check(Minecraft client) {
        require(placed != null && placed.isDone() && observePlacement(client), "placement not synchronized");
        int itemFaces = 0;
        for (var pair : placed.join()) {
            var lower = pair.species().sprite(client, DoubleBlockHalf.LOWER);
            var upper = pair.species().sprite(client, DoubleBlockHalf.UPPER);
            require(!lower.equals(upper), pair.species().name() + ": halves must have distinct sprites");
            checkHalf(client, client.level.getBlockState(pair.pos()), lower, upper, false);
            checkHalf(client, client.level.getBlockState(pair.pos().above()), upper, lower, true);
            itemFaces += checkItem(client, pair.lower().getBlock(), upper, lower);
        }
        System.out.println("Tall grass client smoke PASS: 2 synchronized native pairs, 16 source crossed-plane quads, "
                + itemFaces + " upper-sprite GUI quads; wrong-half controls rejected");
    }

    private static void checkHalf(Minecraft client, BlockState state, Identifier sprite, Identifier wrongSprite, boolean upper) {
        var quads = RunicBlocksClientSmoke.bakedQuads(client, state);
        require(quads.size() == 4, state + ": expected four double-sided cross quads, got " + quads.size());
        require(matchesCross(quads, sprite, upper), state + ": source vertices, winding, signed UVs or sprite differ");
        require(!matchesCross(quads, wrongSprite, upper), state + ": opposite half sprite unexpectedly matched");
        require(!matchesCross(quads, sprite, !upper), state + ": opposite half UVs unexpectedly matched");
        var particle = client.getModelManager().getBlockStateModelSet().getParticleMaterial(state).sprite();
        require(particle.contents().name().equals(sprite), state + ": wrong baked particle binding");
    }

    private static boolean matchesCross(List<BakedQuad> quads, Identifier sprite, boolean upper) {
        var remaining = new ArrayList<>(quads);
        for (var side : SIDES) {
            var vertices = faceVertices(side, upper);
            var normal = turn(side.getStepX(), 0, side.getStepZ());
            var matched = remaining.stream().filter(quad -> matches(quad, sprite, vertices, normal)).findFirst();
            if (matched.isEmpty()) return false;
            remaining.remove(matched.orElseThrow());
        }
        return remaining.isEmpty();
    }

    private static List<Vertex> faceVertices(Direction side, boolean upper) {
        // Bedrock tall_plant.l and tall_plant.u: two 14.4px planes at Y -45 degrees.
        // The source block Y transforms fill one block per half; the upper reflection cancels the V flip only.
        var vertices = new ArrayList<Vertex>(4);
        for (int i = 0; i < 4; i++) {
            int end = i & 1;
            int height = i >> 1;
            float distance = (end == 0 ? -7.2F : 7.2F) / 16F;
            var pos = (side.getAxis() == Direction.Axis.Z ? turn(distance, height, 0) : turn(0, height, distance))
                    .add(0.5F, 0, 0.5F);
            int u = side == Direction.NORTH || side == Direction.EAST ? 1 - end : end;
            vertices.add(new Vertex(pos, upper ? 1 - u : u, 1 - height));
        }
        return vertices;
    }

    private static Vector3f turn(float x, float y, float z) {
        return new Vector3f((x - z) * DIAGONAL, y, (x + z) * DIAGONAL);
    }

    private static boolean matches(BakedQuad quad, Identifier expectedSprite, List<Vertex> vertices, Vector3f normal) {
        var sprite = quad.materialInfo().sprite();
        if (!sprite.contents().name().equals(expectedSprite)) return false;
        // The baker stores an axis-facing direction even for a diagonal; use the actual vertex winding.
        var edge = new Vector3f(quad.position1()).sub(quad.position0());
        if (edge.cross(new Vector3f(quad.position2()).sub(quad.position0())).dot(normal) <= 0) return false;
        int used = 0;
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            int corner = 0;
            while (corner < vertices.size() && vertices.get(corner).pos().distanceSquared(quad.position(i)) >= EPSILON * EPSILON) {
                corner++;
            }
            if (corner == vertices.size() || (used & (1 << corner)) != 0) return false;
            used |= 1 << corner;
            var vertex = vertices.get(corner);
            var uv = quad.packedUV(i);
            float u = (UVPair.unpackU(uv) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(uv) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            if (Math.abs(u - vertex.u()) >= EPSILON || Math.abs(v - vertex.v()) >= EPSILON) return false;
        }
        return true;
    }

    private static int checkItem(Minecraft client, Block block, Identifier upper, Identifier lower) {
        var state = new ItemStackRenderState();
        client.getItemModelResolver().updateForTopItem(state, new ItemStack(block), ItemDisplayContext.GUI, client.level, null, 0);
        require(!state.isEmpty(), block + ": empty GUI model");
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
            var sprite = quad.materialInfo().sprite().contents().name();
            require(upper.equals(sprite) && !lower.equals(sprite), block + ": GUI must use upper sprite, got " + sprite);
            front |= quad.direction() == Direction.SOUTH;
            back |= quad.direction() == Direction.NORTH;
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                require(Math.abs(quad.position(i).z() - 0.5F) <= 0.5F / 16F + EPSILON, block + ": GUI icon is not flat");
            }
        }
        require(front && back, block + ": missing GUI front or back quad");
        return quads.size();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("Tall grass client smoke: " + message);
    }
}
