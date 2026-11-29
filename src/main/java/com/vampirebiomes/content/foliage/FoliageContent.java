package com.vampirebiomes.content.foliage;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.MapColor;

public final class FoliageContent implements ModInitializer {
    @Override
    public void onInitialize() {
        var profane = register("profane_leaves", MapColor.TERRACOTTA_RED);
        var scary = register("scary_profane_leaves", MapColor.TERRACOTTA_BLACK);
        var dead = register("dead_leaves", MapColor.TERRACOTTA_BROWN);
        ResourceKey<CreativeModeTab> natural = ResourceKey.create(Registries.CREATIVE_MODE_TAB,
                Identifier.withDefaultNamespace("natural_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(natural).register(output -> {
            output.accept(profane);
            output.accept(scary);
            output.accept(dead);
        });
    }

    private static Block register(String name, MapColor color) {
        var description = "block.vampirebiomes_foliage." + name;
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        var block = Registry.register(BuiltInRegistries.BLOCK, blockKey,
                new ProfaneLeavesBlock(ProfaneLeavesBlock.properties(color).setId(blockKey)
                        .overrideDescription(description)));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).overrideDescription(description)));
        return block;
    }
}
