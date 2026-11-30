package com.vampirebiomes.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PistonBaseBlock.class)
abstract class PistonBaseBlockMixin {
    @Unique
    private static final Identifier vampirebiomes$clothRune = Identifier.fromNamespaceAndPath(
            "bg_vampirebiome", "runic_block_cloth");

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true, require = 1)
    private static void vampirebiomes$blockProtectedClothMovement(BlockState state, Level level, BlockPos pos,
            Direction movement, boolean allowDestroy, Direction pistonDirection, CallbackInfoReturnable<Boolean> result) {
        var block = state.getBlock();
        if (vampirebiomes$clothRune.equals(BuiltInRegistries.BLOCK.getKey(block))
                && block.getStateDefinition().getProperty("undestroyable") instanceof BooleanProperty protection
                && state.getValue(protection)) {
            result.setReturnValue(false);
        }
    }
}
