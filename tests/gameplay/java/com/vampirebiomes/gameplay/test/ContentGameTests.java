package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public final class ContentGameTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "content_registration"),
                ContentGameTests::registration);
    }

    private static void registration(GameTestHelper test) {
        for (String name : new String[]{"elder_vampire_heart", "hunter_heart", "plasmatic_bone",
                "vampiric_heart", "villager_heart"}) {
            test.assertValueEqual(requireItem(test, id(name)).getDefaultInstance().getMaxStackSize(), 64, name);
        }
        checkBlock(test, "mossy_rocks", BlockTags.MINEABLE_WITH_PICKAXE);
        checkBlock(test, "rocks", BlockTags.MINEABLE_WITH_PICKAXE);
        checkBlock(test, "skull_block", BlockTags.MINEABLE_WITH_SHOVEL);
        test.succeed();
    }

    private static void checkBlock(GameTestHelper test, String name, TagKey<Block> tool) {
        Identifier id = id(name);
        Block block = BuiltInRegistries.BLOCK.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " block is not registered"));
        var state = block.defaultBlockState();
        test.assertValueEqual(Block.stateById(Block.getId(state)), state, name + " block state ID");
        test.assertValueEqual(block.asItem(), requireItem(test, id), name + " block-to-item mapping");
        test.assertTrue(state.is(tool), name + " is missing its mining tool tag");
    }

    private static Item requireItem(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item is not registered"));
    }

    private static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", name);
    }
}
