package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class PlasmaSwordDamageTests implements ModInitializer {
    private static final BlockPos PLAYER = new BlockPos(8, 3, 8);
    private static final BlockPos TARGET = PLAYER.east(2);
    private static final int CHARGE_TICKS = 20;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasma_sword_damage"),
                PlasmaSwordDamageTests::damage);
    }

    private record Attack(String label, ItemStack mainHand, ItemStack offHand, float expectedDamage) {}

    private static void damage(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_sword");
        var sword = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        for (var pos : List.of(PLAYER, TARGET)) {
            test.setBlock(pos.below(), Blocks.STONE);
            test.setBlock(pos, Blocks.AIR);
            test.setBlock(pos.above(), Blocks.AIR);
        }
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(PLAYER)));
            // Microsoft Learn: “This value is added to the base attack damage.”
            // https://learn.microsoft.com/en-us/minecraft/creator/reference/content/itemreference/examples/itemcomponents/minecraft_damage?view=minecraft-bedrock-stable
            var attacks = List.of(new Attack("unarmed", ItemStack.EMPTY, ItemStack.EMPTY, 1F),
                    new Attack("off-hand sword only", ItemStack.EMPTY, new ItemStack(sword), 1F),
                    new Attack("main-hand sword", new ItemStack(sword), ItemStack.EMPTY, 1F + 6F));
            scheduleAttack(test, player, attacks, 0);
            scheduled = true;
        } finally {
            if (!scheduled) test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static void scheduleAttack(GameTestHelper test, ServerPlayer player, List<Attack> attacks, int index) {
        var attack = attacks.get(index);
        player.setItemInHand(InteractionHand.MAIN_HAND, attack.mainHand());
        player.setItemInHand(InteractionHand.OFF_HAND, attack.offHand());
        player.resetAttackStrengthTicker();
        test.runAtTickTime(test.getTick() + CHARGE_TICKS, () -> {
            boolean scheduled = false;
            try {
                // The embedded connection does not drive the normal player tick that charges attacks.
                // Advance that native path for this fixture player only, without setting the charge field.
                for (int tick = 0; tick < CHARGE_TICKS && player.getAttackStrengthScale(0.5F) < 1F; tick++) {
                    player.doTick();
                }
                var standing = test.absolutePos(PLAYER);
                test.assertBlockPresent(Blocks.STONE, PLAYER.below());
                // The mock connection does not send movement packets to update the server ground bit.
                player.snapTo(Vec3.atBottomCenterOf(standing));
                player.setOnGround(true);
                test.assertTrue(player.onGround() && !player.isSprinting() && !player.isPassenger(),
                        attack.label() + " attack must be grounded, unmounted, and not sprinting");
                test.assertValueEqual(player.getAttackStrengthScale(0.5F), 1F, attack.label() + " attack charge");
                var target = test.spawn(EntityTypes.PIG, TARGET);
                try {
                    test.assertValueEqual(target.getArmorValue(), 0, "fresh target armor");
                    test.assertValueEqual(target.getHealth(), target.getMaxHealth(), "fresh target health");
                    test.assertTrue(player.distanceToSqr(target) < 9, "target must be within melee reach");
                    float before = target.getHealth();
                    player.attack(target);
                    test.assertValueEqual(before - target.getHealth(), attack.expectedDamage(),
                            attack.label() + " Survival melee health loss");
                } finally {
                    target.discard();
                }
                if (index + 1 < attacks.size()) {
                    scheduleAttack(test, player, attacks, index + 1);
                    scheduled = true;
                } else {
                    test.succeed();
                }
            } finally {
                if (!scheduled) test.getLevel().getServer().getPlayerList().remove(player);
            }
        });
    }
}
