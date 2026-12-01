package com.vampirebiomes.gameplay.test;

import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

public final class InactiveRitualPlacementTests implements ModInitializer {
    private static final Identifier TEMPLATE = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual/ritual_1");
    private static final BlockPos ORIGIN = new BlockPos(1, 1, 1);
    private static final Vec3i SIZE = new Vec3i(9, 3, 9);

    // Original Bedrock ritual_1 primary layer, decoded independently of the Java template.
    // Layers are y=0..2; rows are z=0..8; columns are x=0..8. A dot is explicit air.
    private static final String[][] SOURCE = {
            {"..SSSSS..", ".RBBBBBR.", "SBKBBBKBS", "SBBBBBBBS", "SBBBBBBBS", "SBBBBBBBS", "SBKBBBKBS",
                    ".RBBBBBR.", "..SSSSS.."},
            {".........", ".R.....R.", "...SSS...", "..STTTS..", "..STTTS..", "..STTTS..", "...SSS...",
                    ".R.....R.", "........."},
            {".........", ".........", ".........", ".........", "....A....", ".........", ".........",
                    ".........", "........."}
    };

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_inactive_ritual_placement"),
                InactiveRitualPlacementTests::verifyPlacement);
    }

    private static void verifyPlacement(GameTestHelper test) {
        var level = test.getLevel();
        var template = level.getStructureTemplateManager().get(TEMPLATE)
                .orElseThrow(() -> test.assertionException(TEMPLATE + " template not found"));
        test.assertValueEqual(template.getSize(), SIZE, "ritual dimensions");

        var altar = registeredState(test, "ritual_altar");
        var altarProperties = NbtUtils.writeBlockState(altar).getCompoundOrEmpty("properties");
        test.assertValueEqual(altarProperties.getStringOr("scroll_used", ""), "none", "altar default scroll");
        test.assertValueEqual(altarProperties.getStringOr("accepts_offers", ""), "false", "altar default offers");
        var states = Map.of(
                '.', Blocks.AIR.defaultBlockState(),
                'S', Blocks.POLISHED_TUFF_SLAB.defaultBlockState()
                        .setValue(BlockStateProperties.SLAB_TYPE, SlabType.BOTTOM)
                        .setValue(BlockStateProperties.WATERLOGGED, false),
                'R', registeredState(test, "runic_block").setValue(BlockStateProperties.FACING, Direction.UP),
                'B', registeredState(test, "cursed_bricks"),
                'K', registeredState(test, "skull_block"),
                'T', Blocks.CHISELED_TUFF_BRICKS.defaultBlockState(),
                'A', altar);

        var origin = test.absolutePos(ORIGIN);
        var min = origin.offset(-1, -1, -1);
        var max = origin.offset(SIZE.getX(), SIZE.getY(), SIZE.getZ());
        var bounds = test.getBounds();
        test.assertTrue(bounds.contains(min.getX() + 0.5, min.getY() + 0.5, min.getZ() + 0.5)
                        && bounds.contains(max.getX() + 0.5, max.getY() + 0.5, max.getZ() + 0.5),
                "ritual and its one-block boundary must fit the isolated fixture");
        var marker = Blocks.GOLD_BLOCK.defaultBlockState();
        var boundary = Blocks.OBSIDIAN.defaultBlockState();
        for (var pos : BlockPos.betweenClosed(min, max)) {
            var local = pos.subtract(origin);
            var prefill = inside(local) ? marker : boundary;
            level.setBlockAndUpdate(pos, prefill);
            test.assertValueEqual(level.getBlockState(pos), prefill, "prefill at " + local);
        }

        test.assertTrue(template.placeInWorld(level, origin, origin, new StructurePlaceSettings(),
                level.getRandom(), Block.UPDATE_ALL), "native ritual placement failed");
        int cleared = 0;
        for (var pos : BlockPos.betweenClosed(min, max)) {
            var local = pos.subtract(origin);
            var actual = level.getBlockState(pos);
            if (!inside(local)) {
                test.assertValueEqual(actual, boundary, "boundary at " + local);
            } else {
                char cell = SOURCE[local.getY()][local.getZ()].charAt(local.getX());
                test.assertValueEqual(actual, states.get(cell), "ritual cell at " + local);
                if (cell == '.' && actual.isAir()) {
                    cleared++;
                }
            }
        }
        test.assertValueEqual(cleared, 148, "cleared explicit air cells");
        test.succeed();
    }

    private static boolean inside(BlockPos pos) {
        return pos.getX() >= 0 && pos.getX() < SIZE.getX()
                && pos.getY() >= 0 && pos.getY() < SIZE.getY()
                && pos.getZ() >= 0 && pos.getZ() < SIZE.getZ();
    }

    private static BlockState registeredState(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        return BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered")).defaultBlockState();
    }
}
