package com.vampirebiomes.content.entity;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class VampireHunter extends Monster {
    private static final int VARIANT_COUNT = 3;
    private static final String VARIANT_KEY = "variant";
    private static final String COMBAT_ROLE_KEY = "combat_role";
    private static final String MELEE = "melee";
    private static final String RANGED = "ranged";
    private static final EntityDataAccessor<Integer> VARIANT =
            SynchedEntityData.defineId(VampireHunter.class, EntityDataSerializers.INT);

    private String combatRole;

    public static void register() {
        var key = ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter"));
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
                EntityType.Builder.of(VampireHunter::new, MobCategory.MONSTER).sized(0.6F, 2.4F).build(key));
        FabricDefaultAttributeRegistry.register(type, createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 26)
                .add(Attributes.MOVEMENT_SPEED, 0.35)
                .add(Attributes.FOLLOW_RANGE, 64));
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
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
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
