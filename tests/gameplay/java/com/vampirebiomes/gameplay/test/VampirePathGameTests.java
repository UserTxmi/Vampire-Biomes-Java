package com.vampirebiomes.gameplay.test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class VampirePathGameTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);

    @Override
    public void onInitialize() {
        register("vampire_path_use", VampirePathGameTests::use);
        register("vampire_path_loot", VampirePathGameTests::loot);
        register("vampire_path_registration", VampirePathGameTests::registration);
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static void use(GameTestHelper test) {
        var dirt = block(test, "profane_dirt");
        var bones = block(test, "profane_dirt_bones");
        var player = player(test, GameType.SURVIVAL);
        var shovel = new ItemStack(Items.IRON_SHOVEL);
        var stick = new ItemStack(Items.STICK);
        var main = InteractionHand.MAIN_HAND;
        var off = InteractionHand.OFF_HAND;
        test.setBlock(POS, dirt);
        test.setBlock(POS.above(), Blocks.STONE);
        player.setItemInHand(main, ItemStack.EMPTY);
        click(test, player, main, Direction.WEST, false);
        player.setItemInHand(main, stick);
        player.setItemInHand(off, shovel);
        click(test, player, main, Direction.WEST, false);
        click(test, player, off, Direction.WEST, false);
        test.assertBlockPresent(dirt, POS);
        test.assertValueEqual(stick.getCount(), 1, "non-shovel stack unchanged");
        test.assertValueEqual(shovel.getDamageValue(), 0, "off-hand shovel damage");
        player.setItemInHand(main, shovel);
        player.setItemInHand(off, ItemStack.EMPTY);
        test.setBlock(POS, bones);
        click(test, player, main, Direction.WEST, false);
        test.assertBlockPresent(bones, POS);
        test.assertValueEqual(shovel.getDamageValue(), 0, "shovel damage after bones");
        test.setBlock(POS, dirt);
        var adventure = player(test, GameType.ADVENTURE);
        var restricted = new ItemStack(Items.IRON_SHOVEL);
        adventure.setItemInHand(main, restricted);
        click(test, adventure, main, Direction.WEST, false);
        test.assertBlockPresent(dirt, POS);
        test.assertValueEqual(restricted.getDamageValue(), 0, "shovel damage after denied use");

        click(test, player, main, Direction.WEST, true);
        var path = block(test, "vampire_path");
        test.assertBlockPresent(path, POS);
        test.assertBlockPresent(Blocks.STONE, POS.above());
        test.assertValueEqual(shovel.getDamageValue(), 1, "one shovel durability spent");
        click(test, player, main, Direction.WEST, false);
        test.assertBlockPresent(path, POS);
        test.assertValueEqual(shovel.getDamageValue(), 1, "repeated use spent no more durability");

        test.setBlock(POS.above(), Blocks.AIR);
        test.setBlock(POS, dirt);
        shovel.setDamageValue(shovel.getMaxDamage() - 1);
        click(test, player, main, Direction.UP, true);
        test.assertBlockPresent(path, POS);
        test.assertTrue(player.getMainHandItem().isEmpty(), "last shovel use broke the shovel");
        test.setBlock(POS.above(), Blocks.STONE);
        test.assertBlockPresent(path, POS);

        var creative = player(test, GameType.CREATIVE);
        var creativeShovel = new ItemStack(Items.WOODEN_SHOVEL);
        creative.setItemInHand(main, creativeShovel);
        test.setBlock(POS, dirt);
        click(test, creative, main, Direction.WEST, true);
        test.assertBlockPresent(path, POS);
        test.assertValueEqual(creativeShovel.getDamageValue(), 0, "creative shovel damage");
        // Same shovel on a vanilla surface still follows the ordinary vanilla item route.
        test.setBlock(POS.above(), Blocks.AIR);
        test.setBlock(POS, Blocks.GRASS_BLOCK);
        click(test, creative, main, Direction.UP, true);
        test.assertBlockPresent(Blocks.DIRT_PATH, POS);
        test.succeed();
    }

    private static void loot(GameTestHelper test) {
        var dirt = block(test, "profane_dirt");
        var path = block(test, "vampire_path");
        var survival = player(test, GameType.SURVIVAL);
        var shovel = new ItemStack(Items.STONE_SHOVEL);
        var rules = test.getLevel().getGameRules();
        var server = test.getLevel().getServer();
        boolean initialDrops = rules.get(GameRules.BLOCK_DROPS);
        try {
            rules.set(GameRules.BLOCK_DROPS, true, server);
            mine(test, survival, path, ItemStack.EMPTY, dirt.asItem());
            mine(test, survival, path, shovel, dirt.asItem());
            var silk = new ItemStack(Items.IRON_SHOVEL);
            silk.enchant(test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SILK_TOUCH), 1);
            mine(test, survival, path, silk, Items.AIR);
            mine(test, player(test, GameType.CREATIVE), path, shovel, Items.AIR);
            mine(test, player(test, GameType.ADVENTURE), path, shovel, Items.AIR);
            rules.set(GameRules.BLOCK_DROPS, false, server);
            mine(test, survival, path, shovel, Items.AIR);
            test.setBlock(POS, path);
            var level = test.getLevel();
            var absolute = test.absolutePos(POS);
            level.explode(null, absolute.getX() + 0.5, absolute.getY() + 0.5, absolute.getZ() + 0.5,
                    1F, Level.ExplosionInteraction.BLOCK);
            test.assertBlockPresent(Blocks.AIR, POS);
            test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(absolute).inflate(1)).isEmpty(),
                    "no path explosion drops with the rule disabled");
        } finally {
            rules.set(GameRules.BLOCK_DROPS, initialDrops, server);
        }
        test.succeed();
    }

    private static void registration(GameTestHelper test) {
        var path = block(test, "vampire_path");
        var level = test.getLevel();
        var abs = test.absolutePos(POS);
        var state = path.defaultBlockState();
        test.setBlock(POS, state);
        test.assertValueEqual(Block.stateById(Block.getId(state)), state, "synchronized state");
        test.assertBlockTag(BlockTags.MINEABLE_WITH_SHOVEL, POS);
        var expected = new AABB(0, 0, 0, 1, 15 / 16.0, 1);
        test.assertValueEqual(state.getShape(level, abs).bounds(), expected, "15/16 selection shape");
        test.assertValueEqual(state.getCollisionShape(level, abs).bounds(), expected, "15/16 collision shape");
        test.assertValueEqual(state.getLightDampening(), 4, "light dampening");
        test.assertValueEqual(path.getExplosionResistance(), 0.65F, "blast resistance");
        test.assertValueEqual(state.getSoundType(), SoundType.GRAVEL, "gravel sound");
        var player = player(test, GameType.SURVIVAL);
        player.setOnGround(true);
        for (var tool : List.of(Items.AIR, Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL,
                Items.DIAMOND_SHOVEL, Items.NETHERITE_SHOVEL, Items.GOLDEN_SHOVEL)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(tool));
            int ticks = tool == Items.AIR ? 13 : tool == Items.STONE_SHOVEL ? 3 : 4;
            test.assertTrue(Math.abs(state.getDestroyProgress(player, level, abs) - 1F / ticks) < 0.00001F,
                    "path mining time with " + tool);
        }
        var item = BuiltInRegistries.ITEM.getOptional(id("vampire_path"))
                .orElseThrow(() -> test.assertionException("Missing path item"));
        test.assertTrue(item instanceof BlockItem placed && placed.getBlock() == path && path.asItem() == item,
                "block/item mapping");
        var stack = new ItemStack(item);
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        var natural = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.withDefaultNamespace("natural_blocks"));
        test.assertTrue(natural.contains(stack), "path missing from Natural Blocks");
        var key = "block.vampirebiomes_ground.vampire_path";
        for (var name : List.of(path.getName(), stack.getHoverName())) {
            test.assertTrue(name.getContents() instanceof TranslatableContents translated && translated.getKey().equals(key),
                    "Unexpected name key: " + name.getContents());
        }
        Map.of("en_us", "Vampire Path", "es_es", "Camino del vampiro", "es_mx", "Camino del vampiro",
                "pt_br", "Caminho Vampírico").forEach((locale, label) -> {
            var resource = "/assets/vampirebiomes_ground/lang/" + locale + ".json";
            try (var input = VampirePathGameTests.class.getResourceAsStream(resource)) {
                if (input == null) throw test.assertionException("Missing " + resource);
                var table = new HashMap<String, String>();
                Language.loadFromJson(input, table::put);
                test.assertValueEqual(table.get(key), label, resource);
            } catch (IOException e) {
                throw test.assertionException("Could not read " + resource + ": " + e.getMessage());
            }
        });
        test.succeed();
    }

    private static void click(GameTestHelper test, ServerPlayer player, InteractionHand hand, Direction face, boolean expected) {
        var abs = test.absolutePos(POS);
        var hit = new BlockHitResult(Vec3.atCenterOf(abs).relative(face, 0.5), face, abs, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(hand), hand, hit);
        test.assertValueEqual(result.consumesAction(), expected, "player use " + hand + " on " + face + ": " + result);
    }

    private static void mine(GameTestHelper test, ServerPlayer player, Block block, ItemStack tool,
                             Item expected) {
        var abs = test.absolutePos(POS);
        var area = new AABB(abs).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        test.assertTrue(test.getLevel().areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(abs)), "mining chunk ready");
        test.setBlock(POS, block);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        boolean allowed = player.gameMode() != GameType.ADVENTURE;
        test.assertValueEqual(player.gameMode.destroyBlock(abs), allowed, "break allowed in " + player.gameMode());
        test.assertBlockPresent(allowed ? Blocks.AIR : block, POS);
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, area);
        test.assertValueEqual(drops.size(), expected == Items.AIR ? 0 : 1, "drop entities");
        if (expected != Items.AIR) {
            test.assertTrue(drops.getFirst().getItem().is(expected), "expected Profane Dirt drop");
            test.assertValueEqual(drops.getFirst().getItem().getCount(), 1, "single Profane Dirt drop");
        }
        drops.forEach(ItemEntity::discard);
    }

    private static ServerPlayer player(GameTestHelper test, GameType mode) {
        // Unlike the logged-in test mock, this one exposes its actual mode to vanilla loot predicates.
        var player = (ServerPlayer) test.makeMockServerPlayer(mode);
        var server = test.getLevel().getServer();
        var cookie = CommonListenerCookie.createInitial(player.getGameProfile(), false);
        new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), player, cookie);
        player.gameMode.changeGameModeForPlayer(mode);
        test.assertValueEqual(player.gameMode(), mode, "player mode");
        test.assertValueEqual(player.gameMode.getGameModeForPlayer(), mode, "controller mode");
        player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
        return player;
    }

    private static Block block(GameTestHelper test, String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name))
                .orElseThrow(() -> test.assertionException("Missing block " + name));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
