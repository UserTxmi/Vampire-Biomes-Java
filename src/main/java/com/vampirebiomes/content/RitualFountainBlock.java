package com.vampirebiomes.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.phys.BlockHitResult;

final class RitualFountainBlock extends Block {
    private static final int CAPACITY = 4;
    // Source lookup rotates (3, 0, 3) by successive positive quarter turns in XZ.
    private static final Vec3i[] CORNER_OFFSETS = {
            new Vec3i(3, 0, 3), new Vec3i(-3, 0, 3), new Vec3i(-3, 0, -3), new Vec3i(3, 0, -3)
    };
    private static final IntegerProperty LIQUID_LEVEL = IntegerProperty.create("liquid_level", 0, CAPACITY);
    private static final BooleanProperty HALF_LEVEL = BooleanProperty.create("half_level");
    private static final Identifier PLASMA_BOTTLE = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_bottle");
    private static final Identifier PLASMA_SACK = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_sack");
    private static final Identifier PLASMA_DROP = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop");

    private final Block runic;
    private final Block activatedRunic;

    RitualFountainBlock(Properties properties, Block runic, Block activatedRunic) {
        super(properties);
        this.runic = runic;
        this.activatedRunic = activatedRunic;
        registerDefaultState(defaultBlockState().setValue(LIQUID_LEVEL, 0).setValue(HALF_LEVEL, false));
    }

    static int lightLevel(BlockState state) {
        return 3 * state.getValue(LIQUID_LEVEL);
    }

    @Override
    protected int getLightDampening(BlockState state) {
        // Keep the pre-fix light blocking despite disabling render occlusion.
        return LightEngine.MAX_LEVEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIQUID_LEVEL, HALF_LEVEL);
    }

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        int liquid = state.getValue(LIQUID_LEVEL);
        if (liquid > 0 && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL) {
            var plasma = BuiltInRegistries.ITEM.getOptional(PLASMA_DROP).orElseThrow();
            popResource(level, pos, new ItemStack(plasma, 2 * liquid));
        }
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                         Player player, InteractionHand hand, BlockHitResult hit) {
        var itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        boolean sack = PLASMA_SACK.equals(itemId);
        if (hand != InteractionHand.MAIN_HAND || (!sack && !PLASMA_BOTTLE.equals(itemId))) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        int liquid = state.getValue(LIQUID_LEVEL);
        if (liquid >= CAPACITY || !player.getAbilities().mayBuild) {
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel server) {
            if (!server.mayInteract(player, pos) || server.getBlockState(pos) != state) {
                return InteractionResult.FAIL;
            }
            boolean half = state.getValue(HALF_LEVEL);
            var filled = sack ? state.setValue(LIQUID_LEVEL, liquid + 1)
                    : state.setValue(LIQUID_LEVEL, liquid + (half ? 1 : 0)).setValue(HALF_LEVEL, !half);
            if (!server.setBlockAndUpdate(pos, filled)) {
                return InteractionResult.FAIL;
            }
            var remainder = new ItemStack(sack ? Items.BUNDLE : Items.GLASS_BOTTLE);
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, remainder));
            if (filled.getValue(LIQUID_LEVEL) == CAPACITY) {
                var activated = activatedRunic.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);
                for (int depth = 1; depth <= 2; depth++) {
                    var below = pos.below(depth);
                    if (server.getBlockState(below).is(runic)) {
                        server.setBlockAndUpdate(below, activated);
                    }
                }
                activateNearbyAltar(server, pos, player);
            }
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    private void activateNearbyAltar(ServerLevel level, BlockPos fountainPos, Player player) {
        for (var offset : CORNER_OFFSETS) {
            var altarPos = fountainPos.offset(offset);
            if (!level.hasChunkAt(altarPos)) continue;
            var altar = level.getBlockState(altarPos);
            if (!RitualAltarBlock.hasScroll(altar)) continue;
            for (var corner : CORNER_OFFSETS) {
                var cornerPos = altarPos.offset(corner);
                if (!level.hasChunkAt(cornerPos)) return;
                var fountain = level.getBlockState(cornerPos);
                if (!fountain.is(this) || fountain.getValue(LIQUID_LEVEL) != CAPACITY) return;
            }
            // The first altar with a scroll owns the decision, even when it is already accepting.
            RitualAltarBlock.enableOffers(level, altarPos, altar, player);
            return;
        }
    }
}
