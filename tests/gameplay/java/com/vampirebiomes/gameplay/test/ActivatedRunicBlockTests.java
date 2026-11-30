package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public final class ActivatedRunicBlockTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_activated_runic_light"),
                ActivatedRunicBlockTests::lightEmission);
    }

    private static void lightEmission(GameTestHelper test) {
        var baseId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block");
        var activatedId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block_activated");
        var base = BuiltInRegistries.BLOCK.getOptional(baseId)
                .orElseThrow(() -> test.assertionException(baseId + " block not registered"));
        var activated = BuiltInRegistries.BLOCK.getOptional(activatedId)
                .orElseThrow(() -> test.assertionException(activatedId + " block not registered"));
        if (!(activated.getStateDefinition().getProperty("is_breakable") instanceof BooleanProperty breakable)) {
            throw test.assertionException(activatedId + " is missing the boolean is_breakable state");
        }
        // Bedrock declares light emission 6 on the activated block, with no override for either flag.
        test.setBlock(POS, base.defaultBlockState());
        test.assertValueEqual(test.getBlockState(POS).getLightEmission(), 0, "base Runic Block light emission");
        for (boolean flag : new boolean[]{false, true}) {
            test.setBlock(POS, activated.defaultBlockState().setValue(breakable, flag));
            var state = test.getBlockState(POS);
            test.assertValueEqual(state.getValue(breakable), flag, "placed activated Runic Block flag");
            test.assertValueEqual(state.getLightEmission(), 6, "activated Runic Block light emission, is_breakable=" + flag);
        }
        test.succeed();
    }
}
