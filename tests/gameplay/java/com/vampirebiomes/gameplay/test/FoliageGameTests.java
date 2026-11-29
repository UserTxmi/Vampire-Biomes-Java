package com.vampirebiomes.gameplay.test;

import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;

public final class FoliageGameTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "foliage_profane"),
                test -> verify(test, "profane_leaves", "scary_profane_leaves"));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "foliage_scary_profane"),
                test -> verify(test, "scary_profane_leaves", "profane_leaves"));
    }

    private static void verify(GameTestHelper test, String name, String otherName) {
        Block block = requireBlock(test, name);
        var state = block.defaultBlockState();
        var item = BuiltInRegistries.ITEM.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(name + " block item is not registered"));
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block,
                name + " item must place the matching block");
        test.assertValueEqual(block.asItem(), item, name + " block-to-item mapping");
        var translation = "block.vampirebiomes_foliage." + name;
        test.assertValueEqual(translationKey(block.getName()), translation, name + " block name key");
        test.assertValueEqual(translationKey(new ItemStack(item).getHoverName()), translation, name + " item hover key");
        test.assertValueEqual(state.getProperties().stream().map(Property::getName).collect(Collectors.toSet()),
                Set.of("persistent_bit", "placed", "updated_bit"), name + " state keys");
        var persistent = property(test, block, "persistent_bit");
        var placed = property(test, block, "placed");
        var updated = property(test, block, "updated_bit");
        test.assertFalse(state.getValue(persistent) || state.getValue(placed) || state.getValue(updated),
                name + " default bits must all be false");
        for (var permutation : block.getStateDefinition().getPossibleStates()) {
            test.assertValueEqual(Block.stateById(Block.getId(permutation)), permutation, name + " state ID");
        }

        BlockPos anchor = BlockPos.ZERO;
        BlockPos leafPos = anchor.above();
        var level = test.getLevel();
        var worldPos = test.absolutePos(leafPos);
        test.assertValueEqual(state.getLightDampening(), 1, name + " light dampening");
        test.assertValueEqual(block.getExplosionResistance(), 0.2F, name + " explosion resistance");

        test.setBlock(anchor, Blocks.STONE);
        test.setBlock(leafPos, Blocks.AIR); // The 1×1×1 vanilla fixture is enclosed by GameTest barriers.
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var stack = new ItemStack(item, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        test.placeAt(player, player.getMainHandItem(), anchor, Direction.UP);
        var playerPlaced = state.setValue(persistent, true).setValue(placed, true);
        test.assertBlockState(leafPos, playerPlaced);
        test.assertValueEqual(stack.getCount(), 1, name + " survival placement consumes one item");
        test.setBlock(leafPos, playerPlaced.setValue(updated, true));
        randomTick(test, leafPos);
        test.assertBlockState(leafPos, playerPlaced.setValue(updated, true));

        test.setBlock(leafPos, state);
        randomTick(test, leafPos);
        test.assertBlockState(leafPos, state);
        var sheared = Block.getDrops(state, level, worldPos, null, player, new ItemStack(Items.SHEARS));
        test.assertValueEqual(sheared.size(), 1, name + " shears loot entries");
        test.assertTrue(sheared.getFirst().is(item) && sheared.getFirst().getCount() == 1,
                name + " shears must drop exactly one matching leaf block");
        var unsheared = Block.getDrops(state, level, worldPos, null, player, ItemStack.EMPTY);
        if (name.equals("profane_leaves")) {
            var sapling = BuiltInRegistries.ITEM.getOptional(id("profane_sapling"))
                    .orElseThrow(() -> test.assertionException("profane_sapling item is not registered"));
            // The non-shears pool can drop one sapling. Neither RNG outcome may drop a leaf block.
            test.assertTrue(unsheared.isEmpty() || (unsheared.size() == 1
                            && unsheared.getFirst().is(sapling) && unsheared.getFirst().getCount() == 1),
                    name + " bare hand must drop nothing or one Profane Sapling, got " + unsheared);
        } else {
            test.assertTrue(unsheared.isEmpty(), name + " bare hand must not drop anything, got " + unsheared);
        }

        var decayCandidate = state.setValue(updated, true);
        var other = requireBlock(test, otherName);
        test.setBlock(leafPos, decayCandidate);
        test.assertTrue(test.getBlockState(leafPos).isRandomlyTicking(), name + " must receive random ticks");
        test.setBlock(leafPos.above(), other);
        test.setBlock(leafPos.above(2), other);
        test.setBlock(leafPos.above(3), Blocks.OAK_LOG);
        randomTick(test, leafPos);
        test.assertBlockState(leafPos, decayCandidate);

        test.setBlock(leafPos.above(3), other);
        test.setBlock(leafPos.above(4), Blocks.OAK_LOG);
        randomTick(test, leafPos);
        test.assertBlockPresent(Blocks.AIR, leafPos);
        test.assertItemEntityNotPresent(item, leafPos, 1);
        test.assertItemEntityNotPresent(Items.STICK, leafPos, 1);
        test.assertItemEntityNotPresent(Items.APPLE, leafPos, 1);

        test.setBlock(leafPos, decayCandidate);
        test.setBlock(leafPos.above(), Blocks.OAK_LEAVES);
        test.setBlock(leafPos.above(2), Blocks.OAK_LOG);
        randomTick(test, leafPos);
        test.assertBlockPresent(Blocks.AIR, leafPos);

        // Vanilla logs can support these leaves, but breaking one does not activate them.
        var breaker = test.makeMockServerPlayerInLevel();
        try {
            breaker.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            test.setBlock(leafPos, state);
            test.setBlock(leafPos.above(), Blocks.OAK_LOG);
            test.assertTrue(breaker.gameMode.destroyBlock(test.absolutePos(leafPos.above())), "oak log was not broken");
            test.assertBlockPresent(Blocks.AIR, leafPos.above());
            randomTick(test, leafPos);
            test.assertBlockState(leafPos, state);
        } finally {
            level.getServer().getPlayerList().remove(breaker);
        }
        test.succeed();
    }

    private static String translationKey(Component name) {
        return name.getContents() instanceof TranslatableContents contents ? contents.getKey() : name.toString();
    }

    private static void randomTick(GameTestHelper test, BlockPos pos) {
        var level = test.getLevel();
        test.getBlockState(pos).randomTick(level, test.absolutePos(pos), level.getRandom());
    }

    private static BooleanProperty property(GameTestHelper test, Block block, String name) {
        if (block.getStateDefinition().getProperty(name) instanceof BooleanProperty property) {
            return property;
        }
        throw test.assertionException("Missing Boolean foliage state " + name);
    }

    private static Block requireBlock(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException(id(name) + " block is not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
