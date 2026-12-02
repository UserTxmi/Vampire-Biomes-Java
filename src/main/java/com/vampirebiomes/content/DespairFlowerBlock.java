package com.vampirebiomes.content;

import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;

/** The active Overworld proximity treatment in the source despairFlower.js. */
public final class DespairFlowerBlock extends NativeUnderstoryFlowers {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    private static final int INTERVAL = 10;
    private static final double RANGE_SQUARED = 1;
    private final Set<BlockPos> tracked = new HashSet<>();
    private ServerLevel trackedLevel;

    public DespairFlowerBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ACTIVE, true));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % INTERVAL == 0) {
                update(server.overworld());
            }
        });
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ACTIVE);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean piston) {
        super.onPlace(state, level, pos, previous, piston);
        if (level instanceof ServerLevel server && server == server.getServer().overworld() && !previous.is(this)) {
            trackLevel(server);
            tracked.add(pos.immutable());
        }
    }

    private void trackLevel(ServerLevel level) {
        if (trackedLevel != level) {
            tracked.clear();
            trackedLevel = level;
        }
    }

    private void update(ServerLevel level) {
        trackLevel(level);
        var players = level.players();
        // Discover pre-existing flowers around players without loading any chunk.
        var scan = new HashSet<BlockPos>();
        for (var player : players) {
            var center = player.blockPosition();
            for (var pos : BlockPos.betweenClosed(center.offset(-1, -1, -1), center.offset(1, 1, 1))) {
                if (!level.isOutsideBuildHeight(pos) && level.hasChunkAt(pos)) scan.add(pos.immutable());
            }
        }
        for (var pos : scan) {
            if (level.getBlockState(pos).is(this)) tracked.add(pos);
        }
        var iterator = tracked.iterator();
        while (iterator.hasNext()) {
            var pos = iterator.next();
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (!state.is(this)) {
                iterator.remove();
                continue;
            }
            var center = Vec3.atCenterOf(pos);
            boolean active = players.stream().noneMatch(player -> player.position().distanceToSqr(center) <= RANGE_SQUARED);
            if (state.getValue(ACTIVE) != active) {
                level.setBlockAndUpdate(pos, state.setValue(ACTIVE, active));
                if (!active) level.playSound(null, pos, SoundEvents.ENDERMITE_STEP, SoundSource.BLOCKS, 1, 1);
            }
        }
    }
}
