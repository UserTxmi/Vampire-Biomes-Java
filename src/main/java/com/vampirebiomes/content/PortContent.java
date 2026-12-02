package com.vampirebiomes.content;

import com.vampirebiomes.content.chest.ProfaneChestBlock;
import com.vampirebiomes.content.ground.ProfaneGround;
import com.vampirebiomes.gameplay.PortGameplay;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PortContent {
    private static final String NAMESPACE = "bg_vampirebiome";

    private PortContent() {
    }

    /** Registers content after built-in defaults have loaded and before their registries freeze. */
    public static void initialize() {
        registerMaterial("elder_vampire_heart");
        registerMaterial("hunter_heart");
        registerMaterial("plasmatic_bone");
        registerMaterial("vampiric_heart");
        registerMaterial("villager_heart");
        registerPlasmaSword();
        registerPlasmaBottle();
        var sack = registerPlasmaSack();
        var activatedRunic = registerBlock("runic_block_activated", RunicBlock.Activated::new, BlockBehaviour.Properties.of()
                .strength(6.63F * 2F / 3F, 6.63F).sound(SoundType.STONE).lightLevel(state -> 6));
        var runic = registerBlock("runic_block", properties -> new RunicBlock(properties) {
            @Override
            public BlockState getStateForPlacement(BlockPlaceContext context) {
                return defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace());
            }

            @Override
            protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                  Player player, InteractionHand hand, BlockHitResult hit) {
                if (hand != InteractionHand.MAIN_HAND || !stack.is(sack)) {
                    return super.useItemOn(stack, state, level, pos, player, hand, hit);
                }
                if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
                    if (!server.mayInteract(user, pos) || server.getBlockState(pos) != state
                            || !server.setBlockAndUpdate(pos, activatedRunic.defaultBlockState())) {
                        return InteractionResult.FAIL;
                    }
                    if (user.gameMode.getGameModeForPlayer() != GameType.CREATIVE) stack.shrink(1);
                    // The source plays the cue for the activating player, not the surrounding world.
                    user.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.CONDUIT_ACTIVATE),
                            SoundSource.PLAYERS, user.getX(), user.getY(), user.getZ(), 1.0F, 1.0F, server.getRandom().nextLong()));
                }
                return InteractionResult.SUCCESS_SERVER;
            }

            @Override
            public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                                      BlockEntity blockEntity, ItemStack tool) {
                super.playerDestroy(level, player, pos, state, blockEntity, tool);
                dropScriptedPickaxeSelf(level, player, pos, this, tool);
            }
        }, BlockBehaviour.Properties.of().strength(6.63F * 2F / 3F, 6.63F).sound(SoundType.STONE),
                new Item.Properties().useBlockDescriptionPrefix());
        var building = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("building_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(building).register(output -> output.accept(runic));
        registerBlock("ritual_fountain", properties -> new RitualFountainBlock(properties, runic, activatedRunic),
                BlockBehaviour.Properties.of().noOcclusion()
                        .strength(6.63F * 2F / 3F, 6.63F).sound(SoundType.STONE)
                        .mapColor(MapColor.TERRACOTTA_PURPLE).lightLevel(RitualFountainBlock::lightLevel),
                new Item.Properties().useBlockDescriptionPrefix());

        registerBlock("runic_block_cloth", RunicBlock.Cloth::new, BlockBehaviour.Properties.of()
                        .strength(6.63F * 2F / 3F, 6.63F).sound(SoundType.STONE),
                new Item.Properties().useBlockDescriptionPrefix());
        registerBlock("mossy_rocks", stoneProperties());
        registerBlock("rocks", stoneProperties());
        registerBlock("plasmatic_bricks", stoneProperties());
        var slabDescription = "block.vampirebiomes_slabs.plasmatic_bricks_slab";
        registerBlock("plasmatic_bricks_slab", SlabBlock::new, stoneProperties().overrideDescription(slabDescription),
                new Item.Properties().overrideDescription(slabDescription));
        registerWall("rocks_wall");
        registerWall("mossy_rocks_wall");
        registerWall("plasmatic_bricks_wall");
        registerBlock("skull_block", properties -> new Block(properties) {
            @Override
            public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
                super.setPlacedBy(level, pos, state, placer, stack);
                ProfaneGround.scheduleCoverCheck(level, pos, state, placer);
            }
        }, BlockBehaviour.Properties.of().strength(0.65F).sound(SoundType.GRAVEL).mapColor(MapColor.TERRACOTTA_LIGHT_GRAY),
                new Item.Properties().useBlockDescriptionPrefix());
        var torchiereDescription = "block.vampirebiomes.torchiere";
        registerBlock("torchiere", TorchiereBlock::new, BlockBehaviour.Properties.of()
                        .strength(0F).noOcclusion().lightLevel(state -> 14).mapColor(MapColor.TERRACOTTA_YELLOW)
                        .overrideDescription(torchiereDescription),
                new Item.Properties().overrideDescription(torchiereDescription));
        var potDescription = "block.vampirebiomes.pot";
        registerBlock("pot", DecorativePotBlock::new, BlockBehaviour.Properties.of()
                        .strength(0.5F).noOcclusion().mapColor(MapColor.TERRACOTTA_BROWN)
                        .overrideDescription(potDescription),
                new Item.Properties().overrideDescription(potDescription));
        for (var name : new String[] {"profane_chest", "dead_chest", "plasmatic_chest"}) {
            var chestDescription = "block.vampirebiomes." + name;
            var chest = registerBlock(name, ProfaneChestBlock::new, BlockBehaviour.Properties.of()
                            .strength(2.5F).sound(SoundType.WOOD).noOcclusion().mapColor(MapColor.TERRACOTTA_RED)
                            .overrideDescription(chestDescription),
                    new Item.Properties().overrideDescription(chestDescription));
            ProfaneChestBlock.registerEntityType(chest);
        }
        registerBlock("ritual_altar", RitualAltarBlock::new, BlockBehaviour.Properties.of().noOcclusion());
        var flyingBatScroll = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(NAMESPACE, "ritual_scroll_flying_bat"));
        var flyingBatDescription = Component.translatable("bg_vampirebiome.flying_bat.desc")
                .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false));
        var flyingBatLore = new ItemLore(List.of(flyingBatDescription));
        Registry.register(BuiltInRegistries.ITEM, flyingBatScroll,
                new Item(new Item.Properties().setId(flyingBatScroll).stacksTo(1)
                        .component(DataComponents.LORE, flyingBatLore)));
        var cursedBricks = registerBlock("cursed_bricks", Block::new, stoneProperties(),
                new Item.Properties().useBlockDescriptionPrefix());
        registerBlock("skull_with_candle", SkullWithCandleBlock::new, BlockBehaviour.Properties.of().noOcclusion());
        registerBlock("gothic_candlestick", GothicCandlestickBlock::new,
                BlockBehaviour.Properties.of().strength(0.1F, 0.1F).noOcclusion().noLootTable(),
                new Item.Properties().stacksTo(64));
        var boneRibs = registerBlock("bone_ribs", BoneRibsBlock::new, BlockBehaviour.Properties.of()
                        .strength(0.1F, 0.1F).noOcclusion(),
                new Item.Properties().stacksTo(64));
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            // Fabric 26.3 fires AFTER on successful removal, before mineBlock wears the held tool.
            // Bone Ribs uses main.js:12327's pickaxe item-tag rule, not a native harvest requirement.
            if ((state.is(cursedBricks) || state.is(boneRibs))
                    && level instanceof ServerLevel server && player instanceof ServerPlayer user) {
                dropScriptedPickaxeSelf(server, user, pos, state.getBlock(), user.getMainHandItem());
            }
        });
        for (String name : List.of("dead_trapdoor", "profane_trapdoor", "plasmatic_trapdoor")) {
            registerBlock(name, NativeTrapdoorFamily::new, BlockBehaviour.Properties.of(),
                    NativeTrapdoorFamily.itemProperties());
        }
        for (String flower : List.of("dead_flower", "midnight_flower")) {
            registerBlock(flower, NativeUnderstoryFlowers::new,
                    BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        }
        registerBlock("despair_flower", DespairFlowerBlock::new,
                BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        registerBlock("lost_plant", NativePlasmaticFlora::lost,
                BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        registerBlock("tear_plant", NativePlasmaticFlora::tear,
                BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        registerBlock("red_spider_lilly", NativeSpiderLillyBlock::new,
                BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        registerBlock("eye_tall_plant", properties -> new NativeAnimatedTallPlantFamily(properties, false),
                BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        registerBlock("soul_plant", properties -> new NativeAnimatedTallPlantFamily(properties, true),
                BlockBehaviour.Properties.of().sound(SoundType.GRASS), new Item.Properties().stacksTo(64));
        for (String name : List.of("dead_tall_grass", "profane_tall_grass")) {
            var description = "block.vampirebiomes_tall_grass." + name;
            registerBlock(name, TallGrassFamilyBlock::new, BlockBehaviour.Properties.of()
                            .sound(SoundType.GRASS).noLootTable().overrideDescription(description),
                    new Item.Properties().stacksTo(64).overrideDescription(description));
        }
        for (String name : List.of("dead_door", "profane_door", "plasmatic_door")) {
            registerBlock(name, NativeWoodDoorFamily::new, BlockBehaviour.Properties.ofLegacyCopy(Blocks.OAK_DOOR),
                    NativeWoodDoorFamily.itemProperties());
        }
        for (String name : List.of("aged_bookshelf", "old_bookshelf")) {
            var bookshelf = registerBlock(name, DecorativeBookshelfBlock::new, BlockBehaviour.Properties.of()
                            .strength(1.975F, 3F).sound(SoundType.WOOD).ignitedByLava(),
                    new Item.Properties().useBlockDescriptionPrefix()
                            .cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_BLOCKS)); // 15 seconds in a regular furnace.
            // Bedrock only enables flammability. Use the same Java oak fire rates as Dead Planks.
            FlammableBlockRegistry.getDefaultInstance().add(bookshelf, 5, 20);
        }
    }

    private static void dropScriptedPickaxeSelf(ServerLevel level, ServerPlayer player, BlockPos pos,
                                                Block block, ItemStack tool) {
        // Both callers supply the pre-break tool; popResource honors block drops.
        if (player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && tool.is(ItemTags.PICKAXES)) {
            var silkTouch = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.SILK_TOUCH);
            if (EnchantmentHelper.getItemEnchantmentLevel(silkTouch, tool) == 0) {
                Block.popResource(level, pos, new ItemStack(block.asItem()));
            }
        }
    }

    private static final class DecorativePotBlock extends Block {
        private static final VoxelShape SHAPE = box(2, 0, 2, 14, 12, 14);

        private DecorativePotBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }
    }

    private static final class TorchiereBlock extends Block {
        private static final VoxelShape SHAPE = box(5, 0, 5, 11, 16, 11);

        private TorchiereBlock(Properties properties) {
            super(properties);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return context.getClickedFace() == Direction.UP
                    && !context.getLevel().getBlockState(context.getClickedPos().below()).is(this)
                    ? defaultBlockState() : null;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        protected int getLightDampening(BlockState state) {
            return 0;
        }
    }

    private static void registerWall(String name) {
        var description = "block.vampirebiomes." + name;
        registerBlock(name, WallBlock::new, stoneProperties().overrideDescription(description),
                new Item.Properties().overrideDescription(description));
    }

    private static BlockBehaviour.Properties stoneProperties() {
        return BlockBehaviour.Properties.of().strength(1.9F, 6.63F).sound(SoundType.STONE)
                .mapColor(MapColor.TERRACOTTA_GRAY).instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops();
    }

    private static void registerMaterial(String name) {
        var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NAMESPACE, name));
        Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(64)));
    }

    private static void registerPlasmaSword() {
        var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NAMESPACE, "plasma_sword"));
        var repairItems = TagKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(NAMESPACE, "plasma_sword_repair_materials"));
        // Durability sets the native stack limit to one.
        var sword = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)
                .durability(500).enchantable(15).repairable(repairItems)
                .attributes(ItemAttributeModifiers.builder()
                        .add(Attributes.ATTACK_DAMAGE,
                                new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 6.0, AttributeModifier.Operation.ADD_VALUE),
                                EquipmentSlotGroup.MAINHAND)
                        .build())));
        var combat = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("combat"));
        CreativeModeTabEvents.modifyOutputEvent(combat).register(output -> output.accept(sword));
    }

    private static void registerPlasmaBottle() {
        var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NAMESPACE, "plasma_bottle"));
        Registry.register(BuiltInRegistries.ITEM, key, PortGameplay.plasmaFood(new Item.Properties().setId(key)
                .stacksTo(1)
                .food(new FoodProperties.Builder().alwaysEdible().build(),
                        Consumables.defaultDrink().consumeSeconds(2.0F).build())
                .component(DataComponents.USE_EFFECTS, new UseEffects(false, true, 0.5F))
                .usingConvertsTo(Items.GLASS_BOTTLE), 4));
    }

    private static Item registerPlasmaSack() {
        var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NAMESPACE, "plasma_sack"));
        var sack = Registry.register(BuiltInRegistries.ITEM, key, PortGameplay.plasmaFood(new Item.Properties().setId(key)
                .stacksTo(1)
                .food(new FoodProperties.Builder().alwaysEdible().build(),
                        Consumables.defaultFood().consumeSeconds(2.0F).build())
                .component(DataComponents.USE_EFFECTS, new UseEffects(false, true, 0.5F))
                .usingConvertsTo(Items.BUNDLE), 8));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> output.accept(sack));
        return sack;
    }

    private static void registerBlock(String name, BlockBehaviour.Properties properties) {
        registerBlock(name, Block::new, properties, new Item.Properties().useBlockDescriptionPrefix());
    }

    private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory,
                                      BlockBehaviour.Properties properties, Item.Properties itemProperties) {
        var id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
        var block = registerBlock(id, factory, properties);
        // Fabric Registry Sync indexes block states and tracks the matching BlockItem.
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, itemProperties.setId(itemKey)));
        return block;
    }

    private static Block registerBlock(String name, Function<BlockBehaviour.Properties, Block> factory,
                                      BlockBehaviour.Properties properties) {
        return registerBlock(Identifier.fromNamespaceAndPath(NAMESPACE, name), factory, properties);
    }

    private static Block registerBlock(Identifier id, Function<BlockBehaviour.Properties, Block> factory,
                                      BlockBehaviour.Properties properties) {
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        return Registry.register(BuiltInRegistries.BLOCK, blockKey, factory.apply(properties.setId(blockKey)));
    }
}
