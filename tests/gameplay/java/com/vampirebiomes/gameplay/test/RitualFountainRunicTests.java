package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RitualFountainRunicTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 4, 8);
    private static final String NS = "bg_vampirebiome";

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_runic_depth_one"),
                test -> activation(test, 1, "plasma_bottle", false));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_runic_depth_two"),
                test -> activation(test, 2, "plasma_sack", true));
    }

    private static void activation(GameTestHelper test, int depth, String finalPour, boolean finalHalf) {
        // BP/blocks/vb/construction/runic_block.json and runic_activated.json declare
        // minecraft:block_face; main.js:13985–13995 sets the activated face up before the altar gate.
        var runic = requireBlock(test, "runic_block");
        var activated = requireBlock(test, "runic_block_activated");
        var runicFace = faceProperty(test, runic);
        var activatedFace = faceProperty(test, activated);
        var sideways = runic.getStateDefinition().getPossibleStates().stream()
                .filter(state -> state.getValue(runicFace).equals(Direction.EAST)).findFirst()
                .orElseThrow(() -> test.assertionException("Runic Block must support an east face"));
        var fountain = requireBlock(test, "ritual_fountain");
        if (!(fountain.getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty liquid)
                || !(fountain.getStateDefinition().getProperty("half_level") instanceof BooleanProperty half)) {
            throw test.assertionException("Ritual Fountain must expose liquid_level and half_level");
        }
        var nearFull = fountain.defaultBlockState().setValue(liquid, 3).setValue(half, false);
        var target = POS.below(depth);
        var unrelated = POS.below(3 - depth);
        var tooDeep = POS.below(3);
        test.assertTrue(test.getBounds().contains(Vec3.atCenterOf(test.absolutePos(tooDeep))),
                "depth-three control must be inside the fixture");
        // The fixture has no altar; only one of the two eligible offsets is runic in each case.
        test.setBlock(POS, nearFull);
        test.setBlock(target, sideways);
        test.setBlock(unrelated, Blocks.STONE);
        test.setBlock(tooDeep, sideways);
        var stand = POS.north(2);
        test.setBlock(stand.below(), Blocks.STONE);
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            pour(test, player, "plasma_bottle");
            test.runAtTickTime(test.getTick() + 2, () -> {
                boolean finishing = false;
                try {
                    test.assertBlockState(POS, nearFull.setValue(half, true));
                    test.assertBlockState(target, sideways);
                    test.assertBlockPresent(Blocks.STONE, unrelated);
                    test.assertBlockState(tooDeep, sideways);
                    player.getInventory().setSelectedSlot(1);
                    pour(test, player, finalPour);
                    test.runAtTickTime(test.getTick() + 2, () -> {
                        try {
                            test.assertBlockState(POS, nearFull.setValue(liquid, 4).setValue(half, finalHalf));
                            test.assertBlockPresent(activated, target);
                            var state = test.getLevel().getBlockState(test.absolutePos(target));
                            test.assertValueEqual(state.getValue(activatedFace), Direction.UP, "activated Runic Block face");
                            test.assertBlockPresent(Blocks.STONE, unrelated);
                            test.assertBlockState(tooDeep, sideways);
                            test.succeed();
                        } finally {
                            remove(test, player);
                        }
                    });
                    finishing = true;
                } finally {
                    if (!finishing) remove(test, player);
                }
            });
            scheduled = true;
        } finally {
            if (!scheduled) remove(test, player);
        }
    }

    private static Property<?> faceProperty(GameTestHelper test, Block block) {
        // Check the actual native state definition without choosing the Java spelling for the source trait.
        var faces = block.getStateDefinition().getProperties().stream()
                .filter(property -> property.getValueClass().equals(Direction.class)).toList();
        test.assertValueEqual(faces.size(), 1, block + " must have one directional face property");
        var face = faces.getFirst();
        test.assertTrue(face.getPossibleValues().containsAll(java.util.List.of(Direction.values())),
                block + " must support all six placement faces");
        return face;
    }

    private static void pour(GameTestHelper test, ServerPlayer player, String name) {
        var id = Identifier.fromNamespaceAndPath(NS, name);
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        var held = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var pos = test.absolutePos(POS);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(Direction.UP, 0.5), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), held, InteractionHand.MAIN_HAND, hit);
        test.assertTrue(result.consumesAction(), name + " pour must be accepted");
    }

    private static Block requireBlock(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath(NS, name);
        return BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
    }

    private static void remove(GameTestHelper test, ServerPlayer player) {
        test.getLevel().getServer().getPlayerList().remove(player);
    }
}
