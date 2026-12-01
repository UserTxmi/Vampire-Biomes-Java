package com.vampirebiomes.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class DecorativeBookshelfBlock extends Block {
    DecorativeBookshelfBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) {
            return;
        }
        var silkTouch = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH);
        if (EnchantmentHelper.getItemEnchantmentLevel(silkTouch, tool) == 0) {
            // The native spawn helper respects the block-drops gamerule.
            popResource(level, pos, new ItemStack(Items.BOOK, 3));
        }
    }

    @Override
    public void wasExploded(ServerLevel level, BlockPos pos, Explosion explosion) {
        // Bedrock rolls once per exploded shelf; popResource enforces block drops.
        if (level.getRandom().nextDouble() < 0.2) {
            popResource(level, pos, new ItemStack(Items.BOOK, 3));
        }
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 4;
    }
}
