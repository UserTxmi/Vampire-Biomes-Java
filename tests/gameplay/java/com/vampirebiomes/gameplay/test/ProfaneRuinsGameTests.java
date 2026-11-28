package com.vampirebiomes.gameplay.test;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.Vec3;

public final class ProfaneRuinsGameTests implements ModInitializer {
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);
    private record Ruin(int rotation, BlockPos corner, BlockPos topSlab, BlockPos bottomSlab,
                        BlockPos mossUnderLeaves, BlockPos mossUnderTuff) {}

    private static final List<Ruin> RUINS = List.of(
            new Ruin(1, new BlockPos(2, 0, 1), new BlockPos(3, 5, 5), new BlockPos(8, 0, 7),
                    new BlockPos(6, 7, 3), new BlockPos(6, 7, 4)),
            new Ruin(2, new BlockPos(1, 1, 2), new BlockPos(2, 6, 6), new BlockPos(7, 0, 4),
                    new BlockPos(3, 8, 6), new BlockPos(4, 8, 6)),
            new Ruin(3, new BlockPos(2, 1, 2), new BlockPos(3, 6, 6), new BlockPos(4, 0, 4),
                    new BlockPos(6, 8, 8), new BlockPos(6, 8, 7)),
            new Ruin(4, new BlockPos(2, 1, 2), new BlockPos(3, 6, 6), new BlockPos(4, 0, 8),
                    new BlockPos(8, 8, 6), new BlockPos(7, 8, 6)));

    @Override
    public void onInitialize() {
        for (var ruin : RUINS) {
            var id = Identifier.fromNamespaceAndPath("vampirebiomes", "profane_ruins_" + ruin.rotation());
            Registry.register(BuiltInRegistries.TEST_FUNCTION, id, test -> verifyPlacement(test, ruin));
        }
    }

    private static void verifyPlacement(GameTestHelper test, Ruin ruin) {
        test.setBlock(ORIGIN, Blocks.STONE);
        var level = test.getLevel();
        var server = level.getServer();
        var source = server.createCommandSourceStack().withLevel(level)
                .withPosition(Vec3.atLowerCornerOf(test.absolutePos(ORIGIN)));
        server.getCommands().performPrefixedCommand(source,
                "place template bg_vampirebiome:profane/ruins/1/" + ruin.rotation() + " ~ ~ ~");

        test.assertBlockState(ORIGIN.offset(ruin.corner()), Blocks.TUFF_BRICK_STAIRS.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                .setValue(BlockStateProperties.HALF, Half.BOTTOM)
                .setValue(BlockStateProperties.STAIRS_SHAPE, StairsShape.OUTER_LEFT)
                .setValue(BlockStateProperties.WATERLOGGED, false));
        var slab = Blocks.POLISHED_TUFF_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false);
        test.assertBlockState(ORIGIN.offset(ruin.topSlab()), slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP));
        test.assertBlockState(ORIGIN.offset(ruin.bottomSlab()), slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM));
        test.assertBlockPresent(Blocks.STONE, ORIGIN);

        var leaves = state("profane_leaves");
        for (var flag : List.of("placed", "persistent_bit", "updated_bit")) {
            leaves = property(leaves, flag, new JsonPrimitive("false"));
        }
        var moss = property(state("dead_hanging_moss"), "block_bit", new JsonPrimitive("tip"));
        assertSupportedMoss(test, ruin.mossUnderLeaves(), leaves, moss);
        assertSupportedMoss(test, ruin.mossUnderTuff(), Blocks.CHISELED_TUFF.defaultBlockState(), moss);
        test.succeed();
    }

    private static void assertSupportedMoss(GameTestHelper test, BlockPos cell, BlockState support, BlockState tip) {
        var pos = ORIGIN.offset(cell);
        test.assertBlockState(pos.above(), support);
        test.assertBlockState(pos, tip);
        test.assertTrue(tip.canSurvive(test.getLevel(), test.absolutePos(pos)), "Moss lacks support at " + cell);
    }

    private static BlockState state(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("bg_vampirebiome", name))
                .orElseThrow().defaultBlockState();
    }

    private static BlockState property(BlockState state, String name, JsonPrimitive value) {
        return state.getBlock().getStateDefinition().getProperty(name).parseValue(JsonOps.INSTANCE, state, value).getOrThrow();
    }
}
