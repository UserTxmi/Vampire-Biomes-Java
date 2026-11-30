package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public final class FlyingBatScrollTests implements ModInitializer {
    private static final Identifier SCROLL = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_scroll_flying_bat");

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_flying_bat_scroll_registration"),
                FlyingBatScrollTests::registration);
    }

    private static void registration(GameTestHelper test) {
        // BP/items/bg/scrolls/flying_bat.json declares this exact identifier and max_stack_size: 1.
        var item = BuiltInRegistries.ITEM.getOptional(SCROLL)
                .orElseThrow(() -> test.assertionException(SCROLL + " item not registered"));
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(item), SCROLL, "Flying Bat scroll registry ID");
        test.assertValueEqual(new ItemStack(item).getMaxStackSize(), 1, "Flying Bat scroll stack limit");
        test.succeed();
    }
}
