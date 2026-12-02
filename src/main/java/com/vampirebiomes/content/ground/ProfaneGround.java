package com.vampirebiomes.content.ground;

import com.vampirebiomes.content.NativeBoneSoils;
import java.util.Set;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.pattern.BlockInWorld;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class ProfaneGround {
    private static final String NAMESPACE = "bg_vampirebiome";
    // The registered members of Bedrock's custom_dirt and custom_grass tags.
    private static final Set<Identifier> GRASS_COVERS = Set.of(
            Identifier.fromNamespaceAndPath(NAMESPACE, "profane_dirt"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "profane_dirt_bones"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "profane_grass"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "dead_dirt"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "dead_dirt_bones"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "dead_grass"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "plasmatic_grass"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "vampire_path"),
            Identifier.fromNamespaceAndPath(NAMESPACE, "skull_block"));

    private ProfaneGround() {
    }

    public static void initialize() {
        var dirt = register("profane_dirt", GroundBlock::new);
        var bones = register("profane_dirt_bones", GroundBlock::new);
        var path = register("vampire_path", properties -> new VampirePathBlock(properties, dirt));
        ((GroundBlock) dirt.getBlock()).setShovelTarget(path.getBlock());
        var deadDirt = register("dead_dirt", properties -> new GroundBlock(properties.mapColor(MapColor.TERRACOTTA_BROWN)));
        ((GroundBlock) deadDirt.getBlock()).setShovelTarget(path.getBlock());
        var deadBones = register("dead_dirt_bones", NativeBoneSoils::new);
        var grass = register("profane_grass", properties -> new GrassSoilBlock(
                properties.mapColor(MapColor.TERRACOTTA_BROWN).sound(SoundType.GRASS), dirt.getBlock()));
        var deadGrass = register("dead_grass", properties -> new GrassSoilBlock(
                properties.mapColor(MapColor.TERRACOTTA_GRAY).sound(SoundType.GRASS), deadDirt.getBlock()));
        ((GroundBlock) deadGrass.getBlock()).setShovelTarget(path.getBlock());
        var plasmaticGrass = register("plasmatic_grass", properties -> new GrassSoilBlock(
                properties.mapColor(MapColor.TERRACOTTA_BLACK).sound(SoundType.GRASS), dirt.getBlock()));
        var natural = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("natural_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(natural).register(output -> {
            output.accept(dirt);
            output.accept(bones);
            output.accept(path);
            output.accept(grass);
            output.accept(deadDirt);
            output.accept(deadBones);
            output.accept(deadGrass);
            output.accept(plasmaticGrass);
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

    private static boolean isGrassCover(BlockState state) {
        return GRASS_COVERS.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    public static void scheduleCoverCheck(Level level, BlockPos coverPos, BlockState cover, LivingEntity placer) {
        if (!(level instanceof ServerLevel server) || !(placer instanceof Player) || !isGrassCover(cover)) {
            return;
        }
        var below = coverPos.below();
        if (!server.isOutsideBuildHeight(below) && server.getBlockState(below).getBlock() instanceof GrassSoilBlock grass) {
            server.scheduleTick(below, grass, 1);
        }
    }

    private static final class GrassSoilBlock extends GroundBlock {
        private static final BooleanProperty PLACED = BooleanProperty.create("placed");
        private final Block dirt;

        private GrassSoilBlock(Properties properties, Block dirt) {
            super(properties);
            this.dirt = dirt;
            registerDefaultState(defaultBlockState().setValue(PLACED, false));
        }

        @Override
        protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (level.getBlockState(pos).is(this) && isGrassCover(level.getBlockState(pos.above()))) {
                level.setBlockAndUpdate(pos, dirt.defaultBlockState());
            }
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(PLACED);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(PLACED, context.getPlayer() != null);
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !stack.is(ItemTags.HOES)) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            if (!player.getAbilities().mayBuild && !stack.canPlaceOnBlockInAdventureMode(new BlockInWorld(level, pos, false))) {
                return InteractionResult.PASS;
            }
            if (level instanceof ServerLevel server) {
                if (!server.mayInteract(player, pos) || server.getBlockState(pos) != state) {
                    return InteractionResult.FAIL;
                }
                var farmland = Blocks.FARMLAND.defaultBlockState();
                if (!server.setBlockAndUpdate(pos, farmland)) {
                    return InteractionResult.FAIL;
                }
                server.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, farmland));
                stack.hurtAndBreak(1, player, hand);
            }
            return InteractionResult.SUCCESS_SERVER;
        }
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
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            scheduleCoverCheck(level, pos, state, placer);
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
