package com.vampirebiomes.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

final class HunterLocomotion {
    private static final Identifier RESOURCE = Identifier.fromNamespaceAndPath(
            "bg_vampirebiome", "animations/entity/vampire_hunter_locomotion.json");
    private static final Identifier JUMP_RESOURCE = Identifier.fromNamespaceAndPath(
            "bg_vampirebiome", "animations/entity/vampire_hunter_jump.json");
    private static final Identifier ACTION_RESOURCE = Identifier.fromNamespaceAndPath(
            "bg_vampirebiome", "animations/entity/vampire_hunter_actions.json");
    private static final String NUMBER = "\\d+(?:\\.\\d+)?";
    // The supported source clips use this sinusoid form. Do not execute arbitrary Molang.
    private static final Pattern SINE = Pattern.compile("(-?" + NUMBER
            + ")\\+math\\.sin\\(query\\.anim_time((?:\\*-?" + NUMBER + ")+)([+-]" + NUMBER + ")?\\)\\*(-?" + NUMBER + ")");
    private final Map<String, Clip> clips;
    private final Clip jump;
    private final double enterBlend;
    private final double exitBlend;

    private final Clip melee;
    private final double meleeEnterBlend;
    private final double meleeWalkEnterBlend;
    private final double meleeExitBlend;
    private final Clip reload;
    private final Clip shooting;
    private final double shootingExitBlend;

    private HunterLocomotion(Map<String, Clip> clips, Clip jump, double enterBlend, double exitBlend,
                             Clip melee, double meleeEnterBlend, double meleeWalkEnterBlend, double meleeExitBlend,
                             Clip reload, Clip shooting, double shootingExitBlend) {
        this.clips = clips;
        this.jump = jump;
        this.enterBlend = enterBlend;
        this.exitBlend = exitBlend;
        this.melee = melee;
        this.meleeEnterBlend = meleeEnterBlend;
        this.meleeWalkEnterBlend = meleeWalkEnterBlend;
        this.meleeExitBlend = meleeExitBlend;
        this.reload = reload;
        this.shooting = shooting;
        this.shootingExitBlend = shootingExitBlend;
    }

    static HunterLocomotion load(ResourceManager resources) {
        var source = read(resources, RESOURCE).getAsJsonObject("clips");
        var clips = new HashMap<String, Clip>();
        for (var name : List.of("idle", "walk", "idle2", "walk2")) {
            clips.put(name, clip(source.getAsJsonObject(name)));
        }
        var jumpData = read(resources, JUMP_RESOURCE);
        var jump = clip(jumpData.getAsJsonObject("clip"));
        var controller = jumpData.getAsJsonObject("controller");
        var entry = controller.getAsJsonObject("entry_states").getAsJsonObject("variant_default");
        var exit = controller.getAsJsonObject("jump_state");
        var actions = read(resources, ACTION_RESOURCE);
        var actionClips = actions.getAsJsonObject("clips");
        var melee = clip(actionClips.getAsJsonObject("attack"));
        var reload = clip(actionClips.getAsJsonObject("reloading"));
        var meleeController = actions.getAsJsonObject("controller");
        var meleeEntries = meleeController.getAsJsonObject("entry_states");
        var actionStates = meleeController.getAsJsonObject("action_states");
        return new HunterLocomotion(Map.copyOf(clips), jump, entry.get("blend_transition").getAsDouble(),
                exit.get("blend_transition").getAsDouble(), melee,
                meleeEntries.getAsJsonObject("variant_alt").get("blend_transition").getAsDouble(),
                meleeEntries.getAsJsonObject("walk_alt").get("blend_transition").getAsDouble(),
                actionStates.getAsJsonObject("attack").get("blend_transition").getAsDouble(), reload,
                clip(actionClips.getAsJsonObject("shooting")),
                actionStates.getAsJsonObject("shooting").get("blend_transition").getAsDouble());
    }

    private static JsonObject read(ResourceManager resources, Identifier id) {
        try (var reader = resources.getResourceOrThrow(id).openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not load Vampire Hunter animation " + id, exception);
        }
    }

    private static Clip clip(JsonObject source) {
        var bones = new HashMap<String, BoneTrack>();
        for (var entry : source.getAsJsonObject("bones").entrySet()) {
            var bone = entry.getValue().getAsJsonObject();
            bones.put(entry.getKey(), new BoneTrack(track(bone, "position", 0),
                    track(bone, "rotation", 0), track(bone, "scale", 1)));
        }
        return new Clip(source.get("duration_seconds").getAsDouble(), source.get("loop").getAsBoolean(),
                Map.copyOf(bones));
    }

    void apply(Function<String, ModelPart> bones, VampireHunterRenderer.State state) {
        boolean alternate = state.variant == 1;
        // The source normally gates alternate walk on ground contact; recovery from attack checks speed alone.
        boolean alternateWalk = (state.grounded || state.walkAfterMelee) && state.walkAnimationSpeed >= 0.05F;
        double walkWeight = alternate ? (alternateWalk ? 1 : 0)
                : Math.clamp(state.walkAnimationSpeed / 0.2F, 0, 1);
        double seconds = state.ageInTicks / 20.0;
        double jumpSeconds = state.jumpTicks / 20.0;
        double jumpWeight = 0;
        double locomotionWeight = 1;
        if (!alternate && jumpSeconds >= 0) {
            double airborneWeight = progress(jumpSeconds, enterBlend);
            // A play-once Bedrock clip stops contributing at its end; the controller still waits for landing.
            boolean playing = jumpSeconds < jump.duration;
            if (state.grounded) {
                double landingWeight = 1 - progress(state.landingTicks / 20.0, exitBlend);
                jumpWeight = playing ? airborneWeight * landingWeight : 0;
                locomotionWeight = 1 - airborneWeight * landingWeight;
            } else {
                jumpWeight = playing ? airborneWeight : 0;
                locomotionWeight = 1 - airborneWeight;
            }
        }
        double reloadSeconds = state.reloadTicks / 20.0;
        double reloadWeight = 0;
        double shootingSeconds = state.shootingTicks / 20.0;
        double shootingWeight = 0;
        if (!alternate && shootingSeconds >= 0 && shootingSeconds < shooting.duration + shootingExitBlend) {
            if (shootingSeconds < shooting.duration) {
                shootingWeight = progress(shootingSeconds, state.shootingFromJump ? exitBlend : enterBlend);
                double outgoingJump = state.shootingFromJump ? 1 - shootingWeight : 0;
                jumpWeight *= outgoingJump;
                locomotionWeight = 1 - (1 - locomotionWeight) * outgoingJump;
            } else {
                double recovery = progress(shootingSeconds - shooting.duration, shootingExitBlend);
                jumpWeight *= recovery;
                locomotionWeight = 1 - (1 - locomotionWeight) * recovery;
            }
        } else if (!alternate && reloadSeconds >= 0) {
            // Reload layers over normal idle/walk rather than replacing those clips.
            double transition = progress(reloadSeconds, state.reloadFromJump ? exitBlend : enterBlend);
            double outgoingJump = state.reloadFromJump ? 1 - transition : 0;
            jumpWeight *= outgoingJump;
            locomotionWeight = 1 - (1 - locomotionWeight) * outgoingJump;
            if (reloadSeconds < reload.duration) reloadWeight = transition;
        }
        double meleeSeconds = state.meleeTicks / 20.0;
        double meleeWeight = 0;
        if (alternate && meleeSeconds >= 0) {
            double transition = progress(meleeSeconds, state.meleeFromWalk ? meleeWalkEnterBlend : meleeEnterBlend);
            if (state.attacking) walkWeight = state.meleeFromWalk ? 1 : 0;
            if (!state.attacking) {
                transition *= 1 - progress(state.meleeRecoveryTicks / 20.0, meleeExitBlend);
            }
            locomotionWeight = 1 - transition;
            if (meleeSeconds < melee.duration) meleeWeight = transition;
        }
        if (locomotionWeight > 0) {
            if (walkWeight < 1) applyClip(bones, clips.get(alternate ? "idle2" : "idle"), seconds,
                    (1 - walkWeight) * locomotionWeight);
            if (walkWeight > 0) applyClip(bones, clips.get(alternate ? "walk2" : "walk"), seconds,
                    walkWeight * locomotionWeight);
        }
        if (jumpWeight > 0) applyClip(bones, jump, jumpSeconds, jumpWeight);
        if (meleeWeight > 0) applyClip(bones, melee, meleeSeconds, meleeWeight);
        if (reloadWeight > 0) applyClip(bones, reload, reloadSeconds, reloadWeight);
        if (shootingWeight > 0) applyClip(bones, shooting, shootingSeconds, shootingWeight);
    }

    private static double progress(double elapsed, double duration) {
        return duration > 0 ? Math.clamp(elapsed / duration, 0, 1) : 1;
    }

    private static void applyClip(Function<String, ModelPart> bones, Clip clip, double seconds, double weight) {
        double time = clip.loop ? seconds % clip.duration : Math.min(seconds, clip.duration);
        clip.bones.forEach((name, track) -> {
            // Source tracks for other rigs do not bind to a differently spelled bone in this geometry.
            var bone = bones.apply(name);
            if (bone == null) return;
            var position = track.position.sample(time);
            var rotation = track.rotation.sample(time);
            var scale = track.scale.sample(time);
            bone.x += (float) (position.x * weight);
            bone.y -= (float) (position.y * weight);
            bone.z += (float) (position.z * weight);
            bone.xRot += VampireHunterModel.radians(-rotation.x * weight);
            bone.yRot += VampireHunterModel.radians(rotation.y * weight);
            bone.zRot += VampireHunterModel.radians(-rotation.z * weight);
            bone.xScale += (float) ((scale.x - 1) * weight);
            bone.yScale += (float) ((scale.y - 1) * weight);
            bone.zScale += (float) ((scale.z - 1) * weight);
        });
    }

    private static Track track(JsonObject bone, String channel, double fallback) {
        var definition = bone.getAsJsonObject(channel);
        if (definition == null) {
            var value = new Vector(fallback, fallback, fallback);
            return time -> value;
        }
        if (definition.has("vector")) return vector(definition.getAsJsonArray("vector"));
        if (!definition.get("interpolation").getAsString().equals("linear")) {
            throw new IllegalArgumentException("Unsupported Hunter interpolation for " + channel);
        }
        var frames = definition.getAsJsonArray("keyframes").asList().stream().map(JsonElement::getAsJsonObject)
                .map(frame -> new Keyframe(frame.get("time_seconds").getAsDouble(), vector(frame.getAsJsonArray("vector"))))
                .toList();
        return time -> {
            var left = frames.getFirst();
            if (time <= left.time) return left.track.sample(time);
            for (int index = 1; index < frames.size(); index++) {
                var right = frames.get(index);
                if (time <= right.time) {
                    double weight = (time - left.time) / (right.time - left.time);
                    return left.track.sample(time).lerp(right.track.sample(time), weight);
                }
                left = right;
            }
            return left.track.sample(time);
        };
    }

    private static Track vector(JsonArray vector) {
        var x = component(vector.get(0));
        var y = component(vector.get(1));
        var z = component(vector.get(2));
        return time -> new Vector(x.applyAsDouble(time), y.applyAsDouble(time), z.applyAsDouble(time));
    }

    private static DoubleUnaryOperator component(JsonElement element) {
        if (element.getAsJsonPrimitive().isNumber()) {
            double value = element.getAsDouble();
            return time -> value;
        }
        String expression = element.getAsString();
        var match = SINE.matcher(expression);
        if (!match.matches()) throw new IllegalArgumentException("Unsupported Hunter expression: " + expression);
        double base = Double.parseDouble(match.group(1));
        double rate = 1;
        for (var factor : match.group(2).substring(1).split("\\*")) rate *= Double.parseDouble(factor);
        double frequency = rate;
        double phase = match.group(3) == null ? 0 : Double.parseDouble(match.group(3));
        double amplitude = Double.parseDouble(match.group(4));
        return time -> base + Math.sin(Math.toRadians(time * frequency + phase)) * amplitude;
    }

    private interface Track {
        Vector sample(double time);
    }

    private record Clip(double duration, boolean loop, Map<String, BoneTrack> bones) {}
    private record BoneTrack(Track position, Track rotation, Track scale) {}
    private record Keyframe(double time, Track track) {}
    private record Vector(double x, double y, double z) {
        Vector lerp(Vector other, double weight) {
            return new Vector(x + (other.x - x) * weight, y + (other.y - y) * weight, z + (other.z - z) * weight);
        }
    }
}
