package com.vampirebiomes.gameplay.client;

import com.vampirebiomes.content.entity.VampireHunter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;

final class HunterShootingCheck {
    private static final int SAMPLE_TICKS = 6;
    private final int[] observedAt = {-1, -1, -1};
    private final boolean[] sampled = new boolean[3];
    private CompletableFuture<Void> requested;
    private int[] hunterIds;
    private int ticks;

    HunterShootingCheck() {
        // Record the owner's age at arrow insertion, before the level tick can advance it.
        ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (hunterIds == null || !(entity instanceof Projectile shot) || shot.getType() != EntityTypes.ARROW
                    || !(shot.getOwner() instanceof VampireHunter hunter)) return;
            for (int variant = 0; variant < hunterIds.length; variant++) {
                if (observedAt[variant] < 0 && hunter.getId() == hunterIds[variant]) {
                    observedAt[variant] = hunter.tickCount;
                }
            }
        });
    }

    @SuppressWarnings("unchecked")
    boolean tick(Minecraft client, LivingEntityRenderer<?, ?, ?> renderer, VampireHunter[] hunters, Resource fixture) {
        var living = (LivingEntityRenderer<VampireHunter, LivingEntityRenderState, ?>) renderer;
        if (++ticks > 80) throw new AssertionError("Hunter client smoke: timed out sampling tracked shooting arrows");
        if (requested == null) {
            var server = client.getSingleplayerServer();
            var playerId = client.player.getUUID();
            var ids = java.util.Arrays.stream(hunters).mapToInt(VampireHunter::getId).toArray();
            hunterIds = ids;
            requested = server.submit(() -> {
                var level = server.getPlayerList().getPlayer(playerId).level();
                for (int id : ids) {
                    if (!(level.getEntity(id) instanceof VampireHunter hunter)) {
                        throw new AssertionError("Hunter client smoke: missing server shooting fixture Hunter " + id);
                    }
                    // Drive the genuine vanilla projectile path on every skin, including the negative.
                    // No AI, item-use, custom packet, or client render state is fabricated to announce the shot.
                    var crossbow = new ItemStack(Items.CROSSBOW);
                    crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStackTemplate(Items.ARROW)));
                    hunter.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
                    ((CrossbowItem) crossbow.getItem()).performShooting(level, hunter, InteractionHand.MAIN_HAND,
                            crossbow, 1.6F, 0F, null);
                }
            });
        }
        if (requested.isCompletedExceptionally()) requested.join();
        for (int variant = 0; variant < hunters.length; variant++) {
            var hunter = hunters[variant];
            HunterRangedCheck.setup(living, hunter, variant == 1 ? 0F : 0.1F);
            if (observedAt[variant] >= 0 && hunter.tickCount == observedAt[variant] + SAMPLE_TICKS) {
                HunterMeshCheck.assertAnimatedMesh(living.getModel(), fixture, expected(variant, hunter.tickCount),
                        "shooting variant=" + variant + " elapsed=0.30s after tracked server arrow");
                sampled[variant] = true;
            }
        }
        for (boolean done : sampled) if (!done) return false;
        return true;
    }

    private static Map<String, HunterMeshCheck.Pose> expected(int variant, int tick) {
        var locomotion = HunterRangedCheck.expected(variant, tick, false);
        if (variant == 1) return locomotion;
        var poses = new HashMap<>(locomotion);
        // Original shooting channels interpolated at 0.30 s, past the 0.25 s grounded entry blend.
        // The controller applies this clip at weight 1 alongside half idle and half walk.
        add(poses, "upper_body", -0.5, -8.722010216, 0, 0);
        add(poses, "right_hood", 0, -109.785327023, -14.279178739, -9.440706435);
        add(poses, "rightLeg", 0, 0, -0.22, 2.49);
        return poses;
    }

    private static void add(Map<String, HunterMeshCheck.Pose> poses, String bone,
                            double y, double pitch, double yaw, double roll) {
        var pose = poses.get(bone);
        poses.put(bone, new HunterMeshCheck.Pose(pose.y() + y, pose.z(), pose.pitch() + pitch,
                pose.yaw() + yaw, pose.roll() + roll, pose.scaleX(), pose.scaleY()));
    }
}
