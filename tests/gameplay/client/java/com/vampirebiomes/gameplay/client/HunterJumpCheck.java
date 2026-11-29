package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.Map;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.server.packs.resources.Resource;

final class HunterJumpCheck {
    // Independently interpolated from the source's 0.2917 and 0.3333 s keys, after either blend interval.
    private static final Map<String, HunterMeshCheck.Pose> JUMP_AT_030 = Map.of(
            "root", pose(4.261602716, 0, 0, 0, 0),
            "rightLeg", pose(0, -0.955391490, 35.207763365, -0.22, 2.463376154));

    private HunterJumpCheck() {}

    @SuppressWarnings("unchecked")
    static void check(LivingEntityRenderer<?, ?, ?> renderer, VampireHunter[] hunters, Resource fixture) {
        var living = (LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?>) renderer;
        for (int variant : new int[]{0, 2, 1}) {
            var hunter = hunters[variant];
            int age = hunter.tickCount;
            boolean grounded = hunter.onGround();
            float speed = hunter.walkAnimation.speed();
            try {
                hunter.walkAnimation.setSpeed(0F);
                hunter.walkAnimation.update(0F, 1F, 0F);
                for (int takeoff : new int[]{101, 149}) {
                    setup(living, hunter, takeoff - 1, true);
                    setup(living, hunter, takeoff, false);
                    setup(living, hunter, takeoff + 6, false);
                    HunterMeshCheck.assertJumpLeg(living.getModel(), fixture,
                            variant == 1 ? idleAt(takeoff + 6) : JUMP_AT_030,
                            "jump variant=" + variant + " takeoff=" + takeoff + " elapsed=0.30s");
                    if (variant != 1) {
                        // 0.925 s equals one clip duration plus 0.30 s. A play-once clip must not repeat
                        // that mid-jump pose, but the source does not specify holding the last frame.
                        setup(living, hunter, takeoff + 18, false, 0.5F);
                        HunterMeshCheck.assertJumpLegAbsent(living.getModel(), fixture, JUMP_AT_030,
                                "non-looping jump variant=" + variant + " elapsed=0.925s");
                    }
                    setup(living, hunter, takeoff + 19, true);
                    setup(living, hunter, takeoff + 25, true);
                    HunterMeshCheck.assertJumpLeg(living.getModel(), fixture, idleAt(takeoff + 25),
                            "landed variant=" + variant + " takeoff=" + takeoff);
                }
            } finally {
                hunter.tickCount = age;
                hunter.setOnGround(grounded);
                hunter.walkAnimation.setSpeed(speed);
            }
        }
    }

    private static void setup(LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?> renderer,
                              VampireHunter hunter, int tick, boolean grounded) {
        setup(renderer, hunter, tick, grounded, 0F);
    }

    private static void setup(LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?> renderer,
                              VampireHunter hunter, int tick, boolean grounded, float partialTick) {
        hunter.tickCount = tick;
        hunter.setOnGround(grounded);
        renderer.getModel().setupAnim(renderer.createRenderState(hunter, partialTick));
    }

    private static Map<String, HunterMeshCheck.Pose> idleAt(int tick) {
        // Both original idle clips use this exact rightLeg track; the lower-body ancestors are static.
        double degrees = tick / 20.0 * 40 * 4 + 180;
        return Map.of("rightLeg", pose(0, 0, 0, -0.22, 2.49 + 0.5 * Math.sin(Math.toRadians(degrees))));
    }

    private static HunterMeshCheck.Pose pose(double y, double z, double pitch, double yaw, double roll) {
        return new HunterMeshCheck.Pose(y, z, pitch, yaw, roll, 1, 1);
    }
}
