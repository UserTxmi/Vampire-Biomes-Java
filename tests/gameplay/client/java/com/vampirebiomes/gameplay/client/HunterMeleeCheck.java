package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;

final class HunterMeleeCheck {
    // Original attack tracks interpolated at 0.30 seconds, past the 0.25-second source transition.
    private static final Map<String, HunterMeshCheck.Pose> ATTACK = Map.of(
            "upper_body", pose(-0.5, 18.747329952, -21.240272957, -7.045074327),
            "right_hood", pose(0, -37.760730865, -11.823718606, -12.760743413),
            "rightLeg", pose(0, 0, -0.22, 2.49));
    private final int[] entry = {-1, -1, -1};
    private final int[] exit = {-1, -1, -1};
    private final boolean[] sampled = new boolean[3];
    private final boolean[] recoveredPose = new boolean[3];
    private CompletableFuture<Void> requested;
    private int round = 1;
    private int ticks;

    @SuppressWarnings("unchecked")
    boolean tick(Minecraft client, LivingEntityRenderer<?, ?, ?> renderer, VampireHunter[] hunters, Resource fixture) {
        var living = (LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?>) renderer;
        if (++ticks > 200) throw new AssertionError("Hunter client smoke: melee fixture timed out in round " + round);
        if (requested == null) {
            for (var hunter : hunters) setup(living, hunter);
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            var ids = java.util.Arrays.stream(hunters).mapToInt(VampireHunter::getId).toArray();
            requested = server.submit(() -> {
                var level = server.getPlayerList().getPlayer(playerId).level();
                for (int id : ids) {
                    if (!(level.getEntity(id) instanceof VampireHunter hunter)
                            || !hunter.swing(InteractionHand.MAIN_HAND, new SwingAnimation(SwingAnimationType.WHACK, 20), false)) {
                        throw new AssertionError("Hunter client smoke: could not start server swing for " + id);
                    }
                }
            });
            return false;
        }
        if (requested.isCompletedExceptionally()) requested.join();
        boolean recovered = true;
        for (int variant : new int[]{1, 0, 2}) {
            var hunter = hunters[variant];
            var state = setup(living, hunter);
            int age = hunter.tickCount;
            String motion = " [age=" + age + ", " + HunterClientSmoke.describeGround(hunter)
                    + ", walkSpeed=" + hunter.walkAnimation.speed() + ", sampledWalkSpeed=" + state.walkAnimationSpeed + "]";
            if (entry[variant] < 0 && hunter.isSwinging()) entry[variant] = age;
            if (entry[variant] >= 0 && age == entry[variant] + 6) {
                if (!hunter.isSwinging()) throw new AssertionError("Hunter client smoke: swing ended before melee sample");
                HunterMeshCheck.assertAnimatedMesh(living.getModel(), fixture, variant == 1 ? ATTACK : idle(variant, age),
                        "melee variant=" + variant + " round=" + round + " elapsed=0.30s" + motion);
                sampled[variant] = true;
            }
            if (entry[variant] >= 0 && !hunter.isSwinging() && exit[variant] < 0) {
                if (!sampled[variant]) throw new AssertionError("Hunter client smoke: missed melee sample for variant " + variant);
                exit[variant] = age;
            }
            if (exit[variant] >= 0 && age == exit[variant] + 6) {
                HunterMeshCheck.assertAnimatedMesh(living.getModel(), fixture, idle(variant, age),
                        "melee recovery variant=" + variant + " round=" + round + motion);
                recoveredPose[variant] = true;
            }
            recovered &= recoveredPose[variant];
        }
        if (!recovered) return false;
        if (round == 2) return true;
        round++;
        requested = null;
        java.util.Arrays.fill(entry, -1);
        java.util.Arrays.fill(exit, -1);
        java.util.Arrays.fill(sampled, false);
        java.util.Arrays.fill(recoveredPose, false);
        return false;
    }

    private static LivingEntityRenderState setup(LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?> renderer,
                                                 VampireHunter hunter) {
        float speed = hunter.walkAnimation.speed();
        try {
            hunter.walkAnimation.setSpeed(0F);
            hunter.walkAnimation.update(0F, 1F, 0F);
            var state = renderer.createRenderState(hunter, 0F);
            renderer.getModel().setupAnim(state);
            return state;
        } finally {
            hunter.walkAnimation.setSpeed(speed);
        }
    }

    private static Map<String, HunterMeshCheck.Pose> idle(int variant, int tick) {
        double phase = ((tick / 20.0) % 122.1667) * 160;
        var hood = variant == 1 ? pose(0, 13.08451, 2.15723, 4.4577734615 + sin(phase - 90))
                : pose(0, -33.6467 + sin(phase - 90), -11.9327, -12.89496);
        return Map.of("upper_body", pose(-0.5 + 0.4 * sin(phase), 5, 0, 0), "right_hood", hood,
                "rightLeg", pose(0, 0, -0.22, 2.49 + 0.5 * sin(phase + 180)));
    }

    private static double sin(double degrees) {
        return Math.sin(Math.toRadians(degrees));
    }

    private static HunterMeshCheck.Pose pose(double y, double pitch, double yaw, double roll) {
        return new HunterMeshCheck.Pose(y, 0, pitch, yaw, roll, 1, 1);
    }
}
