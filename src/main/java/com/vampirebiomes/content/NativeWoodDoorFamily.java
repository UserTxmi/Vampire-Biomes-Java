package com.vampirebiomes.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

/**
 * Shared block implementation for dead_door, profane_door and plasmatic_door.
 * Redstone remains native Java behavior; the Bedrock door script has no redstone handler.
 */
public final class NativeWoodDoorFamily extends DoorBlock {
    public NativeWoodDoorFamily(Properties properties) {
        super(BlockSetType.OAK, properties.noOcclusion().strength(1.975F, 1.975F).noLootTable());
    }

    /** Item defaults for the three custom door IDs only: source fuel duration is 15 seconds. */
    public static Item.Properties itemProperties() {
        return new Item.Properties().useBlockDescriptionPrefix()
                .cookingFuel(ContextIntProviders.COOKING_TIME_WOOD_BLOCKS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = super.getStateForPlacement(context);
        if (state == null) {
            return null;
        }

        // Bedrock customDoors.getHingeState checks only the counterclockwise
        // neighbor and sets hinge_bit=true for an unflipped lower door there.
        // The verified physical mapping is false -> RIGHT, true -> LEFT.
        var neighborPos = context.getClickedPos().relative(state.getValue(FACING).getCounterClockWise());
        var neighbor = context.getLevel().getBlockState(neighborPos);
        return state.setValue(HINGE, isUnflippedLowerDoor(neighbor) ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
    }

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        // The source leaves the lower half to ordinary self-drop and suppresses the upper.
        // Native DoorBlock removes the counterpart; only the directly mined half calls here.
        if (player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL) {
            popResource(level, state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos,
                    new ItemStack(asItem()));
        }
    }

    private static boolean isUnflippedLowerDoor(BlockState state) {
        var block = state.getBlock();
        if (!(block instanceof DoorBlock) || state.getValue(HALF) != DoubleBlockHalf.LOWER) {
            return false;
        }
        if (block instanceof NativeWoodDoorFamily) {
            return state.getValue(HINGE) == DoorHingeSide.RIGHT;
        }
        // The source accepts vanilla doors; those have no namespaced hinge bit.
        return BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft");
    }
}
