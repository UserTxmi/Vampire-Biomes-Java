package com.vampirebiomes.gameplay.test;

import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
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
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class HangingMossGameTests implements ModInitializer {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_hanging_moss");
    private static final BlockPos POS = new BlockPos(3, 4, 3);

    @Override
    public void onInitialize() {
        register("hanging_moss_placement", HangingMossGameTests::placement);
        register("hanging_moss_detachment", HangingMossGameTests::detachment);
        register("hanging_moss_water", HangingMossGameTests::water);
        register("hanging_moss_names", HangingMossGameTests::names);
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static Block moss(GameTestHelper test) {
        return BuiltInRegistries.BLOCK.getOptional(ID).orElseThrow(() -> test.assertionException(ID + " not registered"));
    }

    private static void placement(GameTestHelper test) {
        var moss = moss(test);
        var tip = moss.defaultBlockState();
        var property = moss.getStateDefinition().getProperty("block_bit");
        test.assertTrue(property != null, "Missing source variant property block_bit");
        var middle = property.parseValue(JsonOps.INSTANCE, tip, new JsonPrimitive("middle")).getOrThrow();
        test.assertTrue(tip != middle && tip == property.parseValue(JsonOps.INSTANCE, tip, new JsonPrimitive("tip"))
                .getOrThrow(), "Expected distinct tip and middle");
        for (var state : List.of(tip, middle)) {
            test.assertValueEqual(Block.stateById(Block.getId(state)), state, "synchronized state");
            var pos = test.absolutePos(POS);
            test.assertValueEqual(state.getShape(test.getLevel(), pos).bounds(),
                    new AABB(0.125, 0, 0.125, 0.875, 1, 0.875), "12x16x12 selection");
            test.assertTrue(state.getCollisionShape(test.getLevel(), pos).isEmpty(), "no collision");
            test.assertValueEqual(state.getDestroySpeed(test.getLevel(), pos), 0F, "instant mining");
        }
        test.assertValueEqual(moss.getExplosionResistance(), 0F, "zero blast resistance");
        test.assertValueEqual(tip.getSoundType(), SoundType.GRASS, "grass sound");
        var survival = mockPlayer(test, GameType.SURVIVAL);
        var held = new ItemStack(moss, 4);
        survival.setItemInHand(InteractionHand.MAIN_HAND, held);
        // Profane Ruins source positions hang under both chiseled tuff and Profane Leaves.
        var leaves = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(
                "bg_vampirebiome", "profane_leaves")).orElseThrow();
        test.setBlock(POS.above(), Blocks.CHISELED_TUFF);
        test.setBlock(POS.west(), Blocks.STONE);
        test.setBlock(POS.below(), Blocks.STONE);
        reject(test, survival, POS.west(), Direction.EAST, held);
        reject(test, survival, POS.below(), Direction.UP, held);
        test.setBlock(POS.above(), Blocks.AIR);
        reject(test, survival, POS.above(), Direction.DOWN, held);
        test.setBlock(POS.below(), Blocks.AIR);
        test.setBlock(POS.above(), Blocks.CHISELED_TUFF);
        place(test, survival, POS.above(), held, 3);
        test.assertBlockState(POS, tip);
        place(test, survival, POS, held, 2);
        test.assertBlockState(POS, middle);
        test.assertBlockState(POS.below(), tip);
        test.setBlock(POS.below(2), Blocks.CHISELED_TUFF);
        test.assertBlockState(POS.below(), tip); // Unrelated neighbor changes do not rewrite either variant.

        mine(test, survival, POS.below(), ItemStack.EMPTY, 0);
        test.assertBlockState(POS, tip);
        mine(test, survival, POS, new ItemStack(Items.SHEARS), 1);
        test.setBlock(POS.above(), leaves);
        survival.setItemInHand(InteractionHand.MAIN_HAND, held);
        place(test, survival, POS.above(), held, 1);
        var enchanted = new ItemStack(Items.SHEARS);
        enchanted.enchant(test.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH), 1);
        mine(test, survival, POS, enchanted, 0);
        var creative = mockPlayer(test, GameType.CREATIVE);
        mine(test, creative, POS, new ItemStack(Items.SHEARS), 0);
        test.succeed();
    }

    private static ServerPlayer mockPlayer(GameTestHelper test, GameType mode) {
        // The in-level mock always reports CREATIVE to loot predicates, regardless of its controller.
        var player = (ServerPlayer) test.makeMockServerPlayer(mode);
        // Give the mode-change packet a listener without logging the fixture into the server.
        var cookie = CommonListenerCookie.createInitial(player.getGameProfile(), false);
        new ServerGamePacketListenerImpl(test.getLevel().getServer(), new Connection(PacketFlow.SERVERBOUND), player, cookie);
        player.gameMode.changeGameModeForPlayer(mode);
        test.assertValueEqual(player.gameMode(), mode, "player game mode used by loot predicates");
        test.assertValueEqual(player.gameMode.getGameModeForPlayer(), mode, "block-breaking controller game mode");
        return player;
    }

    private static void reject(GameTestHelper test, ServerPlayer player, BlockPos support, Direction face, ItemStack held) {
        int count = held.getCount();
        test.assertTrue(!useOn(test, player, support, face, held), "Unexpected placement against " + face);
        test.assertValueEqual(held.getCount(), count, "rejected placement stack size");
        test.assertBlockPresent(Blocks.AIR, POS);
    }

    private static void place(GameTestHelper test, ServerPlayer player, BlockPos support, ItemStack held, int left) {
        test.assertTrue(useOn(test, player, support, Direction.DOWN, held), "Failed to place under " + support);
        test.assertValueEqual(held.getCount(), left, "successful placement stack size");
    }

    private static boolean useOn(GameTestHelper test, ServerPlayer player, BlockPos support, Direction face, ItemStack held) {
        var pos = test.absolutePos(support);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        return held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction();
    }

    private static void mine(GameTestHelper test, ServerPlayer player, BlockPos pos, ItemStack tool, int count) {
        if (player.gameMode.getGameModeForPlayer() == GameType.CREATIVE) test.setBlock(pos, moss(test));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var abs = test.absolutePos(pos);
        var dropArea = new AABB(abs).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(dropArea), dropArea, "drop query inside the fixture");
        var chunk = ChunkPos.containing(abs);
        test.assertTrue(test.getLevel().areEntitiesActuallyLoadedAndTicking(chunk), "Mining chunk not ready: " + chunk);
        test.assertTrue(player.gameMode.destroyBlock(abs), "Mining moss failed");
        test.assertBlockPresent(Blocks.AIR, pos);
        test.assertItemEntityCountIs(moss(test).asItem(), pos, 1, count);
        var drops = test.getLevel().getEntitiesOfClass(ItemEntity.class, dropArea);
        test.assertValueEqual(drops.size(), count, "number of drop entities");
        drops.forEach(ItemEntity::discard);
    }

    private static void detachment(GameTestHelper test) {
        var moss = moss(test);
        var tip = moss.defaultBlockState();
        test.setBlock(POS.above(), Blocks.CHISELED_TUFF);
        test.setBlock(POS, moss);
        test.setBlock(POS.below(), moss);
        // The source script reacts to player placement, not direct block-state writes (e.g. template loading).
        test.assertBlockState(POS, tip);
        test.setBlock(POS.above(), Blocks.AIR);
        test.succeedWhen(() -> {
            test.assertBlockPresent(Blocks.AIR, POS);
            test.assertBlockPresent(Blocks.AIR, POS.below());
            test.assertEntityNotPresent(EntityTypes.ITEM);
        });
    }

    private static void water(GameTestHelper test) {
        var moss = moss(test);
        test.setBlock(POS.above(), Blocks.CHISELED_TUFF);
        test.setBlock(POS, moss);
        // Confine the flow so the only outlet is through the moss, inside the no-drop query.
        var source = POS.east();
        for (var cell : List.of(POS, source)) {
            test.setBlock(cell.below(), Blocks.STONE);
            test.setBlock(cell.north(), Blocks.STONE);
            test.setBlock(cell.south(), Blocks.STONE);
        }
        test.setBlock(POS.west(), Blocks.STONE);
        test.setBlock(source.east(), Blocks.STONE);
        test.setBlock(source, Blocks.WATER);
        test.succeedWhen(() -> {
            test.assertTrue(test.getLevel().getFluidState(test.absolutePos(POS)).is(FluidTags.WATER), "Water did not pop moss");
            test.assertBlockPresent(Blocks.WATER, POS);
            test.assertEntityNotPresent(EntityTypes.ITEM);
        });
    }

    private static void names(GameTestHelper test) {
        var moss = moss(test);
        var item = BuiltInRegistries.ITEM.getOptional(ID).orElseThrow(() -> test.assertionException(ID + " item not registered"));
        test.assertTrue(item instanceof BlockItem placed && placed.getBlock() == moss && moss.asItem() == item, "block/item mapping");
        var stack = new ItemStack(item);
        test.assertValueEqual(stack.getMaxStackSize(), 64, "stack size");
        var level = test.getLevel();
        CreativeModeTabs.tryRebuildTabContents(level.enabledFeatures(), false, level.registryAccess());
        var natural = BuiltInRegistries.CREATIVE_MODE_TAB.getValue(Identifier.withDefaultNamespace("natural_blocks"));
        test.assertTrue(natural.contains(stack), "Missing from Natural Blocks");
        var key = "block.vampirebiomes_moss.dead_hanging_moss";
        for (var name : List.of(moss.getName(), stack.getHoverName())) {
            test.assertTrue(name.getContents() instanceof TranslatableContents translated && translated.getKey().equals(key),
                    "Unexpected name key: " + name.getContents());
        }
        Map.of("en_us", "Dead Hanging Moss", "es_es", "Musgo colgante muerto", "es_mx", "Musgo colgante muerto",
                "pt_br", "Musgo Morto Suspenso").forEach((locale, label) -> {
            var path = "/assets/vampirebiomes_moss/lang/" + locale + ".json";
            try (var input = HangingMossGameTests.class.getResourceAsStream(path)) {
                if (input == null) throw test.assertionException("Missing " + path);
                var table = new HashMap<String, String>();
                Language.loadFromJson(input, table::put);
                test.assertTrue(label.equals(table.get(key)), "Wrong name in " + path);
            } catch (IOException e) {
                throw test.assertionException("Could not read " + path + ": " + e.getMessage());
            }
        });
        test.succeed();
    }
}
