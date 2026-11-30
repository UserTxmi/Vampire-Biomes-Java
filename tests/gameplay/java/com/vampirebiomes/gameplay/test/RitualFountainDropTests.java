package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RitualFountainDropTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final Identifier FOUNTAIN = Identifier.fromNamespaceAndPath("bg_vampirebiome", "ritual_fountain");
    private static final Identifier PLASMA = Identifier.fromNamespaceAndPath("bg_vampirebiome", "plasma_drop");

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_drop_survival"),
                test -> playerBreaks(test, GameType.SURVIVAL));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_ritual_fountain_drop_creative"),
                test -> playerBreaks(test, GameType.CREATIVE));
    }

    private static void playerBreaks(GameTestHelper test, GameType mode) {
        var fountain = BuiltInRegistries.BLOCK.getOptional(FOUNTAIN)
                .orElseThrow(() -> test.assertionException(FOUNTAIN + " block not registered"));
        var plasma = BuiltInRegistries.ITEM.getOptional(PLASMA)
                .orElseThrow(() -> test.assertionException(PLASMA + " item not registered"));
        if (!(fountain.getStateDefinition().getProperty("liquid_level") instanceof IntegerProperty liquid)
                || !(fountain.getStateDefinition().getProperty("half_level") instanceof BooleanProperty half)) {
            throw test.assertionException("Ritual Fountain must expose liquid_level and half_level");
        }
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var area = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        var chunk = ChunkPos.containing(absolute);
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(chunk), "mining chunk not ready: " + chunk);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(mode);
            var stand = POS.north(3);
            test.setBlock(stand.below(), Blocks.STONE);
            player.snapTo(Vec3.atBottomCenterOf(test.absolutePos(stand)));
            player.setOnGround(true);
            for (int amount = 0; amount <= 4; amount++) {
                for (boolean halfLevel : new boolean[]{false, true}) {
                    String label = mode + " liquid_level=" + amount + " half_level=" + halfLevel;
                    test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), label + ": clear drop area");
                    test.setBlock(POS, fountain.defaultBlockState().setValue(liquid, amount).setValue(half, halfLevel));
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
                    try {
                        test.assertTrue(player.gameMode.destroyBlock(absolute), label + ": player break must succeed");
                        test.assertBlockPresent(Blocks.AIR, POS);
                        var drops = level.getEntitiesOfClass(ItemEntity.class, area, entity -> entity.getItem().is(plasma));
                        // BP/scripts/vb/main.js:15548–15552 calls onPlayerDestroy2 (13978–13984).
                        // This handler emits one stack of 2 * liquid_level in Survival and never reads half_level.
                        int expected = mode == GameType.SURVIVAL ? 2 * amount : 0;
                        test.assertValueEqual(drops.size(), expected == 0 ? 0 : 1, label + ": Plasma Drop entity count");
                        test.assertValueEqual(drops.stream().mapToInt(entity -> entity.getItem().getCount()).sum(),
                                expected, label + ": Plasma Drop item count");
                    } finally {
                        // Discard fixture drops of any type without asserting ordinary fountain loot.
                        level.getEntitiesOfClass(ItemEntity.class, area).forEach(ItemEntity::discard);
                    }
                }
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }
}
