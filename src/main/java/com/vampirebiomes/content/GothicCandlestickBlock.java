package com.vampirebiomes.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.ticks.LevelChunkTicks;

final class GothicCandlestickBlock extends Block {
    private static final Identifier VAMPIRE_PATH = Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_path");
    private static final int MAX_AMOUNT = 3;
    private static final IntegerProperty AMOUNT = IntegerProperty.create("amount", 0, MAX_AMOUNT);
    private static final BooleanProperty IS_LIT = BooleanProperty.create("is_lit");
    private static final int PARTICLE_INTERVAL = 10;
    // Bedrock main.js PARTICLE_LOCATIONS2.up, in source order relative to block center.
    private static final Vec3 LEFT_WICK = new Vec3(-0.5, 0.8, -0.13);
    private static final Vec3 RIGHT_WICK = new Vec3(0.5, 0.8, -0.13);
    private static final Vec3[][] FLOOR_PARTICLES = {
            {new Vec3(0, 0.7, -0.13)},
            {LEFT_WICK, RIGHT_WICK},
            {LEFT_WICK, RIGHT_WICK, new Vec3(0, 0.85, -0.13)},
            {LEFT_WICK, RIGHT_WICK, new Vec3(0, 0.8, -0.63), new Vec3(0, 0.8, 0.38)},
    };

    // Derived, not measured in Bedrock: rotate its north box around the block
    // center, including the -0.9 px origin shift and 0.13 block translation.
    private static final double SHIFT = 0.9 + 0.13 * 16;
    private static final VoxelShape NORTH = floorBox(Direction.NORTH);
    private static final VoxelShape EAST = floorBox(Direction.EAST);
    private static final VoxelShape SOUTH = floorBox(Direction.SOUTH);
    private static final VoxelShape WEST = floorBox(Direction.WEST);

    GothicCandlestickBlock(Properties properties) {
        super(properties.lightLevel(state -> state.getValue(IS_LIT) ? 6 + 3 * state.getValue(AMOUNT) : 0));
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(AMOUNT, 0).setValue(IS_LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING, AMOUNT, IS_LIT);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                         Player player, InteractionHand hand, BlockHitResult hit) {
        if (hand == InteractionHand.MAIN_HAND && (stack.is(Items.FLINT_AND_STEEL) || stack.isEmpty())) {
            return changeLighting(stack, state, level, pos, player, hand);
        }
        if (!stack.is(asItem())) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        int amount = state.getValue(AMOUNT);
        if (hand != InteractionHand.MAIN_HAND || amount >= MAX_AMOUNT || !player.getAbilities().mayBuild) {
            return InteractionResult.FAIL;
        }
        if (level instanceof ServerLevel server) {
            if (!server.mayInteract(player, pos) || server.getBlockState(pos) != state
                    || !server.setBlockAndUpdate(pos, state.setValue(AMOUNT, amount + 1))) {
                return InteractionResult.FAIL;
            }
            stack.consume(1, player);
            server.playSound(null, pos, SoundEvents.CANDLE_PLACE, SoundSource.BLOCKS, 1, 1);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    private InteractionResult changeLighting(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                             Player player, InteractionHand hand) {
        boolean ignite = !stack.isEmpty();
        if (level instanceof ServerLevel server) {
            if (!server.mayInteract(player, pos) || server.getBlockState(pos) != state
                    || (state.getValue(IS_LIT) != ignite && !server.setBlockAndUpdate(pos, state.setValue(IS_LIT, ignite)))) {
                // Do not fall through to vanilla adjacent fire placement on rejection.
                return ignite ? InteractionResult.CONSUME : InteractionResult.FAIL;
            }
            if (ignite) {
                // The source requests one durability even when already lit and has
                // no Creative exemption. Keep native enchantment and break handling.
                stack.hurtAndBreak(1, server, null, broken -> player.onEquippedItemBroken(broken, hand.asEquipmentSlot()));
            }
            server.playSound(null, pos, ignite ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.CANDLE_EXTINGUISH,
                    SoundSource.BLOCKS, 1, 1);
        }
        return InteractionResult.SUCCESS_SERVER;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        // This slice intentionally has no non-UP placement mode.
        if (context.getClickedFace() != Direction.UP || !canSurvive(defaultBlockState(), context.getLevel(), context.getClickedPos())) {
            return null;
        }
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection());
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        var below = pos.below();
        var support = level.getBlockState(below);
        if (support.isAir() || support.liquid()) {
            return false;
        }
        var block = support.getBlock();
        // The original allows fence/wall tops and top/double slabs before
        // consulting its partial-block tags and lists.
        if (support.is(BlockTags.FENCES) || support.is(BlockTags.WALLS)
                || block instanceof FenceBlock || block instanceof WallBlock) {
            return true;
        }
        if (support.hasProperty(BlockStateProperties.SLAB_TYPE)) {
            return support.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.BOTTOM;
        }
        // Bedrock denies shulker boxes by ID, even when closed, but Vampire
        // Path is neither tagged partial nor in the denylist despite its height.
        if (block instanceof ShulkerBoxBlock) {
            return false;
        }
        if (VAMPIRE_PATH.equals(BuiltInRegistries.BLOCK.getKey(block))) {
            return true;
        }
        // Preserve the existing approximation for supports not mapped here.
        return support.isCollisionShapeFullBlock(level, below);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean movedByPiston) {
        super.onPlace(state, level, pos, previous, movedByPiston);
        if (level instanceof ServerLevel server && !previous.is(this)) {
            server.scheduleTick(pos, this, PARTICLE_INTERVAL);
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
                                     BlockPos pos, Direction direction, BlockPos neighborPos,
                                     BlockState neighborState, RandomSource random) {
        if (direction == Direction.DOWN && !canSurvive(state, level, pos)) {
            // This block has one pending native tick per position. Keep the
            // existing one-tick support check ahead of any later particle tick.
            if (level instanceof ServerLevel server && server.getChunkAt(pos).getBlockTicks() instanceof LevelChunkTicks<?> pending) {
                pending.removeIf(tick -> tick.type() == this && tick.pos().equals(pos));
            }
            ticks.scheduleTick(pos, this, 1);
        }
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!canSurvive(state, level, pos)) {
            level.removeBlock(pos, false);
            return;
        }
        if (state.getValue(IS_LIT)) {
            var center = Vec3.atCenterOf(pos);
            for (var offset : FLOOR_PARTICLES[state.getValue(AMOUNT)]) {
                var rotated = switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                    case NORTH -> offset;
                    case EAST -> new Vec3(-offset.z, offset.y, offset.x);
                    case SOUTH -> new Vec3(-offset.x, offset.y, -offset.z);
                    case WEST -> new Vec3(offset.z, offset.y, -offset.x);
                    default -> throw new IllegalStateException("Candlestick facing must be horizontal");
                };
                var origin = center.add(rotated);
                // Closest Java built-ins for Bedrock basic_flame_particle/basic_smoke_particle.
                level.sendParticles(ParticleTypes.FLAME, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
                level.sendParticles(ParticleTypes.SMOKE, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
            }
        }
        level.scheduleTick(pos, this, PARTICLE_INTERVAL);
    }

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        super.playerDestroy(level, player, pos, state, blockEntity, tool);
        if (player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL) {
            // Use the server mining controller's mode. The source listener ignores
            // pre-break tools and tile drops; Block.popResource would apply the gamerule.
            var drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    new ItemStack(asItem(), state.getValue(AMOUNT) + 1));
            drop.setDefaultPickUpDelay();
            level.addFreshEntity(drop);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> throw new IllegalStateException("Candlestick facing must be horizontal");
        };
    }

    private static VoxelShape floorBox(Direction facing) {
        double x = facing.getStepX() * SHIFT;
        double z = facing.getStepZ() * SHIFT;
        return box(3 + x, 0, 3 + z, 13 + x, 14, 13 + z);
    }
}
