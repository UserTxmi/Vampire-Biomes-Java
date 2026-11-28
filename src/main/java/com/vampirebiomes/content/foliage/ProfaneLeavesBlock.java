package com.vampirebiomes.content.foliage;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;

public final class ProfaneLeavesBlock extends Block {
    private static final BooleanProperty PERSISTENT = BooleanProperty.create("persistent_bit");
    private static final BooleanProperty PLACED = BooleanProperty.create("placed");
    private static final BooleanProperty UPDATED = BooleanProperty.create("updated_bit");
    // Bedrock's DECAY_MAX_DISTANCE is 4, but distances >= 4 are never enqueued.
    private static final int MAX_SUPPORT_STEPS = 3;
    private static final Direction[] FACES = Direction.values();
    private static final TagKey<Block> CUSTOM_LOGS = sourceTag("custom_logs");
    private static final TagKey<Block> CUSTOM_WOODS = sourceTag("custom_woods");
    private static final Set<Block> VANILLA_LOGS = Set.of(
            Blocks.OAK_LOG, Blocks.STRIPPED_OAK_LOG, Blocks.SPRUCE_LOG, Blocks.STRIPPED_SPRUCE_LOG,
            Blocks.BIRCH_LOG, Blocks.STRIPPED_BIRCH_LOG, Blocks.JUNGLE_LOG, Blocks.STRIPPED_JUNGLE_LOG,
            Blocks.ACACIA_LOG, Blocks.STRIPPED_ACACIA_LOG, Blocks.DARK_OAK_LOG, Blocks.STRIPPED_DARK_OAK_LOG,
            Blocks.MANGROVE_LOG, Blocks.STRIPPED_MANGROVE_LOG, Blocks.CHERRY_LOG, Blocks.STRIPPED_CHERRY_LOG,
            Blocks.PALE_OAK_LOG, Blocks.STRIPPED_PALE_OAK_LOG, Blocks.CRIMSON_STEM, Blocks.STRIPPED_CRIMSON_STEM,
            Blocks.WARPED_STEM, Blocks.STRIPPED_WARPED_STEM);

    public ProfaneLeavesBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PERSISTENT, false).setValue(PLACED, false)
                .setValue(UPDATED, false));
    }

    public static Properties properties(MapColor color) {
        return Properties.of().mapColor(color).strength(0.2F, 0.2F).sound(SoundType.GRASS)
                .noOcclusion().randomTicks().isRedstoneConductor((state, level, pos) -> false)
                .isSuffocating((state, level, pos) -> false);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PERSISTENT, PLACED, UPDATED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = defaultBlockState();
        return context.getPlayer() == null ? state : state.setValue(PERSISTENT, true).setValue(PLACED, true);
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 1;
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction face) {
        // Cull only one face at each leaf-to-leaf boundary, leaving the reverse face visible through cutouts.
        return (face == Direction.UP || face == Direction.SOUTH || face == Direction.EAST)
                && (adjacent.getBlock() instanceof ProfaneLeavesBlock || adjacent.getBlock() instanceof LeavesBlock);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(UPDATED) && !state.getValue(PERSISTENT);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (isRandomlyTicking(state) && !hasSupport(level, pos)) {
            level.removeBlock(pos, false); // Bedrock's decay sets air directly, bypassing its loot handler.
        }
    }

    private static boolean hasSupport(ServerLevel level, BlockPos origin) {
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<SupportStep>();
        visited.add(origin);
        queue.add(new SupportStep(origin, 0));
        while (!queue.isEmpty()) {
            var current = queue.removeFirst();
            int steps = current.distance() + 1;
            for (var face : FACES) {
                var neighbor = current.pos().relative(face);
                if (level.isOutsideBuildHeight(neighbor) || !visited.add(neighbor)) {
                    continue;
                }
                if (!level.isLoaded(neighbor)) {
                    return true; // Defer decay until the possible support is loaded.
                }
                var state = level.getBlockState(neighbor);
                if (VANILLA_LOGS.contains(state.getBlock()) || isCustomSupport(state)) {
                    return true;
                }
                if (steps < MAX_SUPPORT_STEPS && state.getBlock() instanceof ProfaneLeavesBlock) {
                    queue.addLast(new SupportStep(neighbor, steps));
                }
            }
        }
        return false;
    }

    private static boolean isCustomSupport(BlockState state) {
        return state.is(CUSTOM_LOGS) || state.is(CUSTOM_WOODS);
    }

    private static TagKey<Block> sourceTag(String name) {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("bg_vampirebiome", name));
    }

    private record SupportStep(BlockPos pos, int distance) {
    }
}
