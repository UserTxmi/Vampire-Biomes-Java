package com.vampirebiomes.content.logs;

import com.vampirebiomes.content.NativeChiseledPlanks;
import com.vampirebiomes.content.NativeShortGrassFamily;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

public final class LogContent implements ModInitializer {
    @Override
    public void onInitialize() {
        registerPair("dead");
        registerPair("profane");
        registerPair("plasmatic");
        var nucleusFuel = ResourceKey.create(Registries.CONTEXT_INT_PROVIDER,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_nucleus_burn_time"));
        var nucleus = register("plasmatic_nucleus", Blocks.OAK_LOG, properties -> new RotatedPillarBlock(
                properties.mapColor(MapColor.TERRACOTTA_PURPLE).strength(1.975F)), "natural_blocks",
                new Item.Properties().cookingFuel(nucleusFuel), "block.bg_vampirebiome.plasmatic_nucleus");
        // Bedrock enables fire without giving rates; use the same Java oak rates as the other logs.
        FlammableBlockRegistry.getDefaultInstance().add(nucleus, 5, 5);
        var deadPlanks = registerPlanks("dead_planks");
        var profanePlanks = registerPlanks("profane_planks");
        registerPlanks("chiseled_dead_planks", NativeChiseledPlanks::new);
        registerPlankShapes("dead_planks", deadPlanks);
        registerPlankShapes("profane_planks", profanePlanks);
        registerFencePair("dead_planks");
        registerFencePair("profane_planks");

        var plasmaticPlanks = registerPlanks("plasmatic_planks");
        registerPlankShapes("plasmatic_planks", plasmaticPlanks);
        registerFencePair("plasmatic_planks");

        registerBranch("dead_branch");
        registerBranch("profane_branch");
        registerBranch("plasmatic_branch");
        register("dead_side_flower", Blocks.POPPY, properties -> new DeadSideFlowerBlock(
                properties.mapColor(MapColor.TERRACOTTA_BROWN).noCollision().noOcclusion().strength(0F)));
        register("profane_vine", Blocks.VINE, properties -> new ProfaneVineBlock(
                properties.mapColor(MapColor.TERRACOTTA_RED).noCollision().noOcclusion().replaceable().strength(0.5F)));
        registerSapling("profane_sapling", ProfaneTreeGrowth.Family.PROFANE);
        registerSapling("dead_sapling", ProfaneTreeGrowth.Family.DEAD);
        register("profane_short_grass", Blocks.SHORT_GRASS, NativeShortGrassFamily::profane);
        register("dead_short_grass", Blocks.SHORT_GRASS, NativeShortGrassFamily::dead, "natural_blocks",
                new Item.Properties(), "block.vampirebiomes_logs.dead_short_grass", "item.bg_vampirebiome.dead_short_grass");
        // The archive gives both Long Grass blocks the same one-cell rules as Short Grass.
        register("profane_long_grass", Blocks.SHORT_GRASS, NativeShortGrassFamily::profane);
        register("dead_long_grass", Blocks.SHORT_GRASS, NativeShortGrassFamily::dead);
        registerSoilPlant("profane_bush", MapColor.TERRACOTTA_RED);
        registerSoilPlant("messy_profane_bush", MapColor.TERRACOTTA_RED);
        var darkMushroom = registerSoilPlant("dark_mushroom", MapColor.TERRACOTTA_BLACK);
        registerPottedPlant("dark_mushroom", darkMushroom);
    }

    private static Block registerSoilPlant(String name, MapColor color) {
        return register(name, Blocks.SHORT_GRASS, properties -> new SoilPlantBlock(properties
                .mapColor(color).noCollision().noOcclusion().replaceable().strength(0F)
                .pushReaction(PushReaction.POPPED)));
    }

    private static void registerSapling(String name, ProfaneTreeGrowth.Family family) {
        var sapling = register(name, Blocks.OAK_SAPLING,
                properties -> new ProfaneSaplingBlock(properties.noCollision().noOcclusion().strength(0F).randomTicks(),
                        family));
        registerPottedPlant(name, sapling);
    }

    private static void registerPottedPlant(String name, Block plant) {
        var potName = "potted_" + name;
        var potId = Identifier.fromNamespaceAndPath("bg_vampirebiome", potName);
        registerBlock(potId, "block.vampirebiomes_pots." + potName, Blocks.POTTED_OAK_SAPLING,
                properties -> new FlowerPotBlock(plant, properties));
    }

    private static void registerBranch(String name) {
        var fuel = ResourceKey.create(Registries.CONTEXT_INT_PROVIDER,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "branch_burn_time"));
        var branch = register(name, Blocks.OAK_LOG,
                properties -> new BranchBlock(properties.mapColor(MapColor.WOOD).noOcclusion()), "natural_blocks",
                new Item.Properties().cookingFuel(fuel));
        FlammableBlockRegistry.getDefaultInstance().add(branch, 5, 5);
    }

    private static Block registerPlanks(String name) {
        return registerPlanks(name, Block::new);
    }

    private static Block registerPlanks(String name, Function<Block.Properties, Block> createBlock) {
        var planks = register(name, Blocks.OAK_PLANKS, properties -> createBlock.apply(properties.strength(1.975F, 3F)),
                "building_blocks");
        // The source gives no fire rates; use Java oak planks' rates.
        FlammableBlockRegistry.getDefaultInstance().add(planks, 5, 20);
        return planks;
    }

    private static void registerPlankShapes(String name, Block planks) {
        var slab = register(name + "_slab", planks, properties -> new SlabBlock(properties.strength(1.975F)),
                "building_blocks");
        var stair = register(name + "_stair", planks,
                properties -> new StairBlock(planks.defaultBlockState(), properties.strength(1.975F)) {},
                "building_blocks");
        var flammability = FlammableBlockRegistry.getDefaultInstance();
        flammability.add(slab, 5, 20);
        flammability.add(stair, 5, 20);
    }

    private static void registerFencePair(String name) {
        var fence = register(name + "_fence", Blocks.OAK_FENCE,
                properties -> new FenceBlock(properties.destroyTime(1.975F)), "building_blocks");
        var gate = register(name + "_fence_gate", Blocks.OAK_FENCE_GATE,
                properties -> new WaterloggedFenceGateBlock(properties.destroyTime(1.975F)), "building_blocks");
        var flammability = FlammableBlockRegistry.getDefaultInstance();
        flammability.add(fence, 5, 20);
        flammability.add(gate, 5, 20);
    }

    private static void registerPair(String family) {
        var name = family + "_log";
        var stripped = register("stripped_" + name, Blocks.STRIPPED_OAK_LOG, RotatedPillarBlock::new);
        register(name, Blocks.OAK_LOG, properties -> new StrippableLogBlock(properties, stripped));

        var woodName = family + "_wood";
        var strippedWood = register("stripped_" + woodName, Blocks.STRIPPED_OAK_WOOD,
                properties -> new RotatedPillarBlock(properties.strength(1.975F)));
        var wood = register(woodName, Blocks.OAK_WOOD,
                properties -> new StrippableLogBlock(properties.strength(1.975F), strippedWood));
        var flammability = FlammableBlockRegistry.getDefaultInstance();
        // The source enables fire without specifying rates; use vanilla oak wood's rates.
        flammability.add(wood, 5, 5);
        flammability.add(strippedWood, 5, 5);
    }

    private static Block register(String name, Block template, Function<Block.Properties, Block> createBlock) {
        return register(name, template, createBlock, "natural_blocks");
    }

    private static Block register(String name, Block template, Function<Block.Properties, Block> createBlock,
                                  String tabName) {
        return register(name, template, createBlock, tabName, new Item.Properties());
    }

    private static Block register(String name, Block template, Function<Block.Properties, Block> createBlock,
                                  String tabName, Item.Properties itemProperties) {
        return register(name, template, createBlock, tabName, itemProperties, "block.vampirebiomes_logs." + name);
    }

    private static Block register(String name, Block template, Function<Block.Properties, Block> createBlock,
                                  String tabName, Item.Properties itemProperties, String description) {
        return register(name, template, createBlock, tabName, itemProperties, description, description);
    }

    private static Block register(String name, Block template, Function<Block.Properties, Block> createBlock,
                                  String tabName, Item.Properties itemProperties, String blockDescription,
                                  String itemDescription) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var block = registerBlock(id, blockDescription, template, createBlock);
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        var item = Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, itemProperties.setId(itemKey).overrideDescription(itemDescription)));
        var tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace(tabName));
        CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> output.accept(item));
        return block;
    }

    private static Block registerBlock(Identifier id, String description, Block template,
                                       Function<Block.Properties, Block> createBlock) {
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        var properties = Block.Properties.ofLegacyCopy(template).setId(blockKey).overrideDescription(description);
        return Registry.register(BuiltInRegistries.BLOCK, blockKey, createBlock.apply(properties));
    }

    private static final class WaterloggedFenceGateBlock extends FenceGateBlock implements SimpleWaterloggedBlock {
        private WaterloggedFenceGateBlock(Properties properties) {
            super(WoodType.OAK, properties);
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(BlockStateProperties.WATERLOGGED);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return super.getStateForPlacement(context).setValue(BlockStateProperties.WATERLOGGED,
                    context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER);
        }

        @Override
        protected FluidState getFluidState(BlockState state) {
            return state.getValue(BlockStateProperties.WATERLOGGED)
                    ? Fluids.WATER.getSource(false) : super.getFluidState(state);
        }

        @Override
        protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                         BlockPos pos, Direction direction, BlockPos neighborPos,
                                         BlockState neighborState, RandomSource random) {
            if (state.getValue(BlockStateProperties.WATERLOGGED)) {
                ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            }
            return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
        }
    }

    private static final class StrippableLogBlock extends RotatedPillarBlock {
        private final Block stripped;

        private StrippableLogBlock(Properties properties, Block stripped) {
            super(properties);
            this.stripped = stripped;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (!stack.is(ItemTags.AXES)) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            if (!player.getAbilities().mayBuild && !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(level, pos, false))) {
                return InteractionResult.PASS;
            }
            if (level instanceof ServerLevel server) {
                if (!server.mayInteract(player, pos) || server.getBlockState(pos) != state) {
                    return InteractionResult.FAIL;
                }
                var result = stripped.defaultBlockState().setValue(AXIS, state.getValue(AXIS));
                if (!server.setBlockAndUpdate(pos, result)) {
                    return InteractionResult.FAIL;
                }
                server.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 1F, 1F);
                server.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, result));
                stack.hurtAndBreak(1, player, hand);
            }
            return InteractionResult.SUCCESS_SERVER;
        }
    }
}
