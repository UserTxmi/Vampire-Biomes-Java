package com.vampirebiomes.gameplay.test;

import java.util.HashSet;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class SkullWithCandleTests implements ModInitializer {
    private static final Identifier SKULL = Identifier.fromNamespaceAndPath("bg_vampirebiome", "skull_with_candle");
    private static final BlockPos POS = new BlockPos(0, 0, 0);
    private static final BlockPos CANDLE = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_skull_with_candle_state"),
                SkullWithCandleTests::states);
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_skull_with_candle_extinguish"),
                test -> interact(test, false));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_skull_with_candle_extinguish_controls"),
                test -> interact(test, true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_skull_with_candle_ignite"),
                SkullWithCandleTests::ignite);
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

    private static void interact(GameTestHelper test, boolean controls) {
        var skull = BuiltInRegistries.BLOCK.getOptional(SKULL)
                .orElseThrow(() -> test.assertionException(SKULL + " block not registered"));
        if (!(skull.getStateDefinition().getProperty("is_lit") instanceof BooleanProperty lit)) {
            throw test.assertionException("Skull with Candle must expose boolean is_lit");
        }
        var level = test.getLevel();
        var stand = CANDLE.north(2);
        test.setBlock(CANDLE.below(), Blocks.STONE);
        test.setBlock(stand.below(), Blocks.STONE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertValueEqual(player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL, "interaction mode");
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            for (var facing : Direction.Plane.HORIZONTAL) {
                var unlit = skull.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                        .setValue(lit, false);
                var burning = unlit.setValue(lit, true);
                // main.js:13259–13270 checks the real main hand and changes only is_lit.
                if (controls) {
                    use(test, player, unlit, unlit, ItemStack.EMPTY, 0, "already unlit " + facing);
                    use(test, player, burning, burning, new ItemStack(Items.STICK), 15, "main-hand stick " + facing);
                } else {
                    use(test, player, burning, unlit, ItemStack.EMPTY, 0, "empty main hand " + facing);
                }
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void use(GameTestHelper test, ServerPlayer player, BlockState before, BlockState after,
                            ItemStack held, int emission, String label) {
        test.setBlock(CANDLE, before);
        test.assertBlockState(CANDLE, before);
        var mainBefore = held.copy();
        var offBefore = new ItemStack(Items.STICK, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.setItemInHand(InteractionHand.OFF_HAND, offBefore.copy());
        var pos = test.absolutePos(CANDLE);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.NORTH, 0.5), Direction.NORTH, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), held, InteractionHand.MAIN_HAND, hit);
        test.assertBlockState(CANDLE, after);
        test.assertValueEqual(test.getBlockState(CANDLE).getLightEmission(), emission, label + ": emitted light");
        test.assertTrue(ItemStack.matches(player.getMainHandItem(), mainBefore), label + ": unchanged main hand");
        test.assertTrue(ItemStack.matches(player.getOffhandItem(), offBefore), label + ": unchanged off hand");
        if (before != after) test.assertTrue(result.consumesAction(), label + ": extinguish must handle the interaction");
        if (!mainBefore.isEmpty()) test.assertFalse(result.consumesAction(), label + ": stick use must not be handled");
    }

    private static void ignite(GameTestHelper test) {
        var skull = BuiltInRegistries.BLOCK.getOptional(SKULL)
                .orElseThrow(() -> test.assertionException(SKULL + " block not registered"));
        if (!(skull.getStateDefinition().getProperty("is_lit") instanceof BooleanProperty lit)) {
            throw test.assertionException("Skull with Candle must expose boolean is_lit");
        }
        var level = test.getLevel();
        var stand = CANDLE.north(2);
        test.setBlock(CANDLE.below(), Blocks.STONE);
        test.setBlock(stand.below(), Blocks.STONE);
        for (var direction : Direction.values()) {
            if (direction != Direction.DOWN) test.setBlock(CANDLE.relative(direction), Blocks.AIR);
        }
        var pos = test.absolutePos(CANDLE);
        // Click the top with air above, so vanilla use can fall through to placing fire there.
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertValueEqual(player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL, "ignition mode");
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            for (var facing : Direction.Plane.HORIZONTAL) {
                var unlit = skull.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                        .setValue(lit, false);
                var burning = unlit.setValue(lit, true);
                test.setBlock(CANDLE, unlit);
                test.assertBlockState(CANDLE, unlit);
                var offhand = new ItemStack(Items.STICK, 2);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
                player.setItemInHand(InteractionHand.OFF_HAND, offhand.copy());
                // main.js:13266–13269 has no already-lit guard; damageItem (8506–8522)
                // defaults to one point per use on a plain tool. Keep both state and tool between clicks.
                for (int uses = 1; uses <= 2; uses++) {
                    String label = "flint and steel facing=" + facing + " use=" + uses;
                    var result = player.gameMode.useItemOn(player, level, player.getMainHandItem(),
                            InteractionHand.MAIN_HAND, hit);
                    test.assertValueEqual(test.getBlockState(CANDLE), burning, label + ": lit state with facing preserved");
                    test.assertValueEqual(test.getBlockState(CANDLE).getLightEmission(), 15, label + ": emitted light");
                    test.assertTrue(result.consumesAction(), label + ": ignition must handle the interaction");
                    for (var direction : Direction.values()) {
                        var adjacent = test.getBlockState(CANDLE.relative(direction));
                        test.assertTrue(adjacent.is(direction == Direction.DOWN ? Blocks.STONE : Blocks.AIR),
                                label + ": unexpected adjacent block at " + direction + ": " + adjacent);
                    }
                    var expectedTool = new ItemStack(Items.FLINT_AND_STEEL);
                    expectedTool.setDamageValue(uses);
                    test.assertTrue(ItemStack.matches(player.getMainHandItem(), expectedTool),
                            label + ": expected exactly " + uses + " durability spent on the main-hand tool");
                    test.assertTrue(ItemStack.matches(player.getOffhandItem(), offhand), label + ": unchanged offhand");
                }
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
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
