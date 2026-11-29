package com.vampirebiomes.gameplay.test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class VampireHunterTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter");
    // Java save-field contract for the visual selector; Bedrock stores it as SkinID.
    private static final String VARIANT = "variant";
    private static final String COMBAT_ROLE = "combat_role";

    private VampireHunterTests() {
    }

    static void registration(GameTestHelper test) {
        var type = hunterType(test);
        test.assertValueEqual(BuiltInRegistries.ENTITY_TYPE.getKey(type), ID, "registered hunter type ID");
        var hunter = create(test, type);
        test.assertValueEqual(hunter.getType(), type, "hunter instance type");
        test.assertValueEqual(hunter.getBbWidth(), 0.6F, "source collision width");
        test.assertValueEqual(hunter.getBbHeight(), 2.4F, "source collision height");
        test.assertValueEqual(hunter.getMaxHealth(), 26F, "source maximum health");
        test.assertValueEqual(hunter.getHealth(), 26F, "source initial health");
        test.succeed();
    }

    static void variants(GameTestHelper test) {
        var type = hunterType(test);
        var registries = test.getLevel().registryAccess();
        var position = test.absolutePos(new BlockPos(1, 1, 1));
        var source = test.getLevel().getServer().createCommandSourceStack().withLevel(test.getLevel());
        for (int variant : List.of(0, 1, 2)) {
            // Load through the same public summon NBT path available for native entity data.
            test.getLevel().getServer().getCommands().performPrefixedCommand(source,
                    "summon " + ID + " " + position.getX() + " " + position.getY() + " " + position.getZ()
                            + " {" + VARIANT + ":" + variant + "}");
            var hunters = test.getLevel().getEntitiesOfClass(LivingEntity.class, test.getBounds(),
                    entity -> entity.getType() == type);
            test.assertValueEqual(hunters.size(), 1, "summoned hunter count for visual variant " + variant);
            var hunter = hunters.getFirst();
            try {
                var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
                hunter.saveWithoutId(saved);
                var tag = saved.buildResult();
                var input = TagValueInput.create(ProblemReporter.DISCARDING, registries, tag);
                test.assertValueEqual(input.getIntOr(VARIANT, -1), variant, "saved visual variant");
                var restored = create(test, type);
                restored.load(input);
                var roundTrip = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
                restored.saveWithoutId(roundTrip);
                var output = TagValueInput.create(ProblemReporter.DISCARDING, registries, roundTrip.buildResult());
                test.assertValueEqual(output.getIntOr(VARIANT, -1), variant, "reloaded visual variant");
            } finally {
                hunter.discard();
            }
        }
        test.succeed();
    }

    static void spawnRoles(GameTestHelper test) {
        var type = hunterType(test);
        var level = test.getLevel();
        var allowed = Set.of("0/ranged", "1/melee", "2/ranged");
        var seen = new HashSet<String>();
        // Fixed independent seeds cover all three outcomes without pinning a particular draw to a seed.
        for (int seed = 0; seed < 16; seed++) {
            var hunter = freshSpawn(test, type, seed);
            var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            hunter.saveWithoutId(saved);
            var tag = saved.buildResult();
            var pair = tag.getIntOr(VARIANT, -1) + "/" + tag.getStringOr(COMBAT_ROLE, "<absent>");
            test.assertTrue(allowed.contains(pair), "unexpected fresh Hunter skin/role pair " + pair + " (seed " + seed + ")");
            seen.add(pair);
        }
        test.assertValueEqual(seen, allowed, "fresh Hunter skin/role coverage for fixed seeds");
        test.succeed();
    }

    static void spawnEquipment(GameTestHelper test) {
        var type = hunterType(test);
        var registries = test.getLevel().registryAccess();
        var seen = new HashSet<String>();
        for (int seed = 0; seed < 16; seed++) {
            var hunter = freshSpawn(test, type, seed);
            var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
            hunter.saveWithoutId(saved);
            var tag = saved.buildResult();
            String role = tag.getStringOr(COMBAT_ROLE, "<absent>");
            var item = switch (role) {
                case "melee" -> Items.IRON_SWORD;
                case "ranged" -> Items.CROSSBOW;
                default -> throw test.assertionException("unexpected Hunter equipment role " + role);
            };
            String pair = tag.getIntOr(VARIANT, -1) + "/" + role;
            test.assertTrue(ItemStack.matches(hunter.getMainHandItem(), new ItemStack(item)),
                    "fresh Hunter " + pair + " should hold one base " + BuiltInRegistries.ITEM.getKey(item)
                            + " in main hand, got " + hunter.getMainHandItem());
            test.assertTrue(hunter.getOffhandItem().isEmpty(), "fresh Hunter " + pair + " should have an empty offhand");
            seen.add(pair);
        }
        test.assertValueEqual(seen, Set.of("0/ranged", "1/melee", "2/ranged"), "fresh Hunter equipment coverage");

        assertRestored(test, 1, "melee", ItemStack.EMPTY, ItemStack.EMPTY);
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(9);
        assertRestored(test, 2, "ranged", sword, new ItemStack(Items.TORCH, 3));
        test.succeed();
    }

    static void spawnEgg(GameTestHelper test) {
        var eggId = Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter_spawn_egg");
        var egg = BuiltInRegistries.ITEM.getOptional(eggId)
                .orElseThrow(() -> test.assertionException(eggId + " item not registered"));
        var type = hunterType(test);
        var level = test.getLevel();
        var ground = new BlockPos(3, 1, 3);
        test.setBlock(ground, Blocks.STONE);
        for (int height = 1; height <= 3; height++) test.setBlock(ground.above(height), Blocks.AIR);
        var clicked = test.absolutePos(ground);
        var hit = new BlockHitResult(Vec3.atCenterOf(clicked).add(0, 0.5, 0), Direction.UP, clicked, false);
        var hand = InteractionHand.MAIN_HAND;
        for (var mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
            var player = test.makeMockServerPlayer(mode);
            var stack = new ItemStack(egg, 2);
            player.setItemInHand(hand, stack);
            test.assertTrue(level.getEntitiesOfClass(LivingEntity.class, test.getBounds(),
                    entity -> entity.getType() == type).isEmpty(), mode + " spawn egg fixture already contains a Hunter");
            var result = stack.useOn(new UseOnContext(player, hand, hit));
            var hunters = level.getEntitiesOfClass(LivingEntity.class, test.getBounds(), entity -> entity.getType() == type);
            try {
                test.assertTrue(result.consumesAction(), mode + " spawn egg use did not succeed");
                test.assertValueEqual(hunters.size(), 1, mode + " use must spawn exactly one Hunter");
                var held = player.getItemInHand(hand);
                test.assertTrue(held.is(egg), mode + " use changed the held item type");
                test.assertValueEqual(held.getCount(), mode == GameType.SURVIVAL ? 1 : 2, mode + " egg count after use");
                var hunter = hunters.getFirst();
                var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                hunter.saveWithoutId(saved);
                var tag = saved.buildResult();
                String pair = tag.getIntOr(VARIANT, -1) + "/" + tag.getStringOr(COMBAT_ROLE, "<absent>");
                var weapon = switch (pair) {
                    case "1/melee" -> Items.IRON_SWORD;
                    case "0/ranged", "2/ranged" -> Items.CROSSBOW;
                    default -> throw test.assertionException(mode + " egg spawned a Hunter with invalid fresh pair " + pair);
                };
                test.assertTrue(ItemStack.matches(hunter.getMainHandItem(), new ItemStack(weapon)),
                        mode + " Hunter " + pair + " has incorrect fresh main-hand gear");
                test.assertTrue(hunter.getOffhandItem().isEmpty(), mode + " Hunter offhand should be empty");
            } finally {
                hunters.forEach(LivingEntity::discard);
            }
        }
        test.succeed();
    }

    private static Mob freshSpawn(GameTestHelper test, EntityType<?> type, int seed) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(1, 1, 1));
        if (!(type.create(level, EntitySpawnReason.NATURAL) instanceof Mob hunter)) {
            throw test.assertionException(ID + " did not create a fresh mob");
        }
        hunter.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        hunter.getRandom().setSeed(seed);
        hunter.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.NATURAL, null);
        return hunter;
    }

    static void storedRoles(GameTestHelper test) {
        var sword = new ItemStack(Items.IRON_SWORD);
        sword.setDamageValue(9);
        assertRestored(test, 0, "melee", sword, new ItemStack(Items.SHIELD));
        assertRestored(test, 1, "ranged", ItemStack.EMPTY, new ItemStack(Items.TORCH, 3));
        test.succeed();
    }

    static void legacyRoleAbsent(GameTestHelper test) {
        for (int variant : List.of(0, 1, 2)) {
            assertRestored(test, variant, null, new ItemStack(Items.STICK), ItemStack.EMPTY);
        }
        test.succeed();
    }

    private static void assertRestored(GameTestHelper test, int variant, String role, ItemStack main, ItemStack off) {
        var type = hunterType(test);
        var registries = test.getLevel().registryAccess();
        var original = create(test, type);
        original.setItemSlot(EquipmentSlot.MAINHAND, main.copy());
        original.setItemSlot(EquipmentSlot.OFFHAND, off.copy());
        var saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        original.saveWithoutId(saved);
        var tag = saved.buildResult();
        tag.putInt(VARIANT, variant);
        tag.remove(COMBAT_ROLE);
        if (role != null) tag.putString(COMBAT_ROLE, role);

        var restored = create(test, type);
        restored.load(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
        var roundTrip = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        restored.saveWithoutId(roundTrip);
        var output = roundTrip.buildResult();
        String label = "loaded Hunter skin=" + variant + " role=" + role;
        test.assertValueEqual(output.getIntOr(VARIANT, -1), variant, label + " skin");
        if (role == null) {
            test.assertFalse(output.contains(COMBAT_ROLE), label + " must not infer a missing combat role");
        } else {
            test.assertValueEqual(output.getStringOr(COMBAT_ROLE, "<absent>"), role, label + " persisted combat role");
        }
        test.assertTrue(ItemStack.matches(restored.getMainHandItem(), main), label + " changed main-hand stack");
        test.assertTrue(ItemStack.matches(restored.getOffhandItem(), off), label + " changed offhand stack");
    }

    private static EntityType<?> hunterType(GameTestHelper test) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(ID)
                .orElseThrow(() -> test.assertionException(ID + " entity type not registered"));
    }

    private static LivingEntity create(GameTestHelper test, EntityType<?> type) {
        var entity = type.create(test.getLevel(), EntitySpawnReason.COMMAND);
        if (!(entity instanceof LivingEntity living)) {
            throw test.assertionException(ID + " did not create a living entity");
        }
        return living;
    }
}
