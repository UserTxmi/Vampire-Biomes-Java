package com.vampirebiomes.gameplay.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.Model;
import net.minecraft.server.packs.resources.Resource;
import org.joml.Matrix4d;

final class HunterMeshCheck {
    private static final double EPSILON = 0.00001;
    // Corners as seen from outside, in source Y-up coordinates: top-left, top-right, bottom-right, bottom-left.
    private static final Map<String, int[]> CORNERS = Map.of(
            "north", new int[]{3, 2, 0, 1}, "south", new int[]{6, 7, 5, 4},
            "west", new int[]{2, 6, 4, 0}, "east", new int[]{7, 3, 1, 5},
            "up", new int[]{2, 3, 7, 6}, "down", new int[]{4, 5, 1, 0});

    private HunterMeshCheck() {}

    record Pose(double y, double z, double pitch, double yaw, double roll, double scaleX, double scaleY) {}

    static void assertMesh(Model<?> model, Resource fixture) {
        model.root().resetPose();
        assertMesh(model, fixture, Map.of(), null, false, "rest mesh");
    }

    static void assertAnimatedMesh(Model<?> model, Resource fixture, Map<String, Pose> poses, String sample) {
        assertMesh(model, fixture, poses, java.util.Set.of("right_hood", "rightLeg"), false, sample);
    }

    static void assertJumpLeg(Model<?> model, Resource fixture, Map<String, Pose> poses, String sample) {
        assertMesh(model, fixture, poses, java.util.Set.of("rightLeg"), false, sample);
    }

    static void assertJumpLegAbsent(Model<?> model, Resource fixture, Map<String, Pose> poses, String sample) {
        assertMesh(model, fixture, poses, java.util.Set.of("rightLeg"), true, sample);
    }

    private static void assertMesh(Model<?> model, Resource fixture, Map<String, Pose> poses,
                                   java.util.Set<String> sampledBones, boolean absent, String sample) {
        boolean rest = sampledBones == null;
        var expected = new ArrayList<List<Vertex>>();
        try (var reader = fixture.openAsReader()) {
            var source = JsonParser.parseReader(reader).getAsJsonObject();
            var size = source.getAsJsonArray("texture_size");
            double width = number(size, 0), height = number(size, 1);
            var parents = new HashMap<String, Matrix4d>();
            for (var entry : source.getAsJsonArray("bones")) {
                var bone = entry.getAsJsonObject();
                var parent = bone.get("parent");
                var transform = parent.isJsonNull() ? new Matrix4d() : new Matrix4d(parents.get(parent.getAsString()));
                var pivot = bone.getAsJsonArray("pivot");
                transform.translate(number(pivot, 0), number(pivot, 1), number(pivot, 2));
                var name = bone.get("name").getAsString();
                var rotation = bone.getAsJsonArray("rotation");
                var pose = poses.get(name);
                if (pose == null) {
                    rotate(transform, rotation);
                } else {
                    transform.translate(0, pose.y(), pose.z());
                    transform.rotateZYX(Math.toRadians(number(rotation, 2) + pose.roll()),
                            Math.toRadians(number(rotation, 1) + pose.yaw()),
                            Math.toRadians(number(rotation, 0) + pose.pitch()));
                    transform.scale(pose.scaleX(), pose.scaleY(), 1);
                }
                parents.put(name, transform);
                // Sample distinct branch poses and interpolated leg motion, not a second rest-mesh assertion.
                if (!rest && !sampledBones.contains(name)) continue;
                for (var value : bone.getAsJsonArray("cubes")) {
                    var cube = value.getAsJsonObject();
                    var cubeTransform = new Matrix4d(transform);
                    var center = cube.getAsJsonArray("pivot");
                    double x = number(center, 0), y = number(center, 1), z = number(center, 2);
                    cubeTransform.translate(x, y, z);
                    rotate(cubeTransform, cube.getAsJsonArray("rotation"));
                    cubeTransform.translate(-x, -y, -z);
                    var origin = cube.getAsJsonArray("origin");
                    var extent = cube.getAsJsonArray("size");
                    double inflate = cube.get("inflate").getAsDouble();
                    for (var face : cube.getAsJsonObject("faces").entrySet()) {
                        var quad = new ArrayList<Vertex>(4);
                        var uv = face.getValue().getAsJsonArray();
                        var corners = CORNERS.get(face.getKey());
                        for (int i = 0; i < 4; i++) {
                            int corner = corners[i];
                            var position = cubeTransform.transformPosition(new org.joml.Vector3d(
                                    coordinate(origin, extent, inflate, corner, 0),
                                    coordinate(origin, extent, inflate, corner, 1),
                                    coordinate(origin, extent, inflate, corner, 2)));
                            quad.add(new Vertex(position.x / 16, (24 - position.y) / 16, position.z / 16,
                                    number(uv, i == 0 || i == 3 ? 0 : 2) / width,
                                    number(uv, i < 2 ? 1 : 3) / height));
                        }
                        expected.add(quad);
                    }
                }
            }
        } catch (IOException exception) {
            throw new AssertionError("Hunter client smoke: cannot read geometry fixture", exception);
        }

        var capture = new Capture();
        model.renderToBuffer(new PoseStack(), capture, 0, 0, -1);
        if ((rest && expected.size() != 320) || capture.vertices.size() != 320 * 4) {
            throw new AssertionError("Hunter client smoke: " + sample + " expected 320 quads, got "
                    + capture.vertices.size() + " vertices");
        }
        for (int start = 0; start < capture.vertices.size(); start += 4) {
            var actual = capture.vertices.subList(start, start + 4);
            int matched = -1;
            for (int i = 0; i < expected.size(); i++) {
                if (matches(actual, expected.get(i))) {
                    matched = i;
                    break;
                }
            }
            if (matched >= 0) expected.remove(matched);
            else if (rest) throw new AssertionError("Hunter client smoke: unexpected baked quad " + actual);
        }
        if (absent ? expected.isEmpty() : !expected.isEmpty()) {
            throw new AssertionError("Hunter client smoke: " + sample
                    + (absent ? " repeated the mid-jump pose" : " missing expected quads: " + expected.size()));
        }
    }

    private static double coordinate(JsonArray origin, JsonArray extent, double inflate, int corner, int axis) {
        return number(origin, axis) + ((corner & (1 << axis)) == 0 ? -inflate : number(extent, axis) + inflate);
    }

    private static double number(JsonArray values, int index) {
        return values.get(index).getAsDouble();
    }

    private static void rotate(Matrix4d transform, JsonArray rotation) {
        transform.rotateZYX(Math.toRadians(number(rotation, 2)), Math.toRadians(number(rotation, 1)),
                Math.toRadians(number(rotation, 0)));
    }

    private static boolean matches(List<Vertex> actual, List<Vertex> expected) {
        // Match vertices and attached UVs as a multiset, independent of quad winding and starting corner.
        var remaining = new ArrayList<>(expected);
        for (var vertex : actual) {
            int match = -1;
            for (int i = 0; i < remaining.size(); i++) {
                if (vertex.near(remaining.get(i))) { match = i; break; }
            }
            if (match == -1) return false;
            remaining.remove(match);
        }
        return remaining.isEmpty();
    }

    private record Vertex(double x, double y, double z, double u, double v) {
        boolean near(Vertex other) {
            return Math.abs(x - other.x) < EPSILON && Math.abs(y - other.y) < EPSILON
                    && Math.abs(z - other.z) < EPSILON && Math.abs(u - other.u) < EPSILON
                    && Math.abs(v - other.v) < EPSILON;
        }
    }

    private static final class Capture implements VertexConsumer {
        private final List<Vertex> vertices = new ArrayList<>();
        private float x;
        private float y;
        private float z;

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }
        @Override public VertexConsumer setUv(float u, float v) { vertices.add(new Vertex(x, y, z, u, v)); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setColor(int argb) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setUv3(float u, float v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }
}
