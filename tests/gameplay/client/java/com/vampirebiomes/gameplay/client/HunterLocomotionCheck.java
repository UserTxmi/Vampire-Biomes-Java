package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.Map;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.server.packs.resources.Resource;

final class HunterLocomotionCheck {
    private static final HunterMeshCheck.Pose[] IDLE_BODY = {
            pose(-0.389745058, 0, 5, 0, 0), pose(-0.337305343, 0, 5, 0, 0)};
    private static final HunterMeshCheck.Pose[] IDLE_LEG = {
            pose(0, 0, 0, -0.22, 2.352181322), pose(0, 0, 0, -0.22, 2.286631678)};
    private static final HunterMeshCheck.Pose[] WALK_BODY = {
            new HunterMeshCheck.Pose(-1.018773258, -1, 10, 0, 0, 1.004857731, 0.986856359),
            new HunterMeshCheck.Pose(-0.541439700, -1, 10, 0, 0, 1.002286596, 0.990284539)};
    // Both walk clips rotate hood1, the parent of right_hood through hood2; neither idle clip does.
    private static final double[] WALK_HOOD_PARENT_PITCH = {-0.424355344, 0.572212975};
    private static final HunterMeshCheck.Pose[][] HOOD = {
            {pose(0, 0, -34.607961696, -11.9327, -12.89496), pose(0, 0, -34.560245458, -11.9327, -12.89496)},
            {pose(0, 0, 13.08451, 2.15723, 3.496511766), pose(0, 0, 13.08451, 2.15723, 3.544228004)},
            {pose(0.169145564, 0, -50.954225406, -15.24182, -8.71243),
                    pose(0.199653122, 0, -50.435596925, -15.24182, -8.71243)},
            {pose(0.169145564, 0, 13.08451, 2.15723, 4.45777), pose(0.199653122, 0, 13.08451, 2.15723, 4.45777)}
    };
    private static final HunterMeshCheck.Pose[][] WALK_LEG = {
            {pose(0, -1.604776019, 33.477322542, 0, 0), pose(0, -3.248079376, 38.069600719, 0, 0)},
            {pose(0, -1.604816043, 33.477550552, 0, 0), pose(0, -3.248161367, 38.069780767, 0, 0)}
    };

    private HunterLocomotionCheck() {}

    @SuppressWarnings("unchecked")
    static void check(LivingEntityRenderer<?, ?, ?> renderer, VampireHunter[] hunters, Resource fixture) {
        var living = (LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?>) renderer;
        for (int time = 0; time < 2; time++) {
            for (int variant : new int[]{0, 2}) {
                sample(living, hunters[variant], fixture, time, 0F, true, 0, "idle");
                sample(living, hunters[variant], fixture, time, 0.1F, true, 0.5, "ranged half blend");
                sample(living, hunters[variant], fixture, time, 0.2F, true, 1, "walk");
            }
            sample(living, hunters[1], fixture, time, 0.049F, true, 0, "idle2 below threshold");
            sample(living, hunters[1], fixture, time, 0.05F, false, 0, "idle2 airborne walk gate");
            sample(living, hunters[1], fixture, time, 0.05F, true, 1, "walk2 at threshold");
            sample(living, hunters[1], fixture, time, 0.049F, true, 0, "idle2 after walking");
        }
    }

    private static void sample(LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?> renderer,
                               VampireHunter hunter, Resource fixture, int time, float speed, boolean grounded,
                               double walkWeight, String label) {
        int previousAge = hunter.tickCount;
        boolean previousGround = hunter.onGround();
        float previousSpeed = hunter.walkAnimation.speed();
        try {
            hunter.tickCount = 2 + time;
            hunter.setOnGround(grounded);
            hunter.walkAnimation.setSpeed(speed);
            hunter.walkAnimation.update(speed, 1F, 0F);
            var state = renderer.createRenderState(hunter, 0F);
            var model = renderer.getModel();
            model.setupAnim(state);
            int alternative = hunter.getVariant() == 1 ? 1 : 0;
            var poses = Map.of(
                    "upper_body", blend(IDLE_BODY[time], WALK_BODY[time], walkWeight),
                    "hood1", pose(0, 0, WALK_HOOD_PARENT_PITCH[time] * walkWeight, 0, 0),
                    "right_hood", blend(HOOD[alternative][time], HOOD[alternative + 2][time], walkWeight),
                    "rightLeg", blend(IDLE_LEG[time], WALK_LEG[alternative][time], walkWeight));
            HunterMeshCheck.assertAnimatedMesh(model, fixture, poses,
                    "animated " + label + " variant=" + hunter.getVariant() + " at tick " + hunter.tickCount);
        } finally {
            hunter.tickCount = previousAge;
            hunter.setOnGround(previousGround);
            hunter.walkAnimation.setSpeed(previousSpeed);
        }
    }

    // Numeric oracle sampled directly from the original RP animation library at 0.10 s and 0.15 s.
    // The sampled channels bind to these exact geometry names; no case or underscore aliases are inferred.
    private static HunterMeshCheck.Pose pose(double y, double z, double pitch, double yaw, double roll) {
        return new HunterMeshCheck.Pose(y, z, pitch, yaw, roll, 1, 1);
    }

    private static HunterMeshCheck.Pose blend(HunterMeshCheck.Pose idle, HunterMeshCheck.Pose walk, double weight) {
        double rest = 1 - weight;
        return new HunterMeshCheck.Pose(idle.y() * rest + walk.y() * weight, idle.z() * rest + walk.z() * weight,
                idle.pitch() * rest + walk.pitch() * weight, idle.yaw() * rest + walk.yaw() * weight,
                idle.roll() * rest + walk.roll() * weight, idle.scaleX() * rest + walk.scaleX() * weight,
                idle.scaleY() * rest + walk.scaleY() * weight);
    }
}
