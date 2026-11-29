package com.vampirebiomes.content.logs;

import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

public final class LogContent implements ModInitializer {
    @Override
    public void onInitialize() {
        registerPair("dead");
        registerPair("profane");
        var deadPlanks = registerPlanks("dead_planks");
        var profanePlanks = registerPlanks("profane_planks");
        registerPlanks("chiseled_dead_planks");
        registerPlankShapes("dead_planks", deadPlanks);
        registerPlankShapes("profane_planks", profanePlanks);
    }

    private static Block registerPlanks(String name) {
        var planks = register(name, Blocks.OAK_PLANKS, properties -> new Block(properties.strength(1.975F, 3F)),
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
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var description = "block.vampirebiomes_logs." + name;
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        var properties = Block.Properties.ofLegacyCopy(template).setId(blockKey).overrideDescription(description);
        var block = Registry.register(BuiltInRegistries.BLOCK, blockKey, createBlock.apply(properties));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        var item = Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).overrideDescription(description)));
        var tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace(tabName));
        CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> output.accept(item));
        return block;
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
