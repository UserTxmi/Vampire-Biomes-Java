package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;

public final class PlasmaSwordTests implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_plasma_sword_base"), PlasmaSwordTests::base);
    }

    private static void base(GameTestHelper test) {
        var id = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_sword");
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        var stack = new ItemStack(item);
        test.assertValueEqual(stack.getMaxStackSize(), 1, "Plasma Sword stack limit");
        test.assertTrue(stack.isDamageableItem(), "Plasma Sword must be damageable");
        test.assertValueEqual(stack.getMaxDamage(), 500, "Plasma Sword maximum durability");
        var enchantable = stack.get(DataComponents.ENCHANTABLE);
        test.assertTrue(enchantable != null, "Plasma Sword is missing its enchantability component");
        test.assertValueEqual(enchantable.value(), 15, "Plasma Sword enchantability");
        test.assertTrue(stack.is(ItemTags.SWORDS), "Plasma Sword must be in the native swords tag");
        test.succeed();
    }
}
