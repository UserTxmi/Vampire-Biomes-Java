package com.vampirebiomes.gameplay.test;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

final class VampireHunterTests {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("bg_vampirebiome", "vampire_hunter");
    // Java save-field contract for the visual selector; Bedrock stores it as SkinID.
    private static final String VARIANT = "variant";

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
