package com.vampirebiomes.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin {
    @Unique
    private static final Identifier vampirebiomes$plasmaSword = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_sword");
    @Unique
    private static final Identifier vampirebiomes$plasmaDrop = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop");

    // Both int Math.min calls are in the native material-repair branch, before and during consumption.
    @ModifyArg(method = "createResult", at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"),
            index = 1, require = 2, allow = 2)
    private int vampirebiomes$plasmaSwordRepairAmount(int vanillaAmount) {
        var menu = (AnvilMenu) (Object) this;
        ItemStack input = menu.getSlot(AnvilMenu.INPUT_SLOT).getItem();
        ItemStack material = menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem();
        return vampirebiomes$plasmaSword.equals(BuiltInRegistries.ITEM.getKey(input.getItem()))
                && vampirebiomes$plasmaDrop.equals(BuiltInRegistries.ITEM.getKey(material.getItem())) ? 50 : vanillaAmount;
    }
}
