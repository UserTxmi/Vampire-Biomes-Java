package com.vampirebiomes.content.logs;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

final class ProfaneTreeGrowth {
    enum Family {
        PROFANE("profane", List.of(new Anchor(4, 4), new Anchor(4, 4), new Anchor(5, 6),
                new Anchor(6, 5), new Anchor(6, 6), new Anchor(6, 6), new Anchor(9, 8))),
        DEAD("dead", List.of(new Anchor(2, 3), new Anchor(4, 3), new Anchor(4, 5),
                new Anchor(6, 5), new Anchor(5, 4), new Anchor(5, 4), new Anchor(5, 5)));

        private final String path;
        private final List<Anchor> anchors;

        Family(String path, List<Anchor> anchors) {
            this.path = path;
            this.anchors = anchors;
        }
    }
    private static final List<Rotation> ROTATIONS = List.of(Rotation.NONE, Rotation.CLOCKWISE_90,
            Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90);
    // The source declares this tag on the base definition of each block below.
    private static final Set<Identifier> REPLACEABLE = Set.of(
            id("dead_hanging_moss"), id("dead_leaf_litter"), id("dead_leaves"), id("dead_long_grass"),
            id("dead_sapling"), id("scary_dead_leaves"), id("dead_short_grass"), id("dead_side_flower"),
            id("dead_planks_slab"), id("dead_tall_grass"),
            id("dead_chest"), id("plasmatic_chest"), id("profane_chest"),
            id("dead_coffin"), id("dracula_coffin"), id("plasmatic_coffin"), id("profane_coffin"),
            id("dracula"), id("garlic_launcher"), id("grave"), id("hunter_banner"),
            id("fallen_angel_statue"), id("gargoyle_statue"), id("malformed_bust_statue"),
            id("vampire_horse_statue"), id("wolf_statue"), id("elder_vampire"), id("vampire_hunter"),
            id("vampire_zombie"), id("villager"),
            id("black_thorn_vine"), id("bone_ribs"), id("dark_mushroom"), id("dead_flower"),
            id("despair_flower"), id("eye_tall_plant"), id("messy_profane_bush"), id("midnight_flower"),
            id("pebbles"), id("profane_bush"), id("red_spider_lilly"),
            id("plasmatic_hanging_moss"), id("plasmatic_leaves"), id("lost_plant"), id("plasmatic_sapling"),
            id("soul_plant"), id("plasmatic_tall_plant"), id("tear_plant"), id("plasmatic_vine"),
            id("profane_hanging_moss"), id("profane_leaf_litter"), id("profane_leaves"), id("profane_sapling"),
            id("scary_profane_leaves"), id("profane_short_grass"), id("profane_tall_grass"), id("profane_vine"));

    private ProfaneTreeGrowth() {
    }

    static boolean isAirOrWater(BlockState state) {
        return state.isAir() || state.is(Blocks.WATER);
    }

    static void grow(ServerLevel level, BlockPos pos, RandomSource random, Family family) {
        int index = random.nextInt(family.anchors.size());
        var tree = family.anchors.get(index);
        var rotation = ROTATIONS.get(random.nextInt(ROTATIONS.size()));
        var templateId = id(family.path + "/trees/" + (index + 1) + "/1");
        var template = level.getStructureTemplateManager().get(templateId).orElse(null);
        if (template == null) {
            return;
        }

        var size = template.getSize();
        // Bedrock measures the configured anchor from the far X/Z corner at rotation zero.
        var anchor = new BlockPos(size.getX() - 1 - tree.x, 0, size.getZ() - 1 - tree.z);
        var pivot = pos.subtract(StructureTemplate.transform(anchor, Mirror.NONE, rotation, BlockPos.ZERO));
        var settings = new StructurePlaceSettings().setRotation(rotation);
        var bounds = template.getBoundingBox(settings, pivot);
        var min = new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ());
        var max = new BlockPos(bounds.maxX(), bounds.maxY(), bounds.maxZ());
        if (level.isOutsideBuildHeight(min) || level.isOutsideBuildHeight(max)) {
            return;
        }
        for (var cell : BlockPos.betweenClosed(min, max)) {
            if (!level.isLoaded(cell)) {
                return;
            }
            var state = level.getBlockState(cell);
            if (!isAirOrWater(state) && !REPLACEABLE.contains(BuiltInRegistries.BLOCK.getKey(state.getBlock()))) {
                return;
            }
        }
        template.placeInWorld(level, pivot, pivot, settings, random, Block.UPDATE_ALL);
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }

    private record Anchor(int x, int z) {}
}
