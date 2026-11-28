package com.vampirebiomes.content.ground;

import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ProfaneGround {
    private static final String NAMESPACE = "bg_vampirebiome";

    private ProfaneGround() {
    }

    public static void initialize() {
        var dirt = register("profane_dirt", GroundBlock::new);
        var bones = register("profane_dirt_bones", GroundBlock::new);
        var path = register("vampire_path", properties -> new VampirePathBlock(properties, dirt));
        ((GroundBlock) dirt.getBlock()).setShovelTarget(path.getBlock());
        var natural = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("natural_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(natural).register(output -> {
            output.accept(dirt);
            output.accept(bones);
            output.accept(path);
        });
    }

    private static BlockItem register(String name, Function<Block.Properties, Block> createBlock) {
        var id = Identifier.fromNamespaceAndPath(NAMESPACE, name);
        var description = "block.vampirebiomes_ground." + name;
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        // Java's fixed map palette has no exact match for either Profane Dirt shade.
        var properties = Block.Properties.of().mapColor(MapColor.COLOR_GRAY).sound(SoundType.GRAVEL)
                .strength(13F / 30F, 0.65F).noOcclusion().setId(blockKey).overrideDescription(description);
        var block = Registry.register(BuiltInRegistries.BLOCK, blockKey, createBlock.apply(properties));
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).overrideDescription(description)));
    }

    private static final class VampirePathBlock extends GroundBlock {
        private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 15, 16);
        private final Item profaneDirt;

        private VampirePathBlock(Properties properties, Item profaneDirt) {
            super(properties);
            this.profaneDirt = profaneDirt;
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return SHAPE;
        }

        @Override
        public boolean dropFromExplosion(Explosion explosion) {
            // The native mining table is not consulted for blasts, with or without vanilla explosion decay.
            return false;
        }

        @Override
        public void wasExploded(ServerLevel level, BlockPos pos, Explosion explosion) {
            if (level.getGameRules().get(GameRules.BLOCK_DROPS) && level.getRandom().nextFloat() < 0.2F) {
                popResource(level, pos, new ItemStack(profaneDirt));
            }
        }
    }

    private static class GroundBlock extends Block {
        private Block shovelTarget;

        private GroundBlock(Properties properties) {
            super(properties);
        }

        private void setShovelTarget(Block target) {
            shovelTarget = target;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (shovelTarget == null || hand != InteractionHand.MAIN_HAND || !stack.is(ItemTags.SHOVELS)) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            // Match ItemStack.useOn's adventure permission check on the clicked block, not the adjacent face.
            if (!player.getAbilities().mayBuild && !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(level, pos, false))) {
                return InteractionResult.PASS;
            }
            if (level instanceof ServerLevel server) {
                if (!server.mayInteract(player, pos) || level.getBlockState(pos) != state) {
                    return InteractionResult.FAIL;
                }
                var path = shovelTarget.defaultBlockState();
                if (!server.setBlockAndUpdate(pos, path)) {
                    return InteractionResult.FAIL;
                }
                server.playSound(null, pos, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 1F, 1F);
                server.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, path));
                stack.hurtAndBreak(1, player, hand);
            }
            return InteractionResult.SUCCESS_SERVER;
        }

        @Override
        protected int getLightDampening(BlockState state) {
            return 4;
        }

        @Override
        protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
            var stack = player.getMainHandItem();
            var item = stack.getItem();
            float vanilla = super.getDestroyProgress(state, player, level, pos);
            // 20 ticks/sec: 0.65 s by hand, 0.15 s with stone, 0.20 s with the other source shovels.
            // Keep vanilla's situational modifiers and replace only the item's base contribution.
            int ticks = switch (item) {
                case Item shovel when shovel == Items.STONE_SHOVEL -> 3;
                case Item shovel when shovel == Items.WOODEN_SHOVEL || shovel == Items.IRON_SHOVEL
                        || shovel == Items.DIAMOND_SHOVEL || shovel == Items.NETHERITE_SHOVEL
                        || shovel == Items.GOLDEN_SHOVEL -> 4;
                default -> 0;
            };
            if (ticks == 0) {
                return vanilla;
            }
            float baseSpeed = stack.getDestroySpeed(state);
            // Vanilla adds Mining Efficiency before the multiplicative penalties, but only for base speeds > 1.
            float efficiency = baseSpeed > 1F ? (float) player.getAttributeValue(Attributes.MINING_EFFICIENCY) : 0F;
            return vanilla / (baseSpeed + efficiency) * (13F / ticks + efficiency);
        }
    }
}
