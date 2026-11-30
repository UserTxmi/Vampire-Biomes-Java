package com.vampirebiomes.gameplay;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.UseEffects;
import net.minecraft.world.level.Level;

public final class PortGameplay {
    private PortGameplay() {
    }

    public static void initialize() {
        VampirePlayerData.initialize();

        ResourceKey<Item> garlic = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "garlic"));
        Registry.register(BuiltInRegistries.ITEM, garlic, new GarlicItem(new Item.Properties()
                .setId(garlic)
                .overrideDescription("item.vampirebiomes.garlic")
                .stacksTo(64)
                .food(new FoodProperties.Builder().nutrition(1).build(),
                        Consumables.defaultFood().consumeSeconds(2.0F).build())
                .component(DataComponents.USE_EFFECTS, new UseEffects(false, true, 0.5F))));

        ResourceKey<Item> plasmaticBeef = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasmatic_beef"));
        Registry.register(BuiltInRegistries.ITEM, plasmaticBeef, new PlasmaticBeefItem(new Item.Properties()
                .setId(plasmaticBeef)
                .overrideDescription("item.vampirebiomes.plasmatic_beef")
                .stacksTo(64)
                .food(new FoodProperties.Builder().nutrition(4).saturationModifier(0.6F).build(),
                        Consumables.defaultFood().consumeSeconds(2.0F).build())
                .component(DataComponents.USE_EFFECTS, new UseEffects(false, true, 0.5F))));

        ResourceKey<Item> plasmaDrop = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop"));
        Registry.register(BuiltInRegistries.ITEM, plasmaDrop, new PlasmaFoodItem(new Item.Properties()
                .setId(plasmaDrop)
                .overrideDescription("item.vampirebiomes.plasma_drop")
                .stacksTo(64)
                .food(new FoodProperties.Builder().alwaysEdible().build(),
                        Consumables.defaultFood().consumeSeconds(2.0F).build())
                .component(DataComponents.USE_EFFECTS, new UseEffects(false, true, 0.5F)), 1));
    }

    public static Item plasmaFood(Item.Properties properties, int plasmaNutrition) {
        return new PlasmaFoodItem(properties, plasmaNutrition);
    }

    private static final class GarlicItem extends Item {
        private GarlicItem(Properties properties) {
            super(properties);
        }

        @Override
        public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity eater) {
            ItemStack remaining = super.finishUsingItem(stack, level, eater);
            // Bedrock's garlic_effect onConsume runs only after the item is eaten.
            if (!level.isClientSide() && !eater.isRemoved() && eater.entityTags().contains("isVampire")) {
                eater.addEffect(new MobEffectInstance(MobEffects.POISON, 15 * 20, 0));
            }
            return remaining;
        }
    }

    private static class PlasmaFoodItem extends Item {
        private final int plasmaNutrition;

        private PlasmaFoodItem(Properties properties, int plasmaNutrition) {
            super(properties);
            this.plasmaNutrition = plasmaNutrition;
        }

        @Override
        public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity eater) {
            ItemStack remaining = super.finishUsingItem(stack, level, eater);
            if (!level.isClientSide() && !eater.isRemoved()) {
                afterEating(eater);
                // The separate plasma_food component checks player data, not the entity tag.
                if (eater instanceof ServerPlayer player && player.getAttachedOrElse(VampirePlayerData.IS_VAMPIRE, false)) {
                    double current = player.getAttachedOrElse(VampirePlayerData.PLASMA, 0.0);
                    double max = 5.0 + player.getAttachedOrElse(VampirePlayerData.LEVEL, 0);
                    player.setAttached(VampirePlayerData.PLASMA, Math.min(Math.max(0.0, current) + plasmaNutrition, max));
                }
            }
            return remaining;
        }

        void afterEating(LivingEntity eater) {
        }
    }

    private static final class PlasmaticBeefItem extends PlasmaFoodItem {
        private PlasmaticBeefItem(Properties properties) {
            super(properties, 8);
        }

        @Override
        void afterEating(LivingEntity eater) {
            // Bedrock's plasmatic_beef_effect applies regardless of vampire status.
            eater.addEffect(new MobEffectInstance(MobEffects.HUNGER, 30 * 20, 0));
        }
    }
}
