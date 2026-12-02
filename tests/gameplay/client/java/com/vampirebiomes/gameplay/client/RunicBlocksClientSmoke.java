package com.vampirebiomes.gameplay.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.Shapes;
import org.joml.Vector3f;

public final class RunicBlocksClientSmoke implements ClientModInitializer {
    static final String ENABLED = "vampirebiomes.smoke.runicBlocks";
    private static final float EPSILON = 0.0001F;
    private static final int READINESS_LIMIT_TICKS = 400;
    private static final String SOURCE_ARCHIVE = "Vampire Biomes Add-On 1.0.0 (addon).mcaddon";
    private final BoneRibsClientSmoke boneRibs = new BoneRibsClientSmoke();
    private final GothicCandlestickClientSmoke gothicCandlestick = new GothicCandlestickClientSmoke();
    private final TallGrassFamilyClientSmoke tallGrass = new TallGrassFamilyClientSmoke();
    private final SpiderLillyClientSmoke spiderLilly = new SpiderLillyClientSmoke();
    private NativeWoodDoorClientSmoke nativeDoors;
    private boolean worldRequested;
    private boolean finished;
    private int waitingTicks;

    @Override
    public void onInitializeClient() {
        if (!Boolean.getBoolean(ENABLED) || Boolean.getBoolean(RitualFountainClientSmoke.ENABLED)) return;
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (finished || !client.isGameLoadFinished()) return;
            if (!worldRequested) {
                worldRequested = true;
                DecorativeBookshelfClientSmoke.openWorld(client);
                return;
            }
            if (client.level == null || client.player == null || client.getSingleplayerServer() == null) {
                waitFor(client, "integrated world and local player");
                return;
            }
            if (!boneRibs.observePlacement(client)) {
                waitFor(client, "Bone Ribs server placement and client sync");
                return;
            }
            if (!gothicCandlestick.observePlacement(client)) {
                waitFor(client, "Gothic Candlestick server placement and client sync");
                return;
            }
            if (!tallGrass.observePlacement(client)) {
                waitFor(client, "Tall Grass server placement and client sync");
                return;
            }
            if (!spiderLilly.observePlacement(client)) {
                waitFor(client, "Red Spider Lilly server placement and client sync");
                return;
            }
            if (nativeDoors == null) {
                nativeDoors = new NativeWoodDoorClientSmoke(resolveSourceArchive(client));
            }
            if (!nativeDoors.tick(client)) return;

            // Original Bedrock terrain atlas PNGs: runic.png and runic_activated.png.
            checkBlock(client, "runic_block", false,
                    "b08e40efc921059b2da99e12c7a83d386c5dcecc1a7b2939cecf38e2c1f27636");
            checkBlock(client, "runic_block_activated", true,
                    "1c2e484052cc499e66694117a1175bff5af7c968efef9ae49772e4f812675e9c");
            checkCloth(client);
            checkSkullWithCandle(client);
            checkRitualAltar(client);
            DecorativeBookshelfClientSmoke.check(client);
            boneRibs.check(client);
            gothicCandlestick.check(client);
            tallGrass.check(client);
            var archive = resolveSourceArchive(client);
            NativeTrapdoorClientSmoke.check(client, archive);
            TallPlantAnimationClientSmoke.check(client, archive);
            spiderLilly.check(client, archive);
            finished = true;
            System.out.println("Runic Blocks client smoke PASS: 114 baked states (18 base/activated, 96 cloth), 684 opaque faces, source sprites and oriented UVs");
            System.out.println("Skull with Candle client smoke PASS: 8 baked states, 16 faces per state including 2 wick planes, source sprite and layer checks, exact tilt and facing, lit/unlit parity");
            System.out.println("Ritual Altar client smoke PASS: 16 baked states, 20 faces per state, four source cuboids, source sprite and signed UVs, scroll/offer parity");
            System.out.println("Ritual Altar neighbor culling PASS: 128 emitted oak log and stone faces, air and solid controls, full-cube collision and outline preserved");
            System.out.println("Skull with Candle and Ritual Fountain neighbor culling PASS: 64 and 80 emitted oak log and stone faces respectively; full-cube collision, outline, and lighting properties preserved");
            client.stop();
        });
    }

    private static Path resolveSourceArchive(Minecraft client) {
        // Loom starts the client under .local/hunter-client-smoke, not the worktree root.
        var runDirectory = client.gameDirectory.toPath().toAbsolutePath().normalize();
        for (var directory = runDirectory; directory != null; directory = directory.getParent()) {
            var candidate = directory.resolve(SOURCE_ARCHIVE);
            if (Files.isRegularFile(candidate)) return candidate;
        }
        throw new AssertionError("Runic Blocks client smoke: missing " + SOURCE_ARCHIVE + " above " + runDirectory);
    }

    private void waitFor(Minecraft client, String phase) {
        if (++waitingTicks >= READINESS_LIMIT_TICKS) {
            String detail = phase.startsWith("Tall Grass") ? ": " + tallGrass.placementDetails(client) : "";
            throw new AssertionError("Runic Blocks client smoke: waiting for " + phase + " after "
                    + waitingTicks + " client ticks since requesting the world" + detail);
        }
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

    static Identifier checkSprite(Minecraft client, String name, String digest) {
        return checkSpritePath(client, "block/" + name, digest);
    }

    static Identifier checkSpritePath(Minecraft client, String path, String digest) {
        var texture = id("textures/" + path + ".png");
        try (var png = client.getResourceManager().getResourceOrThrow(texture).open()) {
            var actual = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png.readAllBytes()));
            require(digest.equals(actual), texture + ": expected source SHA-256 " + digest + ", got " + actual);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new AssertionError("Could not verify source texture " + texture, e);
        }
        return id(path);
    }

    private static void checkSkullWithCandle(Minecraft client) {
        String name = "skull_with_candle";
        var block = BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> new AssertionError("Missing Skull with Candle block " + id(name)));
        var definition = block.getStateDefinition();
        var facing = BlockStateProperties.HORIZONTAL_FACING;
        if (definition.getProperty("facing") != facing
                || !(definition.getProperty("is_lit") instanceof BooleanProperty lit)) {
            throw new AssertionError("Skull with Candle requires horizontal facing and boolean is_lit");
        }
        require(definition.getPossibleStates().size() == 8, name + ": expected eight states");
        var spriteId = checkSprite(client, name,
                "483995192791a57043f9b197b8c9eaab1be27b25310a5a6e2564a35c5f268bf5");
        var models = client.getModelManager().getBlockStateModelSet();
        for (var direction : Direction.Plane.HORIZONTAL) {
            var unlit = block.defaultBlockState().setValue(facing, direction).setValue(lit, false);
            var burning = unlit.setValue(lit, true);
            var quads = bakedQuads(client, unlit);
            require(quads.equals(bakedQuads(client, burning)), burning + ": lit flag changed baked quads");
            for (var state : List.of(unlit, burning)) {
                require(state.getLightEmission() == (state.getValue(lit) ? 15 : 0),
                        state + ": changed pre-fix light emission");
                var particle = models.getParticleMaterial(state).sprite().contents().name();
                require(spriteId.equals(particle), state + ": expected particle sprite " + spriteId + ", got " + particle);
            }
            for (var quad : quads) {
                var material = quad.materialInfo();
                var sprite = material.sprite().contents();
                require(spriteId.equals(sprite.name()), unlit + ": wrong face sprite " + sprite.name());
                // Unused atlas pixels have binary alpha (CUTOUT for the whole sprite), but
                // all 16 source UV rectangles sample only opaque pixels (SOLID per quad).
                require(ChunkSectionLayer.byTransparency(sprite.transparency()) == ChunkSectionLayer.CUTOUT,
                        unlit + ": expected binary alpha in the full terrain sprite");
                require(material.layer() == ChunkSectionLayer.SOLID,
                        unlit + ": expected opaque sampled UVs, got " + material.layer());
            }
            checkSkullGeometry(unlit, direction, quads);
        }
    }

    private static void checkRitualAltar(Minecraft client) {
        String name = "ritual_altar";
        var altar = BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> new AssertionError("Missing Ritual Altar block " + id(name)));
        var definition = altar.getStateDefinition();
        if (!(definition.getProperty("scroll_used") instanceof EnumProperty<?> scroll)
                || !(definition.getProperty("accepts_offers") instanceof BooleanProperty offers)) {
            throw new AssertionError("Ritual Altar requires native scroll_used and boolean accepts_offers properties");
        }
        var expectedScrolls = Set.of("none", "ritual_scroll_bat_troop", "ritual_scroll_flying_bat",
                "ritual_scroll_hunter_metamorphosis", "ritual_scroll_paralisis", "ritual_scroll_speed_and_strength",
                "ritual_scroll_sun_resistance", "ritual_scroll_vampire_troop");
        var states = definition.getPossibleStates();
        require(states.size() == 16, name + ": expected 16 states, got " + states.size());
        var seen = new HashSet<String>();
        var spriteId = checkSprite(client, name,
                "48e4956531f2459ed8fb825e1f81e593238fe530536e4bc4181709d925e2cf76");
        var models = client.getModelManager().getBlockStateModelSet();
        var baseline = bakedQuads(client, altar.defaultBlockState());
        for (var state : states) {
            String scrollName = state.getValue(scroll).getSerializedName();
            require(expectedScrolls.contains(scrollName) && seen.add(scrollName + ":" + state.getValue(offers)),
                    state + ": unexpected or duplicate altar state");
            var quads = bakedQuads(client, state);
            require(quads.size() == 20, state + ": expected 20 baked faces, got " + quads.size());
            var particle = models.getParticleMaterial(state).sprite().contents().name();
            require(spriteId.equals(particle), state + ": expected particle sprite " + spriteId + ", got " + particle);
            for (var quad : quads) {
                var sprite = quad.materialInfo().sprite().contents().name();
                require(spriteId.equals(sprite), state + ": wrong face sprite " + sprite);
            }
            require(quads.equals(baseline), state + ": scroll/offer state changed baked quads");
        }
        checkAltarGeometry(altar.defaultBlockState(), baseline);
        checkNeighborCulling(client, states);
    }

    private static void checkNeighborCulling(Minecraft client, List<BlockState> altars) {
        var pot = neighborStates("pot", 1).getFirst();
        var skulls = neighborStates("skull_with_candle", 8);
        var fountains = neighborStates("ritual_fountain", 10);
        if (!(fountains.getFirst().getBlock().getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty level)) {
            throw new AssertionError("Ritual Fountain requires native integer liquid_level");
        }
        for (var state : fountains) {
            require(state.getLightEmission() == 3 * state.getValue(level), state + ": changed pre-fix light emission");
        }
        var groups = List.of(altars, skulls, fountains);
        for (var states : groups) {
            for (var state : states) {
                var world = EmptyBlockGetter.INSTANCE;
                require(Shapes.equal(Shapes.block(), state.getCollisionShape(world, BlockPos.ZERO)),
                        state + ": changed pre-fix full-cube collision shape");
                require(Shapes.equal(Shapes.block(), state.getShape(world, BlockPos.ZERO)),
                        state + ": changed pre-fix full-cube outline shape");
                if (states != altars) {
                    require(state.getLightDampening() == 15, state + ": changed pre-fix light dampening");
                    require(!state.propagatesSkylightDown(), state + ": changed pre-fix skylight propagation flag");
                }
            }
        }

        var renderer = new ModelBlockRenderer(false, true, client.getBlockColors());
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var failures = groups.stream().map(states -> new ArrayList<String>()).toList();
        for (var solid : List.of(Blocks.OAK_LOG.defaultBlockState(), stone)) {
            var baked = bakedQuads(client, solid);
            for (var face : Direction.Plane.HORIZONTAL) {
                var expected = baked.stream().filter(quad -> quad.direction() == face).toList();
                String label = solid + " face=" + face;
                require(expected.size() == 1, label + ": expected one baked face, got " + expected.size());
                require(emittedFace(client, renderer, solid, face, air).equals(expected),
                        label + ": positive control did not emit the baked face next to air");
                require(emittedFace(client, renderer, solid, face, stone).isEmpty(),
                        label + ": negative control emitted a face next to solid stone");
                require(emittedFace(client, renderer, solid, face, pot).equals(expected),
                        label + ": pot control did not emit the baked face");
                // Each source model leaves a gap on every horizontal boundary in every tested state.
                // Vanilla emits or culls the solid's whole face; it does not clip it to the gap.
                for (int i = 0; i < groups.size(); i++) {
                    for (var neighbor : groups.get(i)) {
                        var emitted = emittedFace(client, renderer, solid, face, neighbor);
                        if (!emitted.equals(expected)) {
                            failures.get(i).add(label + " next to " + neighbor
                                    + ": expected the baked face to be emitted, got " + emitted.size() + " emitted quads");
                        }
                    }
                }
            }
        }
        var results = new ArrayList<String>();
        for (int i = 0; i < groups.size(); i++) {
            var states = groups.get(i);
            var mismatches = failures.get(i);
            int total = 8 * states.size();
            results.add(BuiltInRegistries.BLOCK.getKey(states.getFirst().getBlock()) + "="
                    + (total - mismatches.size()) + "/" + total
                    + (mismatches.isEmpty() ? "" : " (" + mismatches.getFirst() + ")"));
        }
        require(failures.stream().allMatch(List::isEmpty), "Neighbor culling FAIL (matched/tested): "
                + String.join("; ", results) + "; air, solid, and pot controls passed");
    }

    private static List<BlockState> neighborStates(String name, int expected) {
        var blockId = id(name);
        var block = BuiltInRegistries.BLOCK.getOptional(blockId)
                .orElseThrow(() -> new AssertionError("Missing audit block " + blockId));
        var states = block.getStateDefinition().getPossibleStates();
        require(states.size() == expected, blockId + ": expected " + expected + " states, got " + states.size());
        return states;
    }

    private static List<BakedQuad> emittedFace(Minecraft client, ModelBlockRenderer renderer, BlockState solid,
                                              Direction face, BlockState neighbor) {
        var pos = BlockPos.ZERO;
        var world = new NeighborRenderView(solid, pos.relative(face), neighbor);
        var model = client.getModelManager().getBlockStateModelSet().get(solid);
        var emitted = new ArrayList<BakedQuad>();
        renderer.tesselateBlock((x, y, z, quad, instance) -> {
            if (quad.direction() == face) emitted.add(quad);
        }, 0, 0, 0, world, pos, solid, model, solid.getSeed(pos));
        return emitted;
    }

    private record NeighborRenderView(BlockState solid, BlockPos neighborPos, BlockState neighbor)
            implements BlockAndTintGetter {
        @Override public BlockState getBlockState(BlockPos pos) {
            if (pos.equals(BlockPos.ZERO)) return solid;
            return pos.equals(neighborPos) ? neighbor : Blocks.AIR.defaultBlockState();
        }

        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public CardinalLighting cardinalLighting() { return CardinalLighting.DEFAULT; }
        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) { return -1; }
        @Override public LevelLightEngine getLightEngine() { return LevelLightEngine.EMPTY; }
        @Override public int getMinY() { return 0; }
        @Override public int getHeight() { return 1; }
    }

    private record AltarUv(int u, int v, int width, int height) {}

    private static void checkAltarGeometry(BlockState state, List<BakedQuad> quads) {
        var remaining = new ArrayList<>(quads);
        // Original RP/models/blocks/bg/ritual_altar.json: X/Z translated by +8;
        // UV origins and signed sizes are source atlas pixels, not generated Java JSON.
        var baseSide = new AltarUv(2, 29, 14, 3);
        var baseEnd = new AltarUv(16, 29, -14, -14);
        checkAltarElement(remaining, state, 1, 0, 1, 15, 3, 15, baseSide, baseSide, baseEnd, baseEnd);
        var narrow = new AltarUv(20, 20, 8, 7);
        var wide = new AltarUv(18, 20, 12, 7);
        checkAltarElement(remaining, state, 4, 3, 2, 12, 10, 14, narrow, wide, null, null);
        checkAltarElement(remaining, state, 2, 3, 4, 14, 10, 12, wide, narrow, null, null);
        var topSide = new AltarUv(0, 0, 16, 6);
        checkAltarElement(remaining, state, 0, 10, 0, 16, 16, 16, topSide, topSide,
                new AltarUv(32, 16, -16, -16), new AltarUv(32, 32, -16, -16));
        require(remaining.isEmpty(), state + ": unexpected baked faces " + remaining.size());
    }

    private static void checkAltarElement(List<BakedQuad> remaining, BlockState state,
                                          int x0, int y0, int z0, int x1, int y1, int z1,
                                          AltarUv northSouth, AltarUv eastWest, AltarUv up, AltarUv down) {
        for (var face : Direction.values()) {
            var uv = switch (face) {
                case NORTH, SOUTH -> northSouth;
                case EAST, WEST -> eastWest;
                case UP -> up;
                case DOWN -> down;
            };
            if (uv == null) continue;
            var corners = new ArrayList<Vector3f>(4);
            for (int i = 0; i < 8; i++) {
                int x = i & 1, y = (i >> 1) & 1, z = (i >> 2) & 1;
                if (along(face, x, y, z) == 1) {
                    corners.add(new Vector3f(x == 0 ? x0 : x1, y == 0 ? y0 : y1, z == 0 ? z0 : z1).div(16));
                }
            }
            var normal = new Vector3f(face.step());
            String label = state + ": " + face + " face at " + corners;
            var quad = remaining.stream().filter(q -> matchesFace(q, corners, normal)).findFirst()
                    .orElseThrow(() -> new AssertionError(label + " missing or incorrectly wound"));
            remaining.remove(quad);
            var axes = expectedAxes(Direction.Axis.Y, face); // Unrotated Java face axes.
            var sprite = quad.materialInfo().sprite();
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                var vertex = quad.position(i);
                int x = vertex.x() * 16 - x0 < EPSILON ? 0 : 1;
                int y = vertex.y() * 16 - y0 < EPSILON ? 0 : 1;
                int z = vertex.z() * 16 - z0 < EPSILON ? 0 : 1;
                float expectedU = (uv.u() + uv.width() * along(axes.u(), x, y, z)) / 32F;
                float expectedV = (uv.v() + uv.height() * along(axes.v(), x, y, z)) / 32F;
                long packed = quad.packedUV(i);
                float u = (UVPair.unpackU(packed) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
                float v = (UVPair.unpackV(packed) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
                require(Math.abs(u - expectedU) < EPSILON && Math.abs(v - expectedV) < EPSILON,
                        label + " vertex=" + vertex + ": expected sprite UV " + expectedU + "," + expectedV
                                + ", got " + u + "," + v);
            }
        }
    }

    private static void checkSkullGeometry(BlockState state, Direction facing, List<BakedQuad> quads) {
        require(quads.size() == 16, state + ": expected 16 baked faces, got " + quads.size());
        // BP cardinal transforms translated to Java block axes. Rotate after the local X tilt.
        float turn = (float) Math.toRadians(switch (facing) {
            case SOUTH -> 0;
            case EAST -> 90;
            case NORTH -> 180;
            case WEST -> 270;
            default -> throw new AssertionError("Unexpected Skull with Candle facing " + facing);
        });
        var remaining = new ArrayList<>(quads);
        // Bedrock bounds translated by +8 in X/Z; no live model JSON is used as the oracle.
        checkSkullElement(remaining, state, turn, true, 6, 0.95F, 4, 13, 6.95F, 11, Direction.values());
        checkSkullElement(remaining, state, turn, true, 7, -0.05F, 4, 12, 0.95F, 6,
                Direction.NORTH, Direction.EAST, Direction.WEST);
        checkSkullElement(remaining, state, turn, false, 8, 6.15F, 7, 10, 11.15F, 9,
                Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP);
        checkSkullElement(remaining, state, turn, false, 9, 11.15F, 7.5F, 9, 12.15F, 8.5F, Direction.EAST);
        checkSkullElement(remaining, state, turn, false, 8.5F, 11.15F, 8, 9.5F, 12.15F, 8, Direction.SOUTH);
        require(remaining.isEmpty(), state + ": unexpected baked faces " + remaining.size());
    }

    private static void checkSkullElement(List<BakedQuad> remaining, BlockState state, float turn, boolean tilted,
                                          float x0, float y0, float z0, float x1, float y1, float z1, Direction... faces) {
        var center = new Vector3f(8, 0, 8);
        var pivot = new Vector3f(9.5F, 2.2F, 6.25F);
        float tilt = (float) Math.toRadians(-10.5);
        for (var face : faces) {
            var expected = new ArrayList<Vector3f>(4);
            for (int i = 0; i < 8; i++) {
                int x = i & 1, y = (i >> 1) & 1, z = (i >> 2) & 1;
                if (along(face, x, y, z) != 1) continue;
                var point = new Vector3f(x == 0 ? x0 : x1, y == 0 ? y0 : y1, z == 0 ? z0 : z1);
                if (tilted) point.sub(pivot).rotateX(tilt).add(pivot);
                expected.add(point.sub(center).rotateY(turn).add(center).div(16));
            }
            var normal = new Vector3f(face.step());
            if (tilted) normal.rotateX(tilt);
            normal.rotateY(turn);
            require(remaining.removeIf(quad -> matchesFace(quad, expected, normal)),
                    state + ": missing face " + face + " with vertices " + expected);
        }
    }

    static boolean matchesFace(BakedQuad quad, List<Vector3f> expected, Vector3f normal) {
        if (normal.dot(quad.direction().step()) < 0.98F) return false;
        int used = 0;
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            int corner = 0;
            while (corner < expected.size() && expected.get(corner).distanceSquared(quad.position(i)) >= EPSILON * EPSILON) {
                corner++;
            }
            if (corner == expected.size() || (used & (1 << corner)) != 0) return false;
            used |= 1 << corner;
        }
        // A correctly wound quad must have area, including each single-faced wick plane.
        var edge = new Vector3f(quad.position1()).sub(quad.position0());
        return edge.cross(new Vector3f(quad.position2()).sub(quad.position0())).dot(normal) > 0;
    }

    static List<BakedQuad> bakedQuads(Minecraft client, BlockState state) {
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
        return quads;
    }

    private static void checkState(Minecraft client, BlockState state, Function<Direction, Identifier> spriteForFace) {
        var quads = bakedQuads(client, state);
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
