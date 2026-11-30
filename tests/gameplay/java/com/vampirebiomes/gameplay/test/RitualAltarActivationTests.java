package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class RitualAltarActivationTests implements ModInitializer {
    private static final BlockPos ALTAR = new BlockPos(8, 4, 8);
    private static final List<BlockPos> CORNERS = List.of(
            ALTAR.offset(3, 0, 3), ALTAR.offset(-3, 0, 3), ALTAR.offset(-3, 0, -3), ALTAR.offset(3, 0, -3));
    private static final List<BlockPos> CLOTH_CELLS = List.of(
            ALTAR.offset(2, -1, 0), ALTAR.offset(0, -1, 2), ALTAR.offset(-2, -1, 0), ALTAR.offset(0, -1, -2));
    private static final String SCROLL = "ritual_scroll_paralisis";

    private enum Scenario { READY, NO_SCROLL, INCOMPLETE, ALREADY_ACCEPTING }

    @Override
    public void onInitialize() {
        register("port_ritual_altar_activation", Scenario.READY);
        register("port_ritual_altar_activation_no_scroll", Scenario.NO_SCROLL);
        register("port_ritual_altar_activation_incomplete", Scenario.INCOMPLETE);
        register("port_ritual_altar_activation_already_accepting", Scenario.ALREADY_ACCEPTING);
    }

    private static void register(String name, Scenario scenario) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name),
                test -> pour(test, scenario));
    }

    private static void pour(GameTestHelper test, Scenario scenario) {
        var altar = block(test, "ritual_altar");
        var fountain = block(test, "ritual_fountain");
        var cloth = block(test, "runic_block_cloth");
        var base = block(test, "runic_block");
        var activated = block(test, "runic_block_activated");
        var sack = BuiltInRegistries.ITEM.getOptional(id("plasma_sack"))
                .orElseThrow(() -> test.assertionException("Plasma Sack not registered"));
        if (!(altar.getStateDefinition().getProperty("accepts_offers") instanceof BooleanProperty altarOffers)
                || !(fountain.getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty liquid)
                || !(fountain.getStateDefinition().getProperty("half_level") instanceof BooleanProperty half)
                || !(cloth.getStateDefinition().getProperty("accepts_offers") instanceof BooleanProperty clothOffers)
                || !(cloth.getStateDefinition().getProperty("item_index") instanceof IntegerProperty itemIndex)
                || !(cloth.getStateDefinition().getProperty("undestroyable") instanceof BooleanProperty protection)) {
            throw test.assertionException("Missing altar, fountain, or cloth rune state properties");
        }
        var scroll = scenario == Scenario.NO_SCROLL ? "none" : SCROLL;
        var altarBefore = withScroll(test, altar, scroll, scenario == Scenario.ALREADY_ACCEPTING, altarOffers);
        test.setBlock(ALTAR, altarBefore);
        var full = fountain.defaultBlockState().setValue(liquid, 4).setValue(half, false);
        var nearFull = full.setValue(liquid, 3);
        for (int i = 0; i < CORNERS.size(); i++) {
            test.setBlock(CORNERS.get(i), i == 0 || (i == 2 && scenario == Scenario.INCOMPLETE) ? nearFull : full);
        }
        // All four locations are populated with distinct states, including a cloth rune with stale values.
        var before = List.of(Blocks.STONE.defaultBlockState(), base.defaultBlockState(), activated.defaultBlockState(),
                cloth.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN).setValue(itemIndex, 1));
        for (int i = 0; i < CLOTH_CELLS.size(); i++) test.setBlock(CLOTH_CELLS.get(i), before.get(i));

        var target = CORNERS.getFirst();
        var stand = target.south(2);
        test.setBlock(stand.below(), Blocks.STONE);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        boolean scheduled = false;
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            var held = new ItemStack(sack);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var absolute = test.absolutePos(target);
            var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(Direction.SOUTH, 0.5), Direction.SOUTH, absolute, false);
            var result = player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit);
            test.assertTrue(result.consumesAction(), "final corner pour must be accepted");
            test.assertFalse(player.isUsingItem(), "pour must not start eating");
            test.runAtTickTime(test.getTick() + 2, () -> {
                try {
                    for (int i = 0; i < CORNERS.size(); i++) {
                        test.assertBlockState(CORNERS.get(i), i == 2 && scenario == Scenario.INCOMPLETE ? nearFull : full);
                    }
                    test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(Items.BUNDLE)),
                            "pour consumes one Sack and returns one Bundle");
                    boolean ready = scenario == Scenario.READY;
                    test.assertBlockState(ALTAR, ready ? altarBefore.setValue(altarOffers, true) : altarBefore);
                    var actualScroll = NbtUtils.writeBlockState(test.getBlockState(ALTAR))
                            .getCompoundOrEmpty("properties").getStringOr("scroll_used", "");
                    test.assertValueEqual(actualScroll, scroll, "final pour preserves the altar scroll");
                    // main.js:13879–13891, 13939–13949 and 13985–14002. Starting with (2,-1,0),
                    // the source XZ rotation visits east, south, west, north in index order.
                    for (int i = 0; i < CLOTH_CELLS.size(); i++) {
                        var expected = ready ? cloth.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP)
                                .setValue(itemIndex, i).setValue(clothOffers, true).setValue(protection, true) : before.get(i);
                        test.assertBlockState(CLOTH_CELLS.get(i), expected);
                    }
                    test.succeed();
                } finally {
                    level.getServer().getPlayerList().remove(player);
                }
            });
            scheduled = true;
        } finally {
            if (!scheduled) level.getServer().getPlayerList().remove(player);
        }
    }

    private static BlockState withScroll(
            GameTestHelper test, Block altar, String token, boolean accepting, BooleanProperty offers) {
        var scroll = altar.getStateDefinition().getProperty("scroll_used");
        if (scroll == null) throw test.assertionException("Missing altar scroll_used property");
        return setScroll(test, altar, scroll, token).setValue(offers, accepting);
    }

    private static <T extends Comparable<T>> BlockState setScroll(
            GameTestHelper test, Block altar, Property<T> scroll, String token) {
        return altar.defaultBlockState().setValue(scroll, scroll.getValue(token)
                .orElseThrow(() -> test.assertionException("Missing altar scroll token " + token)));
    }

    private static Block block(GameTestHelper test, String path) {
        var id = id(path);
        return BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
