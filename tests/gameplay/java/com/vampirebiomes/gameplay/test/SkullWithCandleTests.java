package com.vampirebiomes.gameplay.test;

import java.util.HashSet;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

public final class SkullWithCandleTests implements ModInitializer {
    private static final Identifier SKULL = Identifier.fromNamespaceAndPath("bg_vampirebiome", "skull_with_candle");
    private static final BlockPos POS = new BlockPos(0, 0, 0);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_skull_with_candle_state"),
                SkullWithCandleTests::states);
    }

    private static void states(GameTestHelper test) {
        var skull = BuiltInRegistries.BLOCK.getOptional(SKULL)
                .orElseThrow(() -> test.assertionException(SKULL + " block not registered"));
        var definition = skull.getStateDefinition();
        test.assertValueEqual(definition.getProperty("facing"), BlockStateProperties.HORIZONTAL_FACING,
                "Skull with Candle horizontal facing property");
        if (!(definition.getProperty("is_lit") instanceof BooleanProperty lit)) {
            throw test.assertionException("Skull with Candle must expose boolean is_lit");
        }
        // BP/blocks/vb/construction/skull_with_candle.json declares four cardinal directions;
        // only the lit permutation supplies light emission. The default direction is not pinned.
        test.assertFalse(skull.defaultBlockState().getValue(lit), "Skull with Candle defaults to unlit");
        var states = definition.getPossibleStates();
        test.assertValueEqual(states.size(), 8, "Skull with Candle state count");
        var expected = new HashSet<CompoundTag>();
        for (var face : Set.of("north", "east", "south", "west")) {
            expected.add(serialized(face, false));
            expected.add(serialized(face, true));
        }
        var observed = new HashSet<CompoundTag>();
        var blocks = test.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK);
        for (var state : states) {
            test.setBlock(POS, state);
            var worldState = test.getBlockState(POS);
            test.assertValueEqual(worldState, state, "stored skull state");
            var data = NbtUtils.writeBlockState(worldState);
            test.assertTrue(expected.contains(data), "unexpected serialized skull state " + data);
            test.assertTrue(observed.add(data), "duplicate serialized skull state " + data);
            test.assertValueEqual(NbtUtils.readBlockState(blocks, data), state, "skull state NBT round trip");
            test.assertValueEqual(worldState.getLightEmission(), state.getValue(lit) ? 15 : 0,
                    "block-state light emission for " + data);
        }
        test.assertValueEqual(observed, expected, "all cardinal and lit-state combinations");
        test.succeed();
    }

    private static CompoundTag serialized(String facing, boolean lit) {
        var properties = new CompoundTag();
        properties.putString("facing", facing);
        properties.putString("is_lit", Boolean.toString(lit));
        var state = new CompoundTag();
        state.putString("id", SKULL.toString());
        state.put("properties", properties);
        return state;
    }
}
