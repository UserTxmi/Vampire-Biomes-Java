package com.vampirebiomes.content.entity;

import java.util.EnumSet;
import java.util.Set;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

public final class VampireHunter extends Monster {
    private static final Set<Identifier> NATURAL_CUSTOM_SUBSTRATES = Set.of(
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "profane_grass"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_grass"),
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "dead_grass"));
    private static final int VARIANT_COUNT = 3;
    private static final String VARIANT_KEY = "variant";
    private static final String COMBAT_ROLE_KEY = "combat_role";
    private static final String NATURAL_SURFACE_ORIGIN_KEY = "natural_surface_origin";
    private static final int SURFACE_DENSITY_RADIUS = 4;
    private static final int SURFACE_DENSITY_CAP = 2;
    private static final TagKey<Biome> NATURAL_BIOMES = TagKey.create(Registries.BIOME,
            Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter_spawns"));
    private static final String MELEE = "melee";
    private static final String RANGED = "ranged";
    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(VampireHunter.class, EntityDataSerializers.INT);

    private String combatRole;
    private boolean naturalSurfaceOrigin;

    public static void register() {
        var key = ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter"));
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.of(VampireHunter::new, MobCategory.MONSTER).sized(0.6F, 2.4F).build(key));
        FabricDefaultAttributeRegistry.register(type, createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 26)
                .add(Attributes.MOVEMENT_SPEED, 0.35)
                .add(Attributes.FOLLOW_RANGE, 64));
        SpawnPlacements.register(type, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.WORLD_SURFACE,
                (entityType, level, reason, pos, random) -> reason != EntitySpawnReason.NATURAL
                        || canSpawnNaturally(level, pos));
        BiomeModifications.addSpawn(context -> context.hasTag(NATURAL_BIOMES), MobCategory.MONSTER, type, 10, 2, 5);

        var eggKey = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter_spawn_egg"));
        var egg = Registry.register(BuiltInRegistries.ITEM, eggKey,
                new SpawnEggItem(new Item.Properties().setId(eggKey).spawnEgg(type)));
        var spawnEggs = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("spawn_eggs"));
        CreativeModeTabEvents.modifyOutputEvent(spawnEggs).register(output -> output.accept(egg));
    }

    private static boolean canSpawnNaturally(ServerLevelAccessor level, BlockPos pos) {
        var ground = level.getBlockState(pos.below());
        if (!ground.is(Blocks.GRASS_BLOCK)
                && !NATURAL_CUSTOM_SUBSTRATES.contains(BuiltInRegistries.BLOCK.getKey(ground.getBlock()))) {
            return false;
        }
        if (!isSurface(level, pos)) {
            return false;
        }

        // Sample the dimension and clock layers used by vanilla skylight, omitting its weather layer.
        var attribute = EnvironmentAttributes.SKY_LIGHT_LEVEL;
        var dimension = level.dimensionType();
        float sky = dimension.attributes().applyModifier(attribute, attribute.defaultValue());
        for (var holder : dimension.timelines()) {
            var timeline = holder.value();
            if (timeline.attributes().contains(attribute)) {
                sky = timeline.createTrackSampler(attribute, level.getLevel().clockManager()).applyTimeBased(sky, 0);
            }
        }
        int skyDarken = (int) (Level.MAX_BRIGHTNESS - attribute.sanitizeValue(sky));
        // The light engine combines block light and daylight-adjusted skylight, both nonnegative.
        return level.getMaxLocalRawBrightness(pos, skyDarken) <= 5 && belowSurfaceDensityCap(level, pos);
    }

    private static boolean isSurface(ServerLevelAccessor level, BlockPos pos) {
        return level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, pos).equals(pos);
    }

    private static boolean belowSurfaceDensityCap(ServerLevelAccessor level, BlockPos pos) {
        var center = ChunkPos.containing(pos);
        int minX = center.x() - SURFACE_DENSITY_RADIUS;
        int minZ = center.z() - SURFACE_DENSITY_RADIUS;
        int maxX = center.x() + SURFACE_DENSITY_RADIUS;
        int maxZ = center.z() + SURFACE_DENSITY_RADIUS;
        var min = new ChunkPos(minX, minZ);
        var max = new ChunkPos(maxX, maxZ);
        var server = level.getLevel();
        var area = new AABB(min.getMinBlockX(), server.getMinY(), min.getMinBlockZ(),
                max.getMaxBlockX() + 1, server.getMaxY() + 1, max.getMaxBlockZ() + 1);
        // Loaded-entity query only. Check the entity's own chunk since its hitbox can straddle an edge.
        return server.getEntitiesOfClass(VampireHunter.class, area, hunter -> {
            if (!hunter.isAlive() || !hunter.naturalSurfaceOrigin) {
                return false;
            }
            var chunk = ChunkPos.containing(hunter.blockPosition());
            return chunk.x() >= minX && chunk.x() <= maxX && chunk.z() >= minZ && chunk.z() <= maxZ;
        }).size() < SURFACE_DENSITY_CAP;
    }

    private VampireHunter(EntityType<? extends VampireHunter> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        // Both combat roles prioritize retaliation against players, regardless of the vampire tag.
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                return combatRole != null && getLastHurtByMob() instanceof Player && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return combatRole != null && getTarget() instanceof Player && super.canContinueToUse();
            }
        });
        // Bedrock assigns autonomous player targeting priority 2 for ranged and 3 for melee.
        registerTaggedPlayerGoal(2, RANGED);
        registerTaggedPlayerGoal(3, MELEE);
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true) {
            @Override
            public boolean canUse() {
                return MELEE.equals(combatRole) && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return MELEE.equals(combatRole) && super.canContinueToUse();
            }
        });
        goalSelector.addGoal(4, new CrossbowGoal());
    }

    private final class CrossbowGoal extends Goal {
        private static final double RANGE = 16.0;
        private static final int SHOT_INTERVAL = 50; // Bedrock's 2.5-second ranged attack interval.
        private long nextShotTick;
        private InteractionHand chargingHand;

        private CrossbowGoal() {
            setFlags(EnumSet.of(Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            var target = getTarget();
            return RANGED.equals(combatRole) && isHolding(Items.CROSSBOW) && target != null && target.isAlive()
                    && distanceToSqr(target) <= RANGE * RANGE && getSensing().hasLineOfSight(target);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            var target = getTarget();
            if (!canUse() || target == null) return;
            getLookControl().setLookAt(target, 30.0F, 30.0F);
            var hand = ProjectileUtil.getWeaponHoldingHand(VampireHunter.this, Items.CROSSBOW);
            var stack = getItemInHand(hand);
            if (chargingHand != null) {
                if (chargingHand != hand || !isUsingItem() || !getUseItem().is(Items.CROSSBOW)) {
                    stop();
                } else if (CrossbowItem.isCharged(stack)) {
                    releaseUsingItem();
                    chargingHand = null;
                }
                return;
            }
            if (isUsingItem()) return;
            if (!CrossbowItem.isCharged(stack)) {
                // Vanilla item use charges the stack using Monster's native projectile supply.
                startUsingItem(hand);
                chargingHand = hand;
            } else if (level().getGameTime() >= nextShotTick) {
                float uncertainty = 14 - level().getDifficulty().getId() * 4;
                ((CrossbowItem) stack.getItem()).performShooting(level(), VampireHunter.this, hand, stack,
                        1.6F, uncertainty, target);
                nextShotTick = level().getGameTime() + SHOT_INTERVAL;
            }
        }

        @Override
        public void stop() {
            if (chargingHand != null && isUsingItem() && getUsedItemHand() == chargingHand
                    && getUseItem().is(Items.CROSSBOW)) {
                stopUsingItem();
            }
            chargingHand = null;
        }
    }

    private void registerTaggedPlayerGoal(int priority, String role) {
        targetSelector.addGoal(priority, new NearestAttackableTargetGoal<>(this, Player.class, 1, true, false,
                (player, level) -> player.entityTags().contains("isVampire")) {
            @Override
            public boolean canUse() {
                return role.equals(combatRole) && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                var player = VampireHunter.this.getTarget();
                return role.equals(combatRole) && player instanceof Player
                        && player.entityTags().contains("isVampire") && super.canContinueToUse();
            }

            @Override
            protected double getFollowDistance() {
                // The target filter's radius is narrower than the Hunter's general follow range.
                return 16.0;
            }
        });
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(VARIANT, 0);
    }

    public int getVariant() {
        return entityData.get(VARIANT);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty,
                                        EntitySpawnReason reason, SpawnGroupData data) {
        naturalSurfaceOrigin = reason == EntitySpawnReason.NATURAL && isSurface(level, blockPosition());
        // Native summon with explicit NBT and saved entity loading do not call finalizeSpawn.
        // One equally weighted spawn draw selects the red/ranged, green/melee, or brown/ranged pair.
        int spawnChoice = getRandom().nextInt(VARIANT_COUNT);
        entityData.set(VARIANT, spawnChoice);
        combatRole = spawnChoice == 1 ? MELEE : RANGED;
        applyRoleAttackDefault();
        var spawnData = super.finalizeSpawn(level, difficulty, reason, data);
        if (getMainHandItem().isEmpty()) {
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(MELEE.equals(combatRole) ? Items.IRON_SWORD : Items.CROSSBOW));
        }
        return spawnData;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt(VARIANT_KEY, getVariant());
        if (combatRole != null) output.putString(COMBAT_ROLE_KEY, combatRole);
        if (naturalSurfaceOrigin) output.putBoolean(NATURAL_SURFACE_ORIGIN_KEY, true);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        naturalSurfaceOrigin = input.getBooleanOr(NATURAL_SURFACE_ORIGIN_KEY, false);
        String role = input.getStringOr(COMBAT_ROLE_KEY, "");
        combatRole = MELEE.equals(role) || RANGED.equals(role) ? role : null;
        // Apply the role default before vanilla restores explicit saved attributes.
        applyRoleAttackDefault();
        super.readAdditionalSaveData(input);
        int variant = input.getIntOr(VARIANT_KEY, 0);
        entityData.set(VARIANT, variant >= 0 && variant < VARIANT_COUNT ? variant : 0);
    }

    private void applyRoleAttackDefault() {
        if (MELEE.equals(combatRole)) {
            getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0);
        }
    }
}
