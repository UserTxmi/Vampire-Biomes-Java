package com.vampirebiomes.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector3f;

final class VampireHunterModel extends EntityModel<VampireHunterRenderer.State> {
    private static final Identifier GEOMETRY = Identifier.fromNamespaceAndPath(
            "bg_vampirebiome", "models/entity/vampire_hunter.json");
    private static final Map<Direction, int[]> FACE_CORNERS = Map.of(
            Direction.NORTH, new int[]{3, 2, 0, 1}, Direction.SOUTH, new int[]{6, 7, 5, 4},
            Direction.WEST, new int[]{2, 6, 4, 0}, Direction.EAST, new int[]{7, 3, 1, 5},
            Direction.UP, new int[]{2, 3, 7, 6}, Direction.DOWN, new int[]{4, 5, 1, 0});

    private final HunterLocomotion locomotion;
    private final java.util.function.Function<String, ModelPart> bones;

    VampireHunterModel(ResourceManager resources) {
        this(bake(resources), HunterLocomotion.load(resources));
    }

    private VampireHunterModel(ModelPart root, HunterLocomotion locomotion) {
        super(root, RenderTypes::entityCutoutCull);
        this.locomotion = locomotion;
        bones = root.createPartLookup();
    }

    @Override
    public void setupAnim(VampireHunterRenderer.State state) {
        super.setupAnim(state);
        locomotion.apply(bones, state);
    }

    private static ModelPart bake(ResourceManager resources) {
        try (var reader = resources.getResourceOrThrow(GEOMETRY).openAsReader()) {
            var model = JsonParser.parseReader(reader).getAsJsonObject();
            var texture = model.getAsJsonArray("texture_size");
            float width = texture.get(0).getAsFloat(), height = texture.get(1).getAsFloat();
            var children = new LinkedHashMap<String, Map<String, ModelPart>>();
            var roots = new LinkedHashMap<String, ModelPart>();
            for (var entry : model.getAsJsonArray("bones")) {
                var bone = entry.getAsJsonObject();
                String name = bone.get("name").getAsString();
                var parent = bone.get("parent");
                var cubes = new ArrayList<ModelPart.Cube>();
                for (var cube : bone.getAsJsonArray("cubes")) {
                    cubes.add(bakeCube(cube.getAsJsonObject(), width, height));
                }
                var descendants = new LinkedHashMap<String, ModelPart>();
                children.put(name, descendants);
                var part = new ModelPart(cubes, descendants);
                var pivot = vector(bone.getAsJsonArray("pivot"));
                var rotation = vector(bone.getAsJsonArray("rotation"));
                var pose = PartPose.offsetAndRotation((float) pivot.x, (float) -pivot.y, (float) pivot.z,
                        radians(-rotation.x), radians(rotation.y), radians(-rotation.z));
                part.setInitialPose(pose);
                part.loadPose(pose);
                (parent.isJsonNull() ? roots : children.get(parent.getAsString())).put(name, part);
            }
            var root = new ModelPart(java.util.List.of(), roots);
            var pose = PartPose.offset(0, 24, 0);
            root.setInitialPose(pose);
            root.loadPose(pose);
            return root;
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not bake Vampire Hunter geometry " + GEOMETRY, exception);
        }
    }

    static float radians(double degrees) {
        return (float) Math.toRadians(degrees);
    }

    private static ModelPart.Cube bakeCube(JsonObject source, float width, float height) {
        var pivot = vector(source.getAsJsonArray("pivot"));
        var transform = new Matrix4d().translate(pivot);
        rotate(transform, source.getAsJsonArray("rotation"));
        transform.translate(pivot.negate());
        var origin = vector(source.getAsJsonArray("origin"));
        var size = vector(source.getAsJsonArray("size"));
        double inflate = source.get("inflate").getAsDouble();
        var corners = new Vector3d[8];
        for (int corner = 0; corner < corners.length; corner++) {
            var point = new Vector3d(origin);
            for (int axis = 0; axis < 3; axis++) {
                double delta = (corner & (1 << axis)) == 0 ? -inflate : size.get(axis) + inflate;
                point.setComponent(axis, point.get(axis) + delta);
            }
            transform.transformPosition(point);
            // Minecraft models use Y-down; the model root places the feet at Y=24. Vertex applies the 1/16 scale.
            corners[corner] = new Vector3d(point.x, -point.y, point.z);
        }

        var faces = source.getAsJsonObject("faces");
        var directions = EnumSet.noneOf(Direction.class);
        for (var name : faces.keySet()) {
            directions.add(Direction.valueOf(name.toUpperCase(java.util.Locale.ROOT)));
        }
        // The public Cube API allocates one polygon slot per declared face. Replace the
        // default box UVs with explicit quads, including faces on zero-thickness planes.
        var cube = new ModelPart.Cube(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, width, height, directions);
        int index = 0;
        for (var face : directions) {
            var uv = faces.getAsJsonArray(face.getSerializedName());
            var indices = FACE_CORNERS.get(face);
            var vertices = new ModelPart.Vertex[4];
            for (int i = 0; i < vertices.length; i++) {
                var point = corners[indices[i]];
                float u = uv.get(i == 0 || i == 3 ? 0 : 2).getAsFloat() / width;
                float v = uv.get(i < 2 ? 1 : 3).getAsFloat() / height;
                vertices[i] = new ModelPart.Vertex((float) point.x, (float) point.y, (float) point.z, u, v);
            }
            var normal = transform.transformDirection(new Vector3d(face.getStepX(), face.getStepY(), face.getStepZ()));
            cube.polygons[index++] = new ModelPart.Polygon(vertices,
                    new Vector3f((float) normal.x, (float) -normal.y, (float) normal.z));
        }
        return cube;
    }

    private static Vector3d vector(JsonArray values) {
        return new Vector3d(values.get(0).getAsDouble(), values.get(1).getAsDouble(), values.get(2).getAsDouble());
    }

    private static void rotate(Matrix4d transform, JsonArray angles) {
        var rotation = vector(angles);
        transform.rotateZYX(Math.toRadians(rotation.z), Math.toRadians(rotation.y), Math.toRadians(rotation.x));
    }
}
