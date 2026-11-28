package com.vampirebiomes.content.moss;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;

public final class HangingMossContent implements ModInitializer {
    @Override
    public void onInitialize() {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_hanging_moss");
        var description = "block.vampirebiomes_moss.dead_hanging_moss";
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        // Java uses a fixed map palette; this is the nearest base color to #54513D.
        var properties = Block.Properties.of().setId(blockKey).overrideDescription(description)
                .mapColor(MapColor.TERRACOTTA_CYAN).sound(SoundType.GRASS).instabreak().noCollision().noOcclusion();
        var moss = Registry.register(BuiltInRegistries.BLOCK, blockKey, new DeadHangingMossBlock(properties));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        var item = Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(moss, new Item.Properties().setId(itemKey).overrideDescription(description)));
        var natural = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("natural_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(natural).register(output -> output.accept(item));
        // The source checks the moss above the broken position, regardless of what was broken.
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> moss.makeTip(level, pos.above()));
    }
}
