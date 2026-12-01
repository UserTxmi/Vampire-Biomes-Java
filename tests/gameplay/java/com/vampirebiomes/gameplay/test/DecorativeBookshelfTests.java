package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

public final class DecorativeBookshelfTests implements ModInitializer {
    private static final BlockPos SUPPORT = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        for (String variant : List.of("aged", "old")) {
            Registry.register(BuiltInRegistries.TEST_FUNCTION,
                    Identifier.fromNamespaceAndPath("vampirebiomes", "port_decorative_bookshelf_" + variant),
                    test -> placement(test, variant + "_bookshelf"));
        }
    }

    private static void placement(GameTestHelper test, String name) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block not registered"));
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block && block.asItem() == item,
                "Expected matching native BlockItem for " + id);
        for (var label : List.of(block.getName(), new ItemStack(item).getHoverName())) {
            String key = "block.bg_vampirebiome." + name;
            test.assertTrue(label.getContents() instanceof TranslatableContents translated && translated.getKey().equals(key),
                    "Expected block and item translation key " + key + ", got " + label.getContents());
        }
        test.assertTrue(block.getStateDefinition().getProperties().isEmpty(), "Expected plain cube with no states");
        test.assertValueEqual(block.getExplosionResistance(), 3F, "bookshelf explosion resistance");

        test.setBlock(SUPPORT, Blocks.STONE);
        var target = SUPPORT.above();
        test.assertBlockPresent(Blocks.AIR, target);
        var level = test.getLevel();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            test.assertValueEqual(player.gameMode.getGameModeForPlayer(), GameType.SURVIVAL, "placement mode");
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(SUPPORT.north(2))));
            var held = new ItemStack(item, 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            var support = test.absolutePos(SUPPORT);
            var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.UP, 0.5), Direction.UP, support, false);
            test.assertTrue(player.gameMode.useItemOn(player, level, held, InteractionHand.MAIN_HAND, hit)
                    .consumesAction(), "Survival BlockItem use places " + id);
            test.assertBlockState(target, block.defaultBlockState());
            test.assertBlockPresent(Blocks.STONE, SUPPORT);
            test.assertTrue(ItemStack.matches(player.getMainHandItem(), new ItemStack(item)),
                    "Survival placement consumes exactly one bookshelf item");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }

        var pos = test.absolutePos(target);
        var state = level.getBlockState(pos);
        test.assertTrue(!Shapes.joinIsNotEmpty(state.getShape(level, pos), Shapes.block(), BooleanOp.NOT_SAME),
                "Expected full-cube outline");
        test.assertTrue(!Shapes.joinIsNotEmpty(state.getCollisionShape(level, pos), Shapes.block(), BooleanOp.NOT_SAME),
                "Expected full-cube collision");
        test.assertTrue(state.canOcclude(), "An opaque full cube must retain render occlusion");
        test.assertValueEqual(state.getLightEmission(), 0, "bookshelf light emission");
        test.assertValueEqual(state.getLightDampening(), 4, "bookshelf light dampening");
        for (Direction direction : Direction.values()) {
            test.assertValueEqual(LightEngine.getLightDampeningInto(Blocks.AIR.defaultBlockState(), state,
                    direction, state.getLightDampening()), 4, "light entering from air: " + direction);
        }
        test.assertTrue(state.is(BlockTags.MINEABLE_WITH_AXE), "Expected native axe mining tag");
        test.assertValueEqual(state.getSoundType(), SoundType.WOOD, "bookshelf sound type");
        var fire = FlammableBlockRegistry.getDefaultInstance().get(block);
        test.assertTrue(fire != null && fire.getIgniteOdds() > 0 && fire.getBurnOdds() > 0 && state.ignitedByLava(),
                "Expected wooden bookshelf flammability and lava ignition");

        var offset = new BlockPos(2, 0, 0);
        var table = target.subtract(offset);
        test.setBlock(table, Blocks.ENCHANTING_TABLE);
        test.setBlock(table.east(), Blocks.AIR);
        test.assertTrue(!EnchantingTableBlock.isValidBookShelf(level, test.absolutePos(table), offset),
                "Decorative shelf must not provide enchantment power");
        test.setBlock(target, Blocks.BOOKSHELF);
        test.assertTrue(EnchantingTableBlock.isValidBookShelf(level, test.absolutePos(table), offset),
                "A vanilla Bookshelf in the same position must still provide enchantment power");
        test.succeed();
    }
}
