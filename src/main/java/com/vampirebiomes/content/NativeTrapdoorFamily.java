package com.vampirebiomes.content;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

/**
 * Shared native block for Dead, Profane and Plasmatic Trapdoors.
 * The blockstate resources map each Bedrock cardinal direction to its opposite Java facing.
 */
public final class NativeTrapdoorFamily extends TrapDoorBlock {
    public NativeTrapdoorFamily(Properties properties) {
        // Native wooden interaction supplies the open/close sounds. Keep native redstone and
        // waterlogging behavior; neither is a claim of parity with the Bedrock component.
        super(BlockSetType.OAK, properties.noOcclusion().strength(1.975F, 1.975F));
    }

    /** The three source trapdoor items burn for 15 seconds in a regular furnace. */
    public static Item.Properties itemProperties() {
        return new Item.Properties().stacksTo(64).cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_BLOCKS);
    }
}
