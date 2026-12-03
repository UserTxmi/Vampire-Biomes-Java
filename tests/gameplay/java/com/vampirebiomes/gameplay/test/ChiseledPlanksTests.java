package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.lighting.LightEngine;

public final class ChiseledPlanksTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_chiseled_planks_lighting"),
                ChiseledPlanksTests::lighting);
    }

    private static void lighting(GameTestHelper test) {
        var pos = new BlockPos(8, 3, 8);
        var chiseled = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "chiseled_dead_planks")).orElseThrow();
        test.setBlock(pos, chiseled);
        var state = test.getBlockState(pos);
        test.assertValueEqual(state.getLightEmission(), 0, "chiseled planks do not emit light");
        test.assertValueEqual(state.getLightDampening(), 4, "source light dampening");
        for (var direction : Direction.values()) {
            test.assertValueEqual(LightEngine.getLightDampeningInto(Blocks.AIR.defaultBlockState(), state,
                    direction, state.getLightDampening()), 4, "light entering from air: " + direction);
        }
        test.assertTrue(state.isCollisionShapeFullBlock(test.getLevel(), test.absolutePos(pos)), "full cube collision");
        var plain = BuiltInRegistries.BLOCK.getOptional(
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_planks")).orElseThrow();
        test.setBlock(pos, plain);
        var plainState = test.getBlockState(pos);
        test.assertValueEqual(plainState.getLightDampening(), Blocks.OAK_PLANKS.defaultBlockState().getLightDampening(),
                "plain dead planks retain the vanilla template lighting");
        test.succeed();
    }
}
