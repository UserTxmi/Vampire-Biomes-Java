package com.vampirebiomes.gameplay.client;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import org.joml.Vector3f;

public final class RunicBlocksClientSmoke implements ClientModInitializer {
    static final String ENABLED = "vampirebiomes.smoke.runicBlocks";
    private static final float EPSILON = 0.0001F;
    private boolean finished;

    @Override
    public void onInitializeClient() {
        if (!Boolean.getBoolean(ENABLED) || Boolean.getBoolean(RitualFountainClientSmoke.ENABLED)) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (finished || !client.isGameLoadFinished()) return;
            // Original Bedrock terrain atlas PNGs: runic.png and runic_activated.png.
            checkBlock(client, "runic_block", false,
                    "b08e40efc921059b2da99e12c7a83d386c5dcecc1a7b2939cecf38e2c1f27636");
            checkBlock(client, "runic_block_activated", true,
                    "1c2e484052cc499e66694117a1175bff5af7c968efef9ae49772e4f812675e9c");
            checkCloth(client);
            finished = true;
            System.out.println("Runic Blocks client smoke PASS: 114 baked states (18 base/activated, 96 cloth), 684 opaque faces, source sprites and oriented UVs");
            client.stop();
        });
    }

    private static void checkBlock(Minecraft client, String name, boolean activated, String digest) {
        var block = BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> new AssertionError("Missing Runic block " + id(name)));
        var spriteId = checkSprite(client, name, digest);
        require(block.getStateDefinition().getProperty("facing") == BlockStateProperties.FACING,
                name + ": missing native six-way facing property");
        var breakable = block.getStateDefinition().getProperty("is_breakable");
        require(activated ? breakable instanceof BooleanProperty : breakable == null,
                name + ": incorrect is_breakable property");
        var states = block.getStateDefinition().getPossibleStates();
        require(states.size() == (activated ? 12 : 6), name + ": unexpected state count " + states.size());
        for (var state : states) checkState(client, state, face -> spriteId);
    }

    private static void checkCloth(Minecraft client) {
        var clothId = id("runic_block_cloth");
        var cloth = BuiltInRegistries.BLOCK.getOptional(clothId)
                .orElseThrow(() -> new AssertionError("Missing Runic block " + clothId));
        var definition = cloth.getStateDefinition();
        require(definition.getProperty("facing") == BlockStateProperties.FACING
                        && definition.getProperty("accepts_offers") instanceof BooleanProperty
                        && definition.getProperty("undestroyable") instanceof BooleanProperty
                        && definition.getProperty("item_index") instanceof IntegerProperty index
                        && index.getPossibleValues().size() == 4
                        && index.getPossibleValues().containsAll(List.of(0, 1, 2, 3)),
                clothId + ": incorrect cloth state domains");
        var states = definition.getPossibleStates();
        require(states.size() == 96, clothId + ": expected 96 states, got " + states.size());
        // Bedrock terrain atlas: runic_cloth_top.png, runic_cloth_side.png and the shared runic.png.
        var top = checkSprite(client, "runic_block_cloth_top",
                "c8fce22c512b4d8f8d26531dd4e8d39358ee5fa0581487b497970e0f8f653ff4");
        var side = checkSprite(client, "runic_block_cloth_side",
                "cbbf64ad7e440666ad59893652f2ac329c5fba3a9cd18357bd0efdf5f84f8567");
        var bottom = id("block/runic_block"); // Its source bytes were checked by checkBlock.
        for (var state : states) {
            // Local up carries the cloth top; local down carries the base rune sprite.
            // Source facing pairs share a transform, so their ends must not swap.
            var topFace = switch (state.getValue(BlockStateProperties.FACING).getAxis()) {
                case Y -> Direction.UP;
                case Z -> Direction.NORTH;
                case X -> Direction.EAST;
            };
            checkState(client, state, face -> face == topFace ? top : face == topFace.getOpposite() ? bottom : side);
        }
    }

    private static Identifier checkSprite(Minecraft client, String name, String digest) {
        var texture = id("textures/block/" + name + ".png");
        try (var png = client.getResourceManager().getResourceOrThrow(texture).open()) {
            var actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png.readAllBytes()));
            require(digest.equals(actual), texture + ": expected source SHA-256 " + digest + ", got " + actual);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new AssertionError("Could not verify Runic texture " + texture, e);
        }
        return id("block/" + name);
    }

    private static void checkState(Minecraft client, BlockState state, Function<Direction, Identifier> spriteForFace) {
        var models = client.getModelManager().getBlockStateModelSet();
        var model = models.get(state);
        require(model != models.missingModel(), state + ": missing baked model");
        var parts = new ArrayList<BlockStateModelPart>();
        model.collectParts(RandomSource.create(0L), parts);
        var quads = new ArrayList<BakedQuad>();
        for (var part : parts) {
            quads.addAll(part.getQuads(null));
            for (var face : Direction.values()) quads.addAll(part.getQuads(face));
        }
        require(quads.size() == 6, state + ": expected six baked faces, got " + quads.size());
        var found = EnumSet.noneOf(Direction.class);
        for (var quad : quads) {
            var face = quad.direction();
            String label = state + " face=" + face;
            require(found.add(face), label + ": duplicate face");
            var spriteId = spriteForFace.apply(face);
            require(spriteId.equals(quad.materialInfo().sprite().contents().name()), label + ": expected sprite "
                    + spriteId + ", got " + quad.materialInfo().sprite().contents().name());
            require(quad.materialInfo().layer() == ChunkSectionLayer.SOLID, label + ": expected opaque layer");
            checkFace(quad, state.getValue(BlockStateProperties.FACING).getAxis(), label);
        }
    }

    private static void checkFace(BakedQuad quad, Direction.Axis axis, String label) {
        var face = quad.direction();
        var sprite = quad.materialInfo().sprite();
        var uv = expectedAxes(axis, face);
        int corners = 0;
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            var pos = quad.position(i);
            int x = corner(pos.x(), label);
            int y = corner(pos.y(), label);
            int z = corner(pos.z(), label);
            require(along(face, x, y, z) == 1, label + ": vertex off the outer plane " + pos);
            int bit = 1 << (x + 2 * y + 4 * z);
            require((corners & bit) == 0, label + ": duplicate vertex " + pos);
            corners |= bit;
            int expectedU = along(uv.u(), x, y, z);
            int expectedV = along(uv.v(), x, y, z);
            long packed = quad.packedUV(i);
            float u = (UVPair.unpackU(packed) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            float v = (UVPair.unpackV(packed) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
            require(near(u, expectedU) && near(v, expectedV), label + " vertex=" + pos
                    + ": expected sprite UV " + expectedU + "," + expectedV + ", got " + u + "," + v);
        }
        for (int i = 1; i <= 2; i++) {
            var edge1 = new Vector3f(quad.position(i)).sub(quad.position0());
            var edge2 = new Vector3f(quad.position(i + 1)).sub(quad.position0());
            require(near(edge1.cross(edge2).dot(face.step()), 1), label + ": invalid face winding");
        }
    }

    private record UvAxes(Direction u, Direction v) {}

    // Directions of increasing U and V on the full cube. The source has no turn for up/down,
    // [90, 0, 0] for north/south and [0, 90, -90] for east/west. These are the Java face
    // mappings for those three orientations, including the horizontal upward end's half-turn
    // before rotation. No model JSON, reference bake, or opposite-facing state is the oracle.
    private static UvAxes expectedAxes(Direction.Axis axis, Direction face) {
        return switch (face) {
            case DOWN -> switch (axis) {
                case X -> new UvAxes(Direction.NORTH, Direction.WEST);
                case Y -> new UvAxes(Direction.EAST, Direction.NORTH);
                case Z -> new UvAxes(Direction.WEST, Direction.SOUTH);
            };
            case UP -> switch (axis) {
                case X -> new UvAxes(Direction.SOUTH, Direction.WEST);
                case Y, Z -> new UvAxes(Direction.EAST, Direction.SOUTH);
            };
            case NORTH -> axis == Direction.Axis.X ? new UvAxes(Direction.UP, Direction.WEST)
                    : new UvAxes(Direction.WEST, Direction.DOWN);
            case SOUTH -> axis == Direction.Axis.X ? new UvAxes(Direction.DOWN, Direction.WEST)
                    : new UvAxes(Direction.EAST, Direction.DOWN);
            case WEST -> switch (axis) {
                case X -> new UvAxes(Direction.SOUTH, Direction.DOWN);
                case Y -> new UvAxes(Direction.SOUTH, Direction.DOWN);
                case Z -> new UvAxes(Direction.UP, Direction.SOUTH);
            };
            case EAST -> switch (axis) {
                case X, Y -> new UvAxes(Direction.NORTH, Direction.DOWN);
                case Z -> new UvAxes(Direction.DOWN, Direction.SOUTH);
            };
        };
    }

    private static int along(Direction direction, int x, int y, int z) {
        int coordinate = direction.getAxis().choose(x, y, z);
        return direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? coordinate : 1 - coordinate;
    }

    private static int corner(float value, String label) {
        if (near(value, 0)) return 0;
        require(near(value, 1), label + ": expected a unit-cube corner, got coordinate " + value);
        return 1;
    }

    private static boolean near(float value, int expected) {
        return Math.abs(value - expected) < EPSILON;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
