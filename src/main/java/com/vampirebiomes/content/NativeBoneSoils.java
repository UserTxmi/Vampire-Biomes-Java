package com.vampirebiomes.content;

import com.vampirebiomes.content.ground.ProfaneGround;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/** Dead Dirt with Bones. The existing Profane registration stays unchanged. */
public final class NativeBoneSoils extends Block {
    public NativeBoneSoils(Properties properties) {
        super(properties.mapColor(MapColor.TERRACOTTA_BROWN).sound(SoundType.GRAVEL)
                .strength(13F / 30F, 0.65F).noOcclusion().noLootTable());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        ProfaneGround.scheduleCoverCheck(level, pos, state, placer);
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 4;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        var stack = player.getMainHandItem();
        int ticks = switch (stack.getItem()) {
            case Item shovel when shovel == Items.STONE_SHOVEL -> 3;
            case Item shovel when shovel == Items.WOODEN_SHOVEL || shovel == Items.IRON_SHOVEL
                    || shovel == Items.DIAMOND_SHOVEL || shovel == Items.NETHERITE_SHOVEL
                    || shovel == Items.GOLDEN_SHOVEL -> 4;
            default -> 0;
        };
        float nativeProgress = super.getDestroyProgress(state, player, level, pos);
        if (ticks == 0) return nativeProgress;
        // Match the existing Profane ground timing while retaining native situational modifiers.
        float baseSpeed = stack.getDestroySpeed(state);
        float efficiency = baseSpeed > 1F ? (float) player.getAttributeValue(Attributes.MINING_EFFICIENCY) : 0F;
        return nativeProgress / (baseSpeed + efficiency) * (13F / ticks + efficiency);
    }
}
