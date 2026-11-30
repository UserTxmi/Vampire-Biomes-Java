package com.vampirebiomes.gameplay.test;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class RunicClothExplosionTests implements ModInitializer {
    private static final Identifier CLOTH = Identifier.fromNamespaceAndPath("bg_vampirebiome", "runic_block_cloth");
    private static final BlockPos TARGET = new BlockPos(8, 3, 8);
    private static final float POWER = 4.0F;

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_explosion_protected"),
                test -> explode(test, true));
        Registry.register(BuiltInRegistries.TEST_FUNCTION,
                Identifier.fromNamespaceAndPath("vampirebiomes", "port_runic_cloth_explosion_unprotected"),
                test -> explode(test, false));
    }

    private static void explode(GameTestHelper test, boolean protectedBlock) {
        var cloth = BuiltInRegistries.BLOCK.getOptional(CLOTH)
                .orElseThrow(() -> test.assertionException(CLOTH + " block not registered"));
        var definition = cloth.getStateDefinition();
        if (!(definition.getProperty("accepts_offers") instanceof BooleanProperty offers)
                || !(definition.getProperty("item_index") instanceof IntegerProperty index)
                || !(definition.getProperty("undestroyable") instanceof BooleanProperty protection)) {
            throw test.assertionException("Missing cloth Runic Block states");
        }
        var rune = cloth.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.DOWN)
                .setValue(offers, true).setValue(index, 3).setValue(protection, protectedBlock);
        var center = test.absolutePos(TARGET);
        var enclosure = new AABB(center).inflate(2);
        test.assertValueEqual(test.getBounds().intersect(enclosure), enclosure, "blast enclosure stays within fixture");
        var shell = BlockPos.betweenClosedStream(TARGET.offset(-2, -2, -2), TARGET.offset(2, 2, 2))
                .filter(pos -> Math.abs(pos.getX() - TARGET.getX()) == 2
                        || Math.abs(pos.getY() - TARGET.getY()) == 2 || Math.abs(pos.getZ() - TARGET.getZ()) == 2)
                .map(BlockPos::immutable).toList();
        for (var pos : shell) test.setBlock(pos, Blocks.OBSIDIAN);
        test.setBlock(TARGET, rune);
        test.assertBlockState(TARGET, rune);

        // Start inside the target so the native ray pass considers it before any travel or shell
        // attenuation. Power 4 gives the unprotected control sufficient energy even on the weakest ray.
        var blast = Vec3.atCenterOf(center);
        test.getLevel().explode(null, blast.x, blast.y, blast.z, POWER, Level.ExplosionInteraction.BLOCK);

        // BP/blocks/vb/construction/runic_cloth.json disables explosion destruction only for the protected state.
        if (protectedBlock) test.assertBlockState(TARGET, rune);
        else test.assertBlockPresent(Blocks.AIR, TARGET);
        for (var pos : shell) test.assertBlockPresent(Blocks.OBSIDIAN, pos);
        test.succeed();
    }
}
