package com.vampirebiomes.content.slabs;

import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.gamerules.GameRules;

public final class RockSlabs {
    private static final String NAMESPACE = "bg_vampirebiome";

    private RockSlabs() {
    }

    public static void initialize() {
        register("rocks");
        register("mossy_rocks");
    }

    private static void register(String baseName) {
        var name = baseName + "_slab";
        var description = "block.vampirebiomes_slabs." + name;
        var id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        var base = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(NAMESPACE, baseName))
                .orElseThrow();
        var slab = Registry.register(BuiltInRegistries.BLOCK, blockKey, new RockSlabBlock(
                Properties.ofLegacyCopy(base).setId(blockKey).overrideDescription(description)));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(slab, new Item.Properties().setId(itemKey).overrideDescription(description)));
    }

    private static final class RockSlabBlock extends SlabBlock {
        private RockSlabBlock(Properties properties) {
            super(properties);
        }

        @Override
        protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
            if (!context.getItemInHand().is(asItem()) || !isSingle(state)) {
                return false;
            }
            // The Bedrock component tries the adjacent cell before the slab being clicked.
            if (!context.replacingClickedOnBlock()) {
                return true;
            }
            var face = context.getClickedFace();
            return face == (state.getValue(TYPE) == SlabType.BOTTOM ? Direction.UP : Direction.DOWN)
                    && !isSingle(context.getLevel().getBlockState(context.getClickedPos().relative(face)));
        }

        private boolean isSingle(BlockState state) {
            return state.is(this) && state.getValue(TYPE) != SlabType.DOUBLE;
        }

        @Override
        protected void onExplosionHit(BlockState state, ServerLevel level, BlockPos pos, Explosion explosion,
                                      BiConsumer<ItemStack, BlockPos> drop) {
            super.onExplosionHit(state, level, pos, explosion, drop);
            // The source rolls once per destroyed slab block, not once per dropped item.
            if (explosion.getBlockInteraction() != Explosion.BlockInteraction.TRIGGER_BLOCK
                    && level.getGameRules().get(GameRules.BLOCK_DROPS) && level.getRandom().nextFloat() < 0.3F) {
                drop.accept(new ItemStack(this, state.getValue(TYPE) == SlabType.DOUBLE ? 2 : 1), pos);
            }
        }
    }
}
