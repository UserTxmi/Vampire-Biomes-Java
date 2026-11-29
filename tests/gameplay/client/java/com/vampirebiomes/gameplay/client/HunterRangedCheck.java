package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;

final class HunterRangedCheck {
    // Original walk rightLeg (Y, Z, pitch), linearly sampled at integer client ticks across one 1.25 s loop.
    private static final double[][] WALK_LEG = {
            {0, 0, 20}, {0, -0.424589135, 26.686467115}, {0, -1.604776019, 33.477322542},
            {0, -3.248079376, 38.069600719}, {0, -4.444323125, 39.981715697}, {0.11362, -4.79295, 37.84179},
            {0.525621971, -4.981057620, 30.129568005}, {1.104124101, -5.123169808, 19.023158106},
            {1.663776379, -5.215915612, 5.761461463}, {1.966506707, -5.255933798, -7.151103197},
            {1.6883, -5.01027, -15.23911}, {0.485114543, -3.429358197, -20.094996563},
            {-0.151211031, -2.199916067, -22.121672662}, {-0.245359712, -1.933555156, -21.804250600},
            {-0.227580225, -1.770688740, -19.659641082}, {-0.205538521, -1.592788950, -16.76839},
            {-0.183496817, -1.414889160, -13.513264928}, {-0.161455113, -1.236989370, -9.986845619},
            {-0.139413408, -1.059089580, -6.222940285}, {-0.117371704, -0.881189790, -2.459034952},
            {-0.09533, -0.70329, 1.304870381}, {-0.07269, -0.53513, 5.068775715},
            {-0.05005, -0.36697, 8.832681048}, {-0.028676043, -0.209160983, 12.596586381},
            {-0.010577163, -0.076860120, 16.360491715}
    };
    private final int[] observedAt = {-1, -1, -1};
    private final boolean[] sampled = new boolean[3];
    private CompletableFuture<Void> requested;
    private boolean charged = true;
    private int ticks;

    @SuppressWarnings("unchecked")
    boolean tick(Minecraft client, LivingEntityRenderer<?, ?, ?> renderer, VampireHunter[] hunters, Resource fixture) {
        var living = (LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?>) renderer;
        if (++ticks > 100) throw new AssertionError("Hunter client smoke: timed out observing ranged equipment, charged=" + charged);
        if (requested == null) {
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            var ids = java.util.Arrays.stream(hunters).mapToInt(VampireHunter::getId).toArray();
            boolean loaded = charged;
            requested = server.submit(() -> {
                var level = server.getPlayerList().getPlayer(playerId).level();
                for (int id : ids) {
                    if (!(level.getEntity(id) instanceof VampireHunter hunter)) {
                        throw new AssertionError("Hunter client smoke: missing server Hunter " + id);
                    }
                    var crossbow = new ItemStack(Items.CROSSBOW);
                    if (loaded) {
                        crossbow.set(DataComponents.CHARGED_PROJECTILES,
                                ChargedProjectiles.of(new ItemStackTemplate(Items.ARROW)));
                    }
                    hunter.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
                }
            });
        }
        if (requested.isCompletedExceptionally()) requested.join();
        for (int variant = 0; variant < hunters.length; variant++) {
            var hunter = hunters[variant];
            // Keep the controller on the grounded branch; equipment and use state are never written on the client.
            setup(living, hunter, variant == 1 ? 0F : 0.1F);
            var held = hunter.getMainHandItem();
            if (!held.is(Items.CROSSBOW) || CrossbowItem.isCharged(held) != charged || hunter.isUsingItem()) {
                if (observedAt[variant] >= 0) throw new AssertionError("Hunter client smoke: ranged equipment changed during sample");
                continue;
            }
            int age = hunter.tickCount;
            if (observedAt[variant] < 0) observedAt[variant] = age;
            if (age == observedAt[variant] + 6) {
                HunterMeshCheck.assertAnimatedMesh(living.getModel(), fixture, expected(variant, age, charged),
                        "ranged " + (charged ? "reload" : "recovery") + " variant=" + variant + " elapsed=0.30s");
                sampled[variant] = true;
            }
        }
        for (boolean done : sampled) if (!done) return false;
        if (!charged) return true;
        charged = false;
        requested = null;
        java.util.Arrays.fill(sampled, false);
        java.util.Arrays.fill(observedAt, -1);
        return false;
    }

    private static void setup(LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?> renderer,
                              VampireHunter hunter, float speed) {
        boolean grounded = hunter.onGround();
        float oldSpeed = hunter.walkAnimation.speed();
        try {
            hunter.setOnGround(true);
            hunter.walkAnimation.setSpeed(speed);
            hunter.walkAnimation.update(speed, 1F, 0F);
            renderer.getModel().setupAnim(renderer.createRenderState(hunter, 0F));
        } finally {
            hunter.setOnGround(grounded);
            hunter.walkAnimation.setSpeed(oldSpeed);
        }
    }

    private static Map<String, HunterMeshCheck.Pose> expected(int variant, int tick, boolean reload) {
        double idle = ((tick / 20.0) % 122.1667) * 160;
        double idleY = -0.5 + 0.4 * sin(idle);
        double idleLeg = 2.49 + 0.5 * sin(idle + 180);
        if (variant == 1) {
            return Map.of("upper_body", pose(idleY, 0, 5, 0, 0),
                    "right_hood", pose(0, 0, 13.08451, 2.15723, 4.4577734615 + sin(idle - 90)),
                    "rightLeg", pose(0, 0, 0, -0.22, idleLeg));
        }
        int walkTick = tick % 25;
        double time = walkTick / 20.0;
        double walk = time * 75 * 7.7;
        // Upper-body scale alternates between the original extrema at these source timestamps.
        double scale = time <= 0.2917 ? time / 0.2917 : time <= 0.625 ? (0.625 - time) / 0.3333
                : time <= 0.9583 ? (time - 0.625) / 0.3333 : (1.25 - time) / 0.2917;
        double[] leg = WALK_LEG[walkTick];
        // Reload values are original channels sampled at 0.30 s, added at weight 1 to idle/walk at 0.5 each.
        return Map.of("upper_body", new HunterMeshCheck.Pose((idleY - 0.5 + sin(walk - 89)) / 2 - (reload ? 0.5 : 0),
                        -0.5, 7.5 + (reload ? 5 : 0), 0, 0, 1.005 - scale * 0.0075, 0.99 + scale * 0.01),
                "hood1", pose(0, 0, sin(walk - 70), 0, 0),
                "right_hood", pose(sin(walk) * 0.1, 0,
                        (-33.6467 + sin(idle - 90) - 53.8297 + sin(walk) * 3.4) / 2 - (reload ? 33.284751327 : 0),
                        (-11.9327 - 15.24182) / 2 - (reload ? 12.999037037 : 0),
                        (-12.89496 - 8.71243) / 2 - (reload ? 14.551148611 : 0)),
                "rightLeg", pose(leg[0] / 2, leg[1] / 2, leg[2] / 2,
                        -0.11 - (reload ? 0.22 : 0), idleLeg / 2 + (reload ? 2.49 : 0)));
    }

    private static HunterMeshCheck.Pose pose(double y, double z, double pitch, double yaw, double roll) {
        return new HunterMeshCheck.Pose(y, z, pitch, yaw, roll, 1, 1);
    }

    private static double sin(double degrees) {
        return Math.sin(Math.toRadians(degrees));
    }
}
