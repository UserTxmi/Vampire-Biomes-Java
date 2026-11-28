package com.vampirebiomes.gameplay.test;

import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PortLogGameTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final Identifier DEAD_LOG = logId("dead_log");
    private static final Identifier STRIPPED_DEAD_LOG = logId("stripped_dead_log");
    private static final Identifier PROFANE_LOG = logId("profane_log");
    private static final Identifier STRIPPED_PROFANE_LOG = logId("stripped_profane_log");

    @Override
    public void onInitialize() {
        register("port_log_registration", PortLogGameTests::registration);
        register("port_log_dead_placement", test -> placement(test, DEAD_LOG, STRIPPED_DEAD_LOG));
        register("port_log_profane_placement", test -> placement(test, PROFANE_LOG, STRIPPED_PROFANE_LOG));
        register("port_log_dead_stripping", test -> stripping(test, block(test, DEAD_LOG), STRIPPED_DEAD_LOG));
        register("port_log_profane_stripping", test -> stripping(test, block(test, PROFANE_LOG), STRIPPED_PROFANE_LOG));
        register("port_log_vanilla_stripping", test -> stripping(test, Blocks.OAK_LOG,
                Identifier.withDefaultNamespace("stripped_oak_log")));
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static Identifier logId(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }

    private static void registration(GameTestHelper test) {
        for (var id : List.of(DEAD_LOG, STRIPPED_DEAD_LOG, PROFANE_LOG, STRIPPED_PROFANE_LOG)) {
            var block = block(test, id);
            var item = BuiltInRegistries.ITEM.getOptional(id)
                    .orElseThrow(() -> test.assertionException(id + " item not registered"));
            test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(block), id, "distinct log block ID");
            test.assertValueEqual(BuiltInRegistries.ITEM.getKey(item), id, "distinct log item ID");
            test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block,
                    id + " item does not place its matching log");
            test.assertValueEqual(block.asItem(), item, id + " block-to-item mapping");
            test.assertTrue(block.defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE), id + " missing axe mining tag");
        }
        test.succeed();
    }

    private static void placement(GameTestHelper test, Identifier unstripped, Identifier stripped) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var id : List.of(unstripped, stripped)) {
                var log = block(test, id);
                var item = BuiltInRegistries.ITEM.getOptional(id)
                        .orElseThrow(() -> test.assertionException(id + " item not registered"));
                for (var face : List.of(Direction.UP, Direction.WEST, Direction.NORTH)) {
                    var support = POS.relative(face.getOpposite());
                    test.setBlock(POS, Blocks.AIR);
                    test.setBlock(support, Blocks.STONE);
                    var stack = new ItemStack(item, 2);
                    click(test, player, stack, support, face);
                    test.assertBlockPresent(log, POS);
                    assertAxis(test, face.getAxis());
                    test.assertValueEqual(player.getMainHandItem().getCount(), 1, id + " placement consumes one log");
                }
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void stripping(GameTestHelper test, Block log, Identifier expected) {
        test.assertTrue(log.defaultBlockState().hasProperty(RotatedPillarBlock.AXIS), log + " has no axis");
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var axis : Direction.Axis.values()) {
                test.setBlock(POS, log.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis));
                var axe = new ItemStack(Items.IRON_AXE);
                click(test, player, axe, POS, Direction.WEST);
                var stripped = test.getBlockState(POS).getBlock();
                test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(stripped), expected, log + " stripped block ID");
                assertAxis(test, axis);
                test.assertTrue(player.getMainHandItem().is(Items.IRON_AXE), "stripping keeps the axe in hand");
                test.assertValueEqual(player.getMainHandItem().getDamageValue(), 1, "stripping spends one durability");
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void click(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var absolute = test.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(hand), hand, hit);
        test.assertTrue(result.consumesAction(), "player use of " + stack + " on " + face + ": " + result);
    }

    private static void assertAxis(GameTestHelper test, Direction.Axis axis) {
        var state = test.getBlockState(POS);
        test.assertTrue(state.hasProperty(RotatedPillarBlock.AXIS), state + " has no axis");
        test.assertValueEqual(state.getValue(RotatedPillarBlock.AXIS), axis, state.getBlock() + " axis");
    }

    private static Block block(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> test.assertionException(id + " block not registered"));
    }
}
