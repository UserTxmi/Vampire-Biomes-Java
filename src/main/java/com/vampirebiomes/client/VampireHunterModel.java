package com.vampirebiomes.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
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

    VampireHunterModel(ResourceManager resources) {
        super(bake(resources), RenderTypes::entityCutoutCull);
    }

    private static ModelPart bake(ResourceManager resources) {
        try (var reader = resources.getResourceOrThrow(GEOMETRY).openAsReader()) {
            var model = JsonParser.parseReader(reader).getAsJsonObject();
            var texture = model.getAsJsonArray("texture_size");
            float width = texture.get(0).getAsFloat(), height = texture.get(1).getAsFloat();
            var transforms = new HashMap<String, Matrix4d>();
            var cubes = new ArrayList<ModelPart.Cube>();
            // Bake the rest pose once, including the parent transforms. No animation is attached.
            for (var entry : model.getAsJsonArray("bones")) {
                var bone = entry.getAsJsonObject();
                var parent = bone.get("parent");
                var transform = parent.isJsonNull() ? new Matrix4d()
                        : new Matrix4d(transforms.get(parent.getAsString()));
                transform.translate(vector(bone.getAsJsonArray("pivot")));
                rotate(transform, bone.getAsJsonArray("rotation"));
                transforms.put(bone.get("name").getAsString(), transform);
                for (var cube : bone.getAsJsonArray("cubes")) {
                    cubes.add(bakeCube(cube.getAsJsonObject(), transform, width, height));
                }
            }
            return new ModelPart(cubes, Map.of());
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not bake Vampire Hunter geometry " + GEOMETRY, exception);
        }
    }

    private static ModelPart.Cube bakeCube(JsonObject source, Matrix4d bone, float width, float height) {
        var pivot = vector(source.getAsJsonArray("pivot"));
        var transform = new Matrix4d(bone).translate(pivot);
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
            // Minecraft models use Y-down with the feet at model Y=24; Vertex applies the 1/16 scale.
            corners[corner] = new Vector3d(point.x, 24 - point.y, point.z);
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
