package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.phys.Vec3;

public final class DeadBonePlacementGameTest implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "dead_bone_placement"),
                DeadBonePlacementGameTest::verifyPlacement);
    }

    private static void verifyPlacement(GameTestHelper test) {
        var origin = new BlockPos(1, 1, 1);
        // Dead bones 3/1 is 5 x 2 x 5; this cell uses the non-default X axis.
        var bone = origin.offset(1, 1, 0);
        test.setBlock(bone, Blocks.AIR);
        test.assertBlockPresent(Blocks.AIR, bone);

        var level = test.getLevel();
        var server = level.getServer();
        var source = server.createCommandSourceStack().withLevel(level)
                .withPosition(Vec3.atLowerCornerOf(test.absolutePos(origin)));
        server.getCommands().performPrefixedCommand(source, "place template bg_vampirebiome:dead/bones/3/1 ~ ~ ~");

        test.assertBlockState(bone, Blocks.BONE_BLOCK.defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        test.succeed();
    }
}
