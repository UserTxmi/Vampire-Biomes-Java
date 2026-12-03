package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ShortGrassFamilyTests implements ModInitializer {
    private static final List<Identifier> ADDITIONAL_SOILS = List.of(id("profane_grass"), id("dead_grass"),
            id("dead_dirt"), id("dead_dirt_bones"));
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        for (var wood : List.of("dead", "profane")) {
            registerFamily("short", wood);
            registerFamily("long", wood);
        }
    }

    private static void registerFamily(String size, String wood) {
        var grass = id(wood + "_" + size + "_grass");
        var prefix = "port_" + size + "_grass_" + wood;
        register(prefix + "_placement", test -> ProfaneShortGrassTests.placement(test, grass, ADDITIONAL_SOILS));
        register(prefix + "_support", test -> support(test, grass));
        // The original Profane Long Grass fixtures already cover water and loot under their existing IDs.
        if (!size.equals("long") || !wood.equals("profane")) {
            register(prefix + "_water", test -> ProfaneShortGrassTests.water(test, grass));
            register(prefix + "_loot", test -> ProfaneShortGrassTests.loot(test, grass));
        }
    }

    private static void support(GameTestHelper test, Identifier id) {
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow();
        var item = BuiltInRegistries.ITEM.getOptional(id).orElseThrow();
        var blockKey = "block.vampirebiomes_logs." + id.getPath();
        var itemKey = id.equals(id("dead_short_grass")) ? "item.bg_vampirebiome.dead_short_grass" : blockKey;
        var stack = new ItemStack(item, 2);
        test.assertTrue(block.getName().getContents() instanceof TranslatableContents title
                && title.getKey().equals(blockKey), "source block label binding");
        test.assertTrue(stack.getHoverName().getContents() instanceof TranslatableContents title
                && title.getKey().equals(itemKey), "source item label binding");
        test.assertTrue(block.defaultBlockState().getProperties().isEmpty(), "source grass has no state variants");

        test.setBlock(POS.below(), Blocks.DIRT);
        test.setBlock(POS, Blocks.FERN);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            var hand = InteractionHand.MAIN_HAND;
            player.setItemInHand(hand, stack);
            var absolute = test.absolutePos(POS);
            var hit = new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false);
            test.assertFalse(player.gameMode.useItemOn(player, level, stack, hand, hit).consumesAction(),
                    "clicking a replaceable non-soil cannot bypass the source item use-on filter");
            test.assertBlockPresent(Blocks.FERN, POS);
            test.assertBlockPresent(Blocks.DIRT, POS.below());
            test.assertValueEqual(stack.getCount(), 2, "rejected placement preserves the stack");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.setBlock(POS, block);
        test.setBlock(POS.below(), Blocks.STONE);
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.AIR, POS);
            test.assertBlockPresent(Blocks.STONE, POS.below());
        });
    }

    private static void register(String name, java.util.function.Consumer<GameTestHelper> fixture) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), fixture);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }
}
