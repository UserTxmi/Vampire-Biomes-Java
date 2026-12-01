package com.vampirebiomes.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.BlockHitResult;

final class SkullWithCandleBlock extends Block {
    private static final BooleanProperty IS_LIT = BooleanProperty.create("is_lit");

    SkullWithCandleBlock(Properties properties) {
        super(properties.lightLevel(state -> state.getValue(IS_LIT) ? 15 : 0));
        registerDefaultState(defaultBlockState().setValue(IS_LIT, false));
    }

    @Override
    protected int getLightDampening(BlockState state) {
        // Keep the pre-fix light blocking despite disabling render occlusion.
        return LightEngine.MAX_LEVEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, IS_LIT);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand == InteractionHand.MAIN_HAND && stack.is(Items.FLINT_AND_STEEL)) {
            if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
                if (!server.mayInteract(user, pos) || server.getBlockState(pos) != state
                        || (!user.mayBuild() && !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(server, pos, false)))
                        || (!state.getValue(IS_LIT) && !server.setBlockAndUpdate(pos, state.setValue(IS_LIT, true)))) {
                    // FAIL from the block hook can still fall through to the item's useOn.
                    return InteractionResult.CONSUME;
                }
                stack.hurtAndBreak(1, user, hand);
            }
            return InteractionResult.SUCCESS_SERVER;
        }
        if (hand != InteractionHand.MAIN_HAND || !stack.isEmpty() || !state.getValue(IS_LIT)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
            if (!server.mayInteract(user, pos) || server.getBlockState(pos) != state
                    || !server.setBlockAndUpdate(pos, state.setValue(IS_LIT, false))) {
                return InteractionResult.FAIL;
            }
            user.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.CANDLE_EXTINGUISH),
                    SoundSource.PLAYERS, user.getX(), user.getY(), user.getZ(), 1.0F, 1.0F, server.getRandom().nextLong()));
        }
        return InteractionResult.SUCCESS_SERVER;
    }
}
