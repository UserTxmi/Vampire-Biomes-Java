package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

public final class RunicClothPistonTests implements ModInitializer {
    private static final Identifier CLOTH = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block_cloth");
    private static final BlockPos PISTON = new BlockPos(8, 3, 8);
    private static final BlockPos POWER = PISTON.west();
    private static final BlockPos SOURCE = PISTON.east();
    private static final BlockPos DESTINATION = SOURCE.east();

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_piston_protected"),
                test -> push(test, true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_piston_unprotected"),
                test -> push(test, false));
    }

    private static void push(GameTestHelper test, boolean protectedBlock) {
        var cloth = BuiltInRegistries.BLOCK.getOptional(CLOTH)
                .orElseThrow(() -> test.assertionException(CLOTH + " block not registered"));
        var definition = cloth.getStateDefinition();
        if (!(definition.getProperty("accepts_offers") instanceof BooleanProperty offers)
                || !(definition.getProperty("item_index") instanceof IntegerProperty index)
                || !(definition.getProperty("undestroyable") instanceof BooleanProperty protection)) {
            throw test.assertionException("Missing cloth Runic Block states");
        }
        // Both fixtures use the same geometry and non-default state; only protection differs.
        var rune = cloth.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN)
                .setValue(offers, true).setValue(index, 3).setValue(protection, protectedBlock);
        var retracted = Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST)
                .setValue(BlockStateProperties.EXTENDED, false);
        test.assertBlockPresent(Blocks.AIR, POWER);
        test.assertBlockPresent(Blocks.AIR, DESTINATION);
        test.setBlock(SOURCE, rune);
        test.setBlock(PISTON, retracted);
        test.assertBlockState(SOURCE, rune);
        test.assertBlockState(PISTON, retracted);
        test.setBlock(POWER, Blocks.REDSTONE_BLOCK);

        // Let the native block event and moving piston finish before checking the final positions.
        test.runAtTickTime(test.getTick() + 12, () -> {
            test.assertBlockPresent(Blocks.REDSTONE_BLOCK, POWER);
            // BP/blocks/vb/construction/runic_cloth.json makes only undestroyable cloth immovable.
            if (protectedBlock) {
                test.assertBlockState(SOURCE, rune);
                test.assertBlockPresent(Blocks.AIR, DESTINATION);
                test.assertBlockState(PISTON, retracted);
            } else {
                test.assertBlockState(PISTON, retracted.setValue(BlockStateProperties.EXTENDED, true));
                test.assertBlockPresent(Blocks.PISTON_HEAD, SOURCE);
                test.assertValueEqual(test.getBlockState(SOURCE).getValue(BlockStateProperties.FACING), Direction.EAST,
                        "piston head faces the push direction");
                test.assertBlockState(DESTINATION, rune);
            }
            test.succeed();
        });
    }
}
