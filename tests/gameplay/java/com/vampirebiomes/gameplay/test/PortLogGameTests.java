package com.vampirebiomes.gameplay.test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PortLogGameTests implements ModInitializer {
    private static final BlockPos POS = new BlockPos(8, 3, 8);
    private static final Identifier DEAD_LOG = logId("dead_log");
    private static final Identifier STRIPPED_DEAD_LOG = logId("stripped_dead_log");
    private static final Identifier PROFANE_LOG = logId("profane_log");
    private static final Identifier STRIPPED_PROFANE_LOG = logId("stripped_profane_log");
    private static final Identifier DEAD_WOOD = logId("dead_wood");
    private static final Identifier STRIPPED_DEAD_WOOD = logId("stripped_dead_wood");
    private static final Identifier PROFANE_WOOD = logId("profane_wood");
    private static final Identifier STRIPPED_PROFANE_WOOD = logId("stripped_profane_wood");
    private static final Identifier PLASMATIC_LOG = logId("plasmatic_log");
    private static final Identifier STRIPPED_PLASMATIC_LOG = logId("stripped_plasmatic_log");
    private static final Identifier PLASMATIC_WOOD = logId("plasmatic_wood");
    private static final Identifier STRIPPED_PLASMATIC_WOOD = logId("stripped_plasmatic_wood");
    private static final Identifier DEAD_PLANKS = logId("dead_planks");
    private static final Identifier PROFANE_PLANKS = logId("profane_planks");
    private static final Identifier CHISELED_DEAD_PLANKS = logId("chiseled_dead_planks");
    private static final Identifier PLASMATIC_PLANKS = logId("plasmatic_planks");

    @Override
    public void onInitialize() {
        register("port_log_registration", PortLogGameTests::registration);
        register("port_log_dead_placement", test -> placement(test, DEAD_LOG, STRIPPED_DEAD_LOG));
        register("port_log_profane_placement", test -> placement(test, PROFANE_LOG, STRIPPED_PROFANE_LOG));
        register("port_log_dead_stripping", test -> stripping(test, block(test, DEAD_LOG), STRIPPED_DEAD_LOG));
        register("port_log_profane_stripping", test -> stripping(test, block(test, PROFANE_LOG), STRIPPED_PROFANE_LOG));
        register("port_log_vanilla_stripping", test -> stripping(test, Blocks.OAK_LOG,
                Identifier.withDefaultNamespace("stripped_oak_log")));
        register("port_wood_registration", test -> registration(test,
                List.of(DEAD_WOOD, STRIPPED_DEAD_WOOD, PROFANE_WOOD, STRIPPED_PROFANE_WOOD)));
        register("port_wood_dead_placement", test -> placement(test, DEAD_WOOD, STRIPPED_DEAD_WOOD));
        register("port_wood_profane_placement", test -> placement(test, PROFANE_WOOD, STRIPPED_PROFANE_WOOD));
        register("port_wood_dead_stripping", test -> stripping(test, block(test, DEAD_WOOD), STRIPPED_DEAD_WOOD));
        register("port_wood_profane_stripping", test -> stripping(test, block(test, PROFANE_WOOD), STRIPPED_PROFANE_WOOD));
        register("port_wood_dead_recipe", test -> woodRecipe(test, DEAD_WOOD, DEAD_LOG, STRIPPED_DEAD_LOG, PROFANE_LOG));
        register("port_wood_profane_recipe", test -> woodRecipe(test, PROFANE_WOOD, PROFANE_LOG, STRIPPED_PROFANE_LOG, DEAD_LOG));
        register("port_wood_no_stripped_recipes", PortLogGameTests::noStrippedWoodRecipes);
        register("port_plank_dead_recipe", test -> plankRecipe(test, DEAD_PLANKS, DEAD_WOOD,
                List.of(DEAD_LOG, STRIPPED_DEAD_LOG, STRIPPED_DEAD_WOOD),
                List.of(PROFANE_LOG, STRIPPED_PROFANE_LOG, PROFANE_WOOD, STRIPPED_PROFANE_WOOD)));
        register("port_plank_profane_recipe", test -> plankRecipe(test, PROFANE_PLANKS, PROFANE_WOOD,
                List.of(PROFANE_LOG, STRIPPED_PROFANE_LOG, STRIPPED_PROFANE_WOOD),
                List.of(DEAD_LOG, STRIPPED_DEAD_LOG, DEAD_WOOD, STRIPPED_DEAD_WOOD)));
        register("port_plank_chiseled_recipe", PortLogGameTests::chiseledPlankRecipe);
        register("port_branch_dead_profane_recipes", test -> {
            branchRecipes(test, "dead");
            branchRecipes(test, "profane");
            test.succeed();
        });
        registerPlankShapes("dead", DEAD_PLANKS, PROFANE_PLANKS);
        registerPlankShapes("profane", PROFANE_PLANKS, DEAD_PLANKS);
        registerFences("dead", DEAD_PLANKS, PROFANE_PLANKS);
        registerFences("profane", PROFANE_PLANKS, DEAD_PLANKS);
        register("port_plasmatic_registration", test -> registration(test,
                List.of(PLASMATIC_LOG, STRIPPED_PLASMATIC_LOG, PLASMATIC_WOOD, STRIPPED_PLASMATIC_WOOD)));
        register("port_plasmatic_log_placement", test -> placement(test, PLASMATIC_LOG, STRIPPED_PLASMATIC_LOG));
        register("port_plasmatic_wood_placement", test -> placement(test, PLASMATIC_WOOD, STRIPPED_PLASMATIC_WOOD));
        register("port_plasmatic_log_stripping", test -> stripping(test, block(test, PLASMATIC_LOG), STRIPPED_PLASMATIC_LOG));
        register("port_plasmatic_wood_stripping", test -> stripping(test, block(test, PLASMATIC_WOOD), STRIPPED_PLASMATIC_WOOD));
        register("port_plasmatic_wood_recipe", test -> woodRecipe(test, PLASMATIC_WOOD, PLASMATIC_LOG,
                STRIPPED_PLASMATIC_LOG, DEAD_LOG));
        register("port_plasmatic_no_stripped_wood_recipe", PortLogGameTests::noStrippedPlasmaticWoodRecipe);
        registerPlasmaticPlanks();
        register("port_branch_dead_placement", test -> branchPlacement(test, "dead", "profane"));
        register("port_branch_profane_placement", test -> branchPlacement(test, "profane", "plasmatic"));
        register("port_branch_plasmatic_placement", test -> branchPlacement(test, "plasmatic", "dead"));
        register("port_branch_fuel", PortLogGameTests::branchFuel);
        register("port_plasmatic_nucleus_placement", NucleusTests::placement);
        register("port_plasmatic_nucleus_fuel", NucleusTests::fuel);
        register("port_plasmatic_nucleus_smelting", NucleusTests::smelting);
        register("port_plasmatic_nucleus_unlock", NucleusTests::unlock);
        register("port_branch_plasmatic_recipes", test -> {
            branchRecipes(test, "plasmatic");
            test.succeed();
        });
        register("port_profane_vine_placement", PortLogGameTests::profaneVinePlacement);
        register("port_profane_vine_water", PortLogGameTests::profaneVineWater);
        register("port_profane_vine_mining", PortLogGameTests::profaneVineMining);
        register("port_profane_short_grass_placement", ProfaneShortGrassTests::placement);
        register("port_profane_short_grass_water", ProfaneShortGrassTests::water);
        register("port_profane_short_grass_loot", ProfaneShortGrassTests::loot);
        var longGrass = logId("profane_long_grass");
        register("port_profane_long_grass_placement", test -> ProfaneShortGrassTests.placement(test, longGrass));
        register("port_profane_long_grass_water", test -> ProfaneShortGrassTests.water(test, longGrass));
        register("port_profane_long_grass_loot", test -> ProfaneShortGrassTests.loot(test, longGrass));
        register("port_profane_grass_soil_properties", ProfaneGrassSoilTests::properties);
        register("port_profane_grass_soil_plants", ProfaneGrassSoilTests::plants);
        register("port_dead_tall_grass_pair", TallGrassFamilyTests::deadTallGrass);
        register("port_profane_tall_grass_pair", TallGrassFamilyTests::profaneTallGrass);
        register("port_dead_tall_grass_shears", TallGrassShearsTests::deadTallGrass);
        register("port_profane_tall_grass_shears", TallGrassShearsTests::profaneTallGrass);
        register("port_dead_tall_grass_seeds", TallGrassSeedTests::deadTallGrass);
        register("port_profane_tall_grass_seeds", TallGrassSeedTests::profaneTallGrass);
        register("port_profane_grass_soil_loot", ProfaneGrassSoilTests::loot);
        register("port_profane_grass_soil_hoe", ProfaneGrassSoilTests::hoe);
        register("port_profane_grass_soil_cover", ProfaneGrassSoilTests::cover);
        register("port_dead_grass_soil_properties", ProfaneGrassSoilTests::deadProperties);
        register("port_dead_grass_soil_loot", ProfaneGrassSoilTests::deadLoot);
        register("port_dead_grass_soil_tools", ProfaneGrassSoilTests::deadTools);
        register("port_dead_grass_soil_cover", ProfaneGrassSoilTests::deadCover);
        register("port_plasmatic_grass_soil_properties", ProfaneGrassSoilTests::plasmaticProperties);
        register("port_plasmatic_grass_soil_loot", ProfaneGrassSoilTests::plasmaticLoot);
        register("port_plasmatic_grass_soil_tools", ProfaneGrassSoilTests::plasmaticTools);
        register("port_plasmatic_grass_soil_cover", ProfaneGrassSoilTests::plasmaticCover);
        var darkMushroom = logId("dark_mushroom");
        register("port_dark_mushroom_placement", test -> ProfaneShortGrassTests.placement(test, darkMushroom,
                List.of(logId("profane_grass"))));
        register("port_dark_mushroom_water", test -> ProfaneShortGrassTests.water(test, darkMushroom));
        register("port_dark_mushroom_pot", test -> ProfaneSaplingPotTests.potting(test, darkMushroom,
                logId("potted_dark_mushroom")));
        for (var name : List.of("profane_bush", "messy_profane_bush")) {
            var bush = logId(name);
            var variant = name.equals("profane_bush") ? "plain" : "messy";
            var prefix = "port_profane_bush_block_" + variant;
            register(prefix + "_placement", test -> ProfaneShortGrassTests.placement(test, bush,
                    List.of(logId("profane_grass"))));
            register(prefix + "_water", test -> ProfaneShortGrassTests.water(test, bush));
            register(prefix + "_loot", test -> ProfaneShortGrassTests.loot(test, bush));
        }
        register("port_profane_sapling_placement", ProfaneSaplingTests::placement);
        register("port_profane_sapling_water", ProfaneSaplingTests::water);
        register("port_profane_sapling_pot", ProfaneSaplingPotTests::potting);
        register("port_profane_sapling_growth_random_tick", ProfaneSaplingGrowthTests::randomGrowth);
        register("port_profane_sapling_growth_bonemeal", ProfaneSaplingGrowthTests::bonemealGrowth);
        register("port_profane_sapling_growth_rejection", ProfaneSaplingGrowthTests::rejection);
        register("port_dead_sapling_placement", DeadSaplingTests::placement);
        register("port_dead_sapling_pot", DeadSaplingTests::potting);
        register("port_dead_sapling_growth", DeadSaplingTests::randomGrowth);
        register("port_dead_sapling_bonemeal", DeadSaplingTests::bonemealGrowth);
        register("port_dead_sapling_obstruction", DeadSaplingTests::obstruction);
        register("port_profane_leaves_placement", ProfaneLeavesTests::placement);
        register("port_profane_leaves_shears", ProfaneLeavesTests::shears);
        register("port_profane_leaves_decay", ProfaneLeavesTests::decay);
        register("port_dead_tree_block_leaves", DeadTreeBlockTests::leaves);
        register("port_dead_tree_block_side_flower", DeadTreeBlockTests::sideFlower);
        for (int group : List.of(1, 4, 5, 8, 9, 11)) {
            register("port_vined_fallen_log_" + group, test -> VinedFallenLogTests.placeRotations(test, group, false));
        }
        for (int group : List.of(3, 7, 10, 12)) {
            register("port_leafy_fallen_log_" + group, test -> VinedFallenLogTests.placeRotations(test, group, true));
        }
        register("port_profane_portals", ProfanePortalPlacementTests::placeRotations);
        register("port_torchiere_placement", TorchiereTests::placement);
        register("port_torchiere_recipe", TorchiereTests::recipe);
        register("port_decorative_pot_placement", DecorativePotTests::placement);
        register("port_decorative_pot_recipe", PortLogGameTests::decorativePotRecipe);
        register("port_profane_chest_recipe", PortLogGameTests::profaneChestRecipe);
        register("port_profane_chest_inventory", ProfaneChestTests::inventory);
        register("port_profane_chest_facing", ProfaneChestTests::facing);
        register("port_profane_chest_round_trip", ProfaneChestTests::roundTrip);
        register("port_vampire_hunter_registration", VampireHunterTests::registration);
        register("port_vampire_hunter_variants", VampireHunterTests::variants);
        register("port_vampire_hunter_spawn_roles", VampireHunterTests::spawnRoles);
        register("port_vampire_hunter_stored_roles", VampireHunterTests::storedRoles);
        register("port_vampire_hunter_legacy_role_absent", VampireHunterTests::legacyRoleAbsent);
        register("port_vampire_hunter_spawn_equipment", VampireHunterTests::spawnEquipment);
        register("port_vampire_hunter_spawn_egg", VampireHunterTests::spawnEgg);
        register("port_vampire_hunter_natural_substrates", HunterPlacementTests::substrates);
        register("port_vampire_hunter_natural_surface", HunterPlacementTests::surface);
        register("port_vampire_hunter_natural_brightness", HunterPlacementTests::brightness);
        register("port_vampire_hunter_natural_weather", HunterPlacementTests::weather);
        register("port_vampire_hunter_biome_spawn_lists", HunterBiomeSpawnTests::spawnLists);
        register("port_vampire_hunter_density_threshold", HunterDensityTests::threshold);
        register("port_vampire_hunter_density_chunks", HunterDensityTests::chunkBoundary);
        register("port_vampire_hunter_density_origin_reload", HunterDensityTests::originAndReload);
        register("port_vampire_hunter_native_spawn", HunterNaturalSpawnTests::nativeCategoryAttempts);
        register("port_vampire_hunter_tagged_player_acquisition", HunterTargetTests::taggedPlayerAcquisition);
        register("port_vampire_hunter_player_retaliation", HunterTargetTests::playerRetaliation);
        register("port_vampire_hunter_melee_action", test -> HunterTargetTests.meleeAction(test, "melee"));
        register("port_vampire_hunter_ranged_no_melee_action", test -> HunterTargetTests.meleeAction(test, "ranged"));
        register("port_vampire_hunter_legacy_no_melee_action", test -> HunterTargetTests.meleeAction(test, null));
        register("port_vampire_hunter_ranged_action", test -> HunterTargetTests.rangedAction(test, "ranged", true));
        register("port_vampire_hunter_ranged_requires_crossbow", test -> HunterTargetTests.rangedAction(test, "ranged", false));
        register("port_vampire_hunter_melee_no_ranged_action", test -> HunterTargetTests.rangedAction(test, "melee", true));
        register("port_vampire_hunter_legacy_no_ranged_action", test -> HunterTargetTests.rangedAction(test, null, true));
        for (int group : List.of(1, 2, 3, 4, 5, 6, 7, 8, 9)) {
            register("port_profane_dry_lake_" + group, test -> ProfaneDryLakePlacementTests.placeRotations(test, group));
        }
        for (int group : List.of(1, 2, 3, 4, 5, 6, 7)) {
            register("port_profane_tree_" + group, test -> ProfaneTreePlacementTests.placeRotations(test, group));
            register("port_dead_tree_placement_" + group, test -> DeadTreePlacementTests.placeRotations(test, group));
        }
        for (int group : List.of(2, 6)) {
            register("port_fallen_log_" + group + "_1", test -> fallenLog(test, group, 1, true, ".xxx.y", ".....y"));
            register("port_fallen_log_" + group + "_2", test -> fallenLog(test, group, 2, false, "y.zzz.", "y....."));
            register("port_fallen_log_" + group + "_3", test -> fallenLog(test, group, 3, true, "y.xxx.", "y....."));
            register("port_fallen_log_" + group + "_4", test -> fallenLog(test, group, 4, false, ".zzz.y", ".....y"));
        }
    }

    private static void profaneVinePlacement(GameTestHelper test) {
        var vine = shapeBlock(test, logId("profane_vine"), Block.class);
        var level = test.getLevel();
        var pos = test.absolutePos(POS);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var face : Direction.values()) {
                var support = POS.relative(face.getOpposite());
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(support, Blocks.STONE);
                var held = new ItemStack(vine);
                if (face.getAxis() == Direction.Axis.Y) {
                    var hand = InteractionHand.MAIN_HAND;
                    player.setItemInHand(hand, held);
                    var clicked = test.absolutePos(support);
                    var hit = new BlockHitResult(Vec3.atCenterOf(clicked).relative(face, 0.5), face, clicked, false);
                    var result = player.gameMode.useItemOn(player, level, held, hand, hit);
                    test.assertFalse(result.consumesAction(), "vine accepted vertical face " + face);
                    test.assertBlockPresent(Blocks.AIR, POS);
                    test.assertValueEqual(held.getCount(), 1, "rejected placement consumes no vine");
                } else {
                    click(test, player, held, support, face);
                    test.assertBlockPresent(vine, POS);
                    assertBranchState(test, "block_face", face);
                    test.assertTrue(held.isEmpty(), "successful placement consumes one vine");
                    var state = test.getBlockState(POS);
                    test.assertTrue(state.getCollisionShape(level, pos).isEmpty(), "vine collides on " + face);
                    var expected = switch (face) {
                        case NORTH -> new AABB(0, 0, 15 / 16.0, 1, 1, 1);
                        case SOUTH -> new AABB(0, 0, 0, 1, 1, 1 / 16.0);
                        case EAST -> new AABB(0, 0, 0, 1 / 16.0, 1, 1);
                        case WEST -> new AABB(15 / 16.0, 0, 0, 1, 1, 1);
                        default -> throw new AssertionError(face);
                    };
                    test.assertValueEqual(state.getShape(level, pos).bounds(), expected, "vine selection on " + face);
                    var replacement = new ItemStack(Blocks.STONE);
                    click(test, player, replacement, support, face);
                    test.assertBlockPresent(Blocks.STONE, POS);
                    test.assertTrue(replacement.isEmpty(), "replacement consumes one stone");
                }
                test.setBlock(support, Blocks.AIR);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void profaneVineMining(GameTestHelper test) {
        var vine = shapeBlock(test, logId("profane_vine"), Block.class);
        var level = test.getLevel();
        var absolute = test.absolutePos(POS);
        var area = new AABB(absolute).inflate(1);
        test.assertValueEqual(test.getBounds().intersect(area), area, "drop query inside fixture");
        test.assertTrue(level.areEntitiesActuallyLoadedAndTicking(ChunkPos.containing(absolute)),
                "vine mining chunk is not ready");
        var support = POS.east();
        test.setBlock(support, Blocks.STONE);
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var tool : List.of(Items.AIR, Items.IRON_AXE, Items.SHEARS)) {
                click(test, player, new ItemStack(vine), support, Direction.WEST);
                test.assertBlockPresent(vine, POS);
                player.setItemInHand(InteractionHand.MAIN_HAND,
                        tool == Items.AIR ? ItemStack.EMPTY : new ItemStack(tool));
                test.assertTrue(player.gameMode.destroyBlock(absolute), "vine was not broken with " + tool);
                test.assertBlockPresent(Blocks.AIR, POS);
                int count = tool == Items.SHEARS ? 1 : 0;
                var drops = level.getEntitiesOfClass(ItemEntity.class, area);
                test.assertValueEqual(drops.size(), count, "drop entities after mining with " + tool);
                test.assertItemEntityCountIs(vine.asItem(), POS, 1, count);
                drops.forEach(ItemEntity::discard);
            }
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void profaneVineWater(GameTestHelper test) {
        var vine = block(test, logId("profane_vine"));
        var source = POS.east();
        for (var cell : List.of(POS, source)) {
            test.setBlock(cell.below(), Blocks.STONE);
            test.setBlock(cell.north(), Blocks.STONE);
            test.setBlock(cell.south(), Blocks.STONE);
        }
        test.setBlock(POS.west(), Blocks.STONE);
        test.setBlock(source.east(), Blocks.STONE);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var held = new ItemStack(vine);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var support = test.absolutePos(POS.north());
        var hit = new BlockHitResult(Vec3.atCenterOf(support).relative(Direction.SOUTH, 0.5),
                Direction.SOUTH, support, false);
        test.assertTrue(held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "could not place vine before starting flow");
        test.assertBlockPresent(vine, POS);
        test.setBlock(source, Blocks.WATER);
        test.succeedWhen(() -> {
            var fluid = test.getLevel().getFluidState(test.absolutePos(POS));
            test.assertTrue(fluid.is(FluidTags.WATER) && !fluid.isSource(), "flowing water did not reach the vine");
            test.assertBlockPresent(Blocks.WATER, POS);
        });
    }

    // Original Bedrock coordinates (job-78): each row is one Y layer along the long axis.
    // Both groups have the same layout at each rotation; the third layer is entirely omitted.
    private static void fallenLog(GameTestHelper test, int group, int rotation, boolean alongX,
                                  String bottom, String middle) {
        var id = logId("profane/fallen_logs/" + group + "/" + rotation);
        var level = test.getLevel();
        var template = level.getStructureTemplateManager().get(id)
                .orElseThrow(() -> test.assertionException(id + " template not found"));
        var size = new Vec3i(alongX ? 6 : 1, 3, alongX ? 1 : 6);
        test.assertValueEqual(template.getSize(), size, id + " template dimensions");
        var origin = new BlockPos(1, 1, 1);
        var log = block(test, PROFANE_LOG).defaultBlockState();
        var marker = Blocks.STONE.defaultBlockState();
        for (int y = 0; y < size.getY(); y++) {
            for (int cell = 0; cell < 6; cell++) {
                test.setBlock(origin.offset(alongX ? cell : 0, y, alongX ? 0 : cell), marker);
            }
        }
        var absolute = test.absolutePos(origin);
        test.assertTrue(template.placeInWorld(level, absolute, absolute, new StructurePlaceSettings(),
                level.getRandom(), Block.UPDATE_ALL), id + " placement failed");
        var layers = List.of(bottom, middle, "......");
        for (int y = 0; y < size.getY(); y++) {
            for (int cell = 0; cell < 6; cell++) {
                var pos = origin.offset(alongX ? cell : 0, y, alongX ? 0 : cell);
                var expected = switch (layers.get(y).charAt(cell)) {
                    case 'x' -> log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
                    case 'y' -> log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
                    case 'z' -> log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
                    default -> marker;
                };
                test.assertBlockState(pos, expected);
            }
        }
        test.succeed();
    }

    private static void registerPlasmaticPlanks() {
        var slab = logId("plasmatic_planks_slab");
        var stair = logId("plasmatic_planks_stair");
        var fence = logId("plasmatic_planks_fence");
        var gate = logId("plasmatic_planks_fence_gate");
        register("port_plasmatic_plank_recipe", test -> plankRecipe(test, PLASMATIC_PLANKS, PLASMATIC_WOOD,
                List.of(PLASMATIC_LOG, STRIPPED_PLASMATIC_LOG, STRIPPED_PLASMATIC_WOOD),
                List.of(DEAD_LOG, STRIPPED_DEAD_LOG, DEAD_WOOD, STRIPPED_DEAD_WOOD,
                        PROFANE_LOG, STRIPPED_PROFANE_LOG, PROFANE_WOOD, STRIPPED_PROFANE_WOOD)));
        register("port_plasmatic_plank_placement", PortLogGameTests::plasmaticPlankPlacement);
        register("port_plasmatic_plank_slab_placement", test -> plankSlabPlacement(test, slab));
        register("port_plasmatic_plank_stair_placement", test -> plankStairPlacement(test, stair));
        register("port_plasmatic_plank_fence_interaction", test -> fenceInteraction(test, fence, gate));
        register("port_plasmatic_plank_slab_recipe", test -> plankShapeRecipe(test, slab, PLASMATIC_PLANKS,
                DEAD_PLANKS, false, PROFANE_PLANKS));
        register("port_plasmatic_plank_stair_recipe", test -> plankShapeRecipe(test, stair, PLASMATIC_PLANKS,
                DEAD_PLANKS, true, PROFANE_PLANKS));
        register("port_plasmatic_plank_fence_recipe", test -> fenceRecipe(test, fence, PLASMATIC_PLANKS,
                DEAD_PLANKS, false, PROFANE_PLANKS));
        register("port_plasmatic_plank_gate_recipe", test -> fenceRecipe(test, gate, PLASMATIC_PLANKS,
                DEAD_PLANKS, true, PROFANE_PLANKS));
    }

    private static void registerFences(String family, Identifier plank, Identifier otherPlank) {
        var fence = logId(plank.getPath() + "_fence");
        var gate = logId(plank.getPath() + "_fence_gate");
        var prefix = "port_fence_" + family;
        register(prefix + "_interaction", test -> fenceInteraction(test, fence, gate));
        register(prefix + "_recipe", test -> fenceRecipe(test, fence, plank, otherPlank, false));
        register(prefix + "_gate_recipe", test -> fenceRecipe(test, gate, plank, otherPlank, true));
    }

    private static void registerPlankShapes(String family, Identifier plank, Identifier otherPlank) {
        var slab = logId(plank.getPath() + "_slab");
        var stair = logId(plank.getPath() + "_stair");
        var prefix = "port_plank_shape_" + family;
        register(prefix + "_slab_placement", test -> plankSlabPlacement(test, slab));
        register(prefix + "_stair_placement", test -> plankStairPlacement(test, stair));
        register(prefix + "_slab_recipe", test -> plankShapeRecipe(test, slab, plank, otherPlank, false));
        register(prefix + "_stair_recipe", test -> plankShapeRecipe(test, stair, plank, otherPlank, true));
    }

    private static void register(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Identifier.fromNamespaceAndPath("vampirebiomes", name), test);
    }

    private static Identifier logId(String path) {
        return Identifier.fromNamespaceAndPath("bg_vampirebiome", path);
    }

    private static void registration(GameTestHelper test) {
        registration(test, List.of(DEAD_LOG, STRIPPED_DEAD_LOG, PROFANE_LOG, STRIPPED_PROFANE_LOG));
    }

    private static void registration(GameTestHelper test, List<Identifier> ids) {
        for (var id : ids) {
            var block = block(test, id);
            var item = BuiltInRegistries.ITEM.getOptional(id)
                    .orElseThrow(() -> test.assertionException(id + " item not registered"));
            test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(block), id, "distinct log block ID");
            test.assertValueEqual(BuiltInRegistries.ITEM.getKey(item), id, "distinct log item ID");
            test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block,
                    id + " item does not place its matching log");
            test.assertValueEqual(block.asItem(), item, id + " block-to-item mapping");
            test.assertTrue(block.defaultBlockState().is(BlockTags.MINEABLE_WITH_AXE), id + " missing axe mining tag");
        }
        test.succeed();
    }

    private static void placement(GameTestHelper test, Identifier unstripped, Identifier stripped) {
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var id : List.of(unstripped, stripped)) {
                var log = block(test, id);
                var item = BuiltInRegistries.ITEM.getOptional(id)
                        .orElseThrow(() -> test.assertionException(id + " item not registered"));
                for (var face : List.of(Direction.UP, Direction.WEST, Direction.NORTH)) {
                    var support = POS.relative(face.getOpposite());
                    test.setBlock(POS, Blocks.AIR);
                    test.setBlock(support, Blocks.STONE);
                    var stack = new ItemStack(item, 2);
                    click(test, player, stack, support, face);
                    test.assertBlockPresent(log, POS);
                    assertAxis(test, face.getAxis());
                    test.assertValueEqual(player.getMainHandItem().getCount(), 1, id + " placement consumes one log");
                }
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void stripping(GameTestHelper test, Block log, Identifier expected) {
        test.assertTrue(log.defaultBlockState().hasProperty(RotatedPillarBlock.AXIS), log + " has no axis");
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var axis : Direction.Axis.values()) {
                test.setBlock(POS, log.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis));
                var axe = new ItemStack(Items.IRON_AXE);
                click(test, player, axe, POS, Direction.WEST);
                var stripped = test.getBlockState(POS).getBlock();
                test.assertValueEqual(BuiltInRegistries.BLOCK.getKey(stripped), expected, log + " stripped block ID");
                assertAxis(test, axis);
                test.assertTrue(player.getMainHandItem().is(Items.IRON_AXE), "stripping keeps the axe in hand");
                test.assertValueEqual(player.getMainHandItem().getDamageValue(), 1, "stripping spends one durability");
            }
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void woodRecipe(GameTestHelper test, Identifier woodId, Identifier logId,
                                   Identifier strippedLogId, Identifier otherLogId) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var log = new ItemStack(block(test, logId).asItem());
        var strippedLog = new ItemStack(block(test, strippedLogId).asItem());
        var otherLog = new ItemStack(block(test, otherLogId).asItem());
        var input = CraftingInput.of(2, 2, List.of(log, log, log, log));
        var match = manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException(woodId + " recipe not found for four " + logId));
        test.assertValueEqual(match.id().identifier(), woodId, "wood recipe ID");
        var output = match.value().assemble(input);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(output.getItem()), woodId, "wood recipe output item");
        test.assertValueEqual(output.getCount(), 3, "wood recipe output count");
        for (var invalid : List.of(
                CraftingInput.of(2, 2, List.of(log, log, log, ItemStack.EMPTY)),
                CraftingInput.of(3, 2, List.of(log, log, log, log, ItemStack.EMPTY, ItemStack.EMPTY)),
                CraftingInput.of(2, 2, List.of(log, log, log, otherLog)),
                CraftingInput.of(2, 2, List.of(strippedLog, strippedLog, strippedLog, strippedLog)))) {
            test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, invalid, level)
                    .filter(recipe -> recipe.id().identifier().equals(woodId)).isPresent(),
                    woodId + " accepts the wrong logs or layout");
        }

        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, woodId);
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), woodId + " starts unlocked");
            for (var rejected : List.of(new ItemStack(Items.COBBLESTONE), otherLog, strippedLog, output)) {
                inventory.setItem(0, rejected);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, rejected);
                test.assertFalse(player.getRecipeBook().contains(key), woodId + " unlocked by " + rejected);
            }
            inventory.setItem(0, log);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, log);
            test.assertTrue(player.getRecipeBook().contains(key), woodId + " did not unlock on " + logId);
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void noStrippedWoodRecipes(GameTestHelper test) {
        assertNoStrippedWoodRecipe(test, STRIPPED_DEAD_LOG, STRIPPED_DEAD_WOOD);
        assertNoStrippedWoodRecipe(test, STRIPPED_PROFANE_LOG, STRIPPED_PROFANE_WOOD);
        test.succeed();
    }

    private static void noStrippedPlasmaticWoodRecipe(GameTestHelper test) {
        var server = test.getLevel().getServer();
        var recipeKey = ResourceKey.<Recipe<?>>create(Registries.RECIPE, STRIPPED_PLASMATIC_WOOD);
        test.assertTrue(server.getRecipeManager().byKey(recipeKey).isEmpty(),
                STRIPPED_PLASMATIC_WOOD + " deprecated recipe is active");
        var unlockId = logId("recipes/building_blocks/stripped_plasmatic_wood");
        test.assertTrue(server.getAdvancements().get(unlockId) == null, unlockId + " deprecated unlock is active");
        // The absence check can pass before the stripped log itself is ported.
        BuiltInRegistries.ITEM.getOptional(STRIPPED_PLASMATIC_LOG).ifPresent(item ->
                assertNoStrippedWoodRecipe(test, STRIPPED_PLASMATIC_LOG, STRIPPED_PLASMATIC_WOOD));
        test.succeed();
    }

    private static void assertNoStrippedWoodRecipe(GameTestHelper test, Identifier logId, Identifier woodId) {
        var level = test.getLevel();
        var manager = level.getServer().getRecipeManager();
        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, woodId);
        test.assertTrue(manager.byKey(key).isEmpty(), woodId + " deprecated recipe is active");
        var log = new ItemStack(block(test, logId).asItem());
        var input = CraftingInput.of(2, 2, List.of(log, log, log, log));
        test.assertFalse(manager.getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(recipe -> BuiltInRegistries.ITEM.getKey(recipe.value().assemble(input).getItem()))
                .filter(woodId::equals).isPresent(), woodId + " can be crafted from " + logId);
    }

    private static void plankRecipe(GameTestHelper test, Identifier planksId, Identifier normalWood,
                                    List<Identifier> otherAccepted, List<Identifier> otherFamily) {
        var wood = new ItemStack(block(test, normalWood).asItem());
        assertPlankCraft(test, planksId, CraftingInput.of(1, 1, List.of(wood)), 4);
        var rejectedUnlocks = new ArrayList<ItemStack>();
        for (var id : otherAccepted) {
            var input = new ItemStack(block(test, id).asItem());
            assertPlankCraft(test, planksId, CraftingInput.of(1, 1, List.of(input)), 4);
            rejectedUnlocks.add(input);
        }
        var rejectedInputs = new ArrayList<ItemStack>();
        for (var id : otherFamily) {
            rejectedInputs.add(new ItemStack(block(test, id).asItem()));
        }
        for (var oak : List.of(Items.OAK_LOG, Items.STRIPPED_OAK_LOG, Items.OAK_WOOD, Items.STRIPPED_OAK_WOOD)) {
            rejectedInputs.add(new ItemStack(oak));
        }
        for (var input : rejectedInputs) {
            assertNoPlankCraft(test, planksId, CraftingInput.of(1, 1, List.of(input)));
        }
        rejectedUnlocks.addAll(rejectedInputs);
        rejectedUnlocks.add(new ItemStack(block(test, planksId).asItem()));
        assertPlankUnlock(test, planksId, wood, rejectedUnlocks);
        test.succeed();
    }

    private static void chiseledPlankRecipe(GameTestHelper test) {
        var plank = new ItemStack(block(test, DEAD_PLANKS).asItem());
        var profane = new ItemStack(block(test, PROFANE_PLANKS).asItem());
        var oak = new ItemStack(Items.OAK_PLANKS);
        var empty = ItemStack.EMPTY;
        assertPlankCraft(test, CHISELED_DEAD_PLANKS,
                CraftingInput.of(3, 3, List.of(plank, empty, plank, empty, plank, empty, plank, empty, plank)), 1);
        for (var invalid : List.of(
                CraftingInput.of(3, 3, List.of(plank, empty, plank, empty, empty, empty, plank, empty, plank)),
                CraftingInput.of(3, 3, List.of(empty, plank, empty, plank, plank, plank, empty, plank, empty)),
                CraftingInput.of(3, 3, List.of(plank, empty, plank, empty, profane, empty, plank, empty, plank)))) {
            assertNoPlankCraft(test, CHISELED_DEAD_PLANKS, invalid);
        }
        assertPlankUnlock(test, CHISELED_DEAD_PLANKS, plank,
                List.of(profane, oak, new ItemStack(block(test, CHISELED_DEAD_PLANKS).asItem())));
        test.succeed();
    }

    private static void profaneChestRecipe(GameTestHelper test) {
        var id = logId("profane_chest");
        var plank = new ItemStack(block(test, PROFANE_PLANKS));
        var chest = new ItemStack(Items.CHEST);
        var other = new ItemStack(Items.OAK_PLANKS);
        assertPlankCraft(test, id, CraftingInput.of(3, 3,
                List.of(plank, plank, plank, plank, chest, plank, plank, plank, plank)), 1);
        for (var invalid : List.of(
                CraftingInput.of(3, 3, List.of(plank, plank, plank, plank, ItemStack.EMPTY, plank, plank, plank, plank)),
                CraftingInput.of(3, 3, List.of(plank, plank, plank, plank, plank, chest, plank, plank, plank)),
                CraftingInput.of(3, 3, List.of(plank, plank, plank, plank, chest, plank, plank, plank, other)),
                CraftingInput.of(3, 3, List.of(other, other, other, other, chest, other, other, other, other)))) {
            assertNoPlankCraft(test, id, invalid);
        }
        assertPlankUnlock(test, id, plank, List.of(chest, other));
        test.succeed();
    }

    private static void decorativePotRecipe(GameTestHelper test) {
        var pot = logId("pot");
        var brick = new ItemStack(Items.BRICK);
        var netherBrick = new ItemStack(Items.NETHER_BRICK);
        var empty = ItemStack.EMPTY;
        assertPlankCraft(test, pot, CraftingInput.of(3, 3,
                List.of(brick, brick, brick, brick, empty, brick, brick, brick, brick)), 1);
        for (var invalid : List.of(
                CraftingInput.of(3, 3, List.of(brick, brick, brick, brick, brick, brick, brick, brick, brick)),
                CraftingInput.of(3, 3, List.of(brick, brick, brick, brick, empty, brick, brick, brick, empty)),
                CraftingInput.of(3, 3, List.of(brick, brick, brick, brick, empty, brick, brick, brick, netherBrick)))) {
            assertNoPlankCraft(test, pot, invalid);
        }
        assertPlankUnlock(test, pot, brick, List.of(netherBrick, new ItemStack(Items.BRICKS)));
        test.succeed();
    }

    private static void assertPlankCraft(GameTestHelper test, Identifier id, CraftingInput input, int count) {
        var level = test.getLevel();
        var match = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> test.assertionException(id + " recipe not found"));
        test.assertValueEqual(match.id().identifier(), id, "plank recipe ID");
        var output = match.value().assemble(input);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(output.getItem()), id, "plank recipe output item");
        test.assertValueEqual(output.getCount(), count, "plank recipe output count");
        var block = block(test, id);
        test.assertTrue(output.getItem() instanceof BlockItem item && item.getBlock() == block,
                id + " result does not place its registered block");
        test.assertValueEqual(block.asItem(), output.getItem(), id + " block-to-item mapping");
    }

    private static void assertNoPlankCraft(GameTestHelper test, Identifier id, CraftingInput input) {
        var level = test.getLevel();
        test.assertTrue(level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .filter(recipe -> recipe.id().identifier().equals(id)).isEmpty(), id + " accepted an invalid input");
    }

    private static void assertPlankUnlock(GameTestHelper test, Identifier id, ItemStack unlock,
                                          List<ItemStack> rejected) {
        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, id);
        var player = test.makeMockServerPlayerInLevel();
        try {
            var inventory = player.getInventory();
            test.assertFalse(player.getRecipeBook().contains(key), id + " starts unlocked");
            for (var stack : rejected) {
                inventory.setItem(0, stack);
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, stack);
                test.assertFalse(player.getRecipeBook().contains(key), id + " unlocked by " + stack);
            }
            inventory.setItem(0, unlock);
            CriteriaTriggers.INVENTORY_CHANGED.trigger(player, inventory, unlock);
            test.assertTrue(player.getRecipeBook().contains(key), id + " did not unlock on " + unlock);
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    private static void branchFuel(GameTestHelper test) {
        var level = test.getLevel();
        var fuels = List.of("dead_branch", "profane_branch", "plasmatic_branch");
        var positions = List.of(POS, POS.east(), POS.east(2));
        for (int i = 0; i < fuels.size(); i++) {
            var pos = positions.get(i);
            var fuel = block(test, logId(fuels.get(i))).asItem();
            test.setBlock(pos, Blocks.FURNACE);
            if (!(level.getBlockEntity(test.absolutePos(pos)) instanceof FurnaceBlockEntity furnace)) {
                throw test.assertionException("Missing furnace for " + fuels.get(i));
            }
            furnace.setItem(0, new ItemStack(Items.IRON_ORE, 2));
            furnace.setItem(1, new ItemStack(fuel));
        }

        var firstLit = new long[] {-1, -1, -1};
        var burnTicks = new long[] {-1, -1, -1};
        test.succeedWhen(() -> {
            // Record every furnace before asserting so one pending furnace cannot hide another's first tick.
            var tick = level.getGameTime();
            for (int i = 0; i < fuels.size(); i++) {
                var lit = test.getBlockState(positions.get(i)).getValue(BlockStateProperties.LIT);
                if (lit && firstLit[i] < 0) {
                    firstLit[i] = tick;
                } else if (!lit && firstLit[i] >= 0 && burnTicks[i] < 0) {
                    burnTicks[i] = tick - firstLit[i];
                }
            }
            for (int i = 0; i < fuels.size(); i++) {
                test.assertTrue(firstLit[i] >= 0, fuels.get(i) + " did not ignite a furnace");
                test.assertTrue(burnTicks[i] >= 0, fuels.get(i) + " furnace has not extinguished");
                test.assertValueEqual(burnTicks[i], 300L, fuels.get(i) + " furnace burn ticks");
            }
        });
    }

    private static void branchRecipes(GameTestHelper test, String family) {
        var branch = new ItemStack(block(test, logId(family + "_branch")).asItem());
        var rejected = new ArrayList<ItemStack>();
        for (var other : List.of("dead", "profane", "plasmatic")) {
            if (!family.equals(other)) {
                rejected.add(new ItemStack(block(test, logId(other + "_branch")).asItem()));
            }
        }
        rejected.add(new ItemStack(Items.STICK));
        assertBranchRecipe(test, logId(family + "_planks_small"), logId(family + "_planks"), branch, rejected);
        assertBranchRecipe(test, logId("stick_from_" + family + "_branch"),
                Identifier.withDefaultNamespace("stick"), branch, rejected);
    }

    private static void assertBranchRecipe(GameTestHelper test, Identifier id, Identifier resultId,
                                           ItemStack branch, List<ItemStack> rejected) {
        var level = test.getLevel();
        var key = ResourceKey.<Recipe<?>>create(Registries.RECIPE, id);
        var recipe = level.getServer().getRecipeManager().byKey(key)
                .orElseThrow(() -> test.assertionException(id + " recipe not found")).value();
        if (!(recipe instanceof CraftingRecipe crafting)) {
            throw test.assertionException(id + " is not a crafting recipe");
        }
        var input = CraftingInput.of(1, 1, List.of(branch));
        test.assertTrue(crafting.matches(input, level), id + " does not match a single branch");
        var output = crafting.assemble(input);
        test.assertValueEqual(BuiltInRegistries.ITEM.getKey(output.getItem()), resultId, id + " result item");
        test.assertValueEqual(output.getCount(), 2, id + " result count");
        for (var wrong : rejected) {
            test.assertFalse(crafting.matches(CraftingInput.of(1, 1, List.of(wrong)), level), id + " accepts " + wrong);
        }
        test.assertFalse(crafting.matches(CraftingInput.of(2, 1, List.of(branch, branch)), level),
                id + " accepts two branches");
        assertPlankUnlock(test, id, branch, rejected);
    }

    private static void branchPlacement(GameTestHelper test, String family, String otherFamily) {
        var branch = shapeBlock(test, logId(family + "_branch"), Block.class);
        var other = block(test, logId(otherFamily + "_branch"));
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            for (var face : Direction.values()) {
                var support = POS.relative(face.getOpposite());
                test.setBlock(POS, Blocks.AIR);
                test.setBlock(support, Blocks.STONE);
                click(test, player, new ItemStack(branch), support, face);
                test.assertBlockPresent(branch, POS);
                assertBranchState(test, "block_face", face);
                for (var name : List.of("vertical_connected", "east_connected", "west_connected",
                        "north_connected", "south_connected")) {
                    assertBranchState(test, name, false);
                }
                test.assertTrue(player.getMainHandItem().isEmpty(), "branch placement consumes one item");
                test.setBlock(support, Blocks.AIR);
            }

            test.setBlock(POS, Blocks.AIR);
            test.setBlock(POS.below(), Blocks.STONE);
            click(test, player, new ItemStack(branch), POS.below(), Direction.UP);
            var neighbor = other.defaultBlockState();
            var faceProperty = branchProperty(test, neighbor, "block_face");
            test.setBlock(POS.east(), withBranchFace(neighbor, faceProperty, "north"));
            assertBranchState(test, "west_connected", false);
            test.setBlock(POS.east(), withBranchFace(neighbor, faceProperty, "east"));
            assertBranchState(test, "west_connected", true);
            assertBranchState(test, "east_connected", false);
            test.setBlock(POS.east(), Blocks.AIR);
            assertBranchState(test, "west_connected", false);

            test.setBlock(POS.above(), withBranchFace(neighbor, faceProperty, "up"));
            assertBranchState(test, "vertical_connected", false);
            test.setBlock(POS.above(), withBranchFace(neighbor, faceProperty, "north"));
            assertBranchState(test, "vertical_connected", true);
            test.setBlock(POS.above(), Blocks.AIR);
            assertBranchState(test, "vertical_connected", false);
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static Property<?> branchProperty(GameTestHelper test, BlockState state, String name) {
        return state.getProperties().stream().filter(property -> property.getName().equals(name)).findFirst()
                .orElseThrow(() -> test.assertionException(state + " missing property " + name));
    }

    private static <T extends Comparable<T>> BlockState withBranchFace(BlockState state, Property<T> property,
                                                                        String face) {
        return state.setValue(property, property.getValue(face).orElseThrow());
    }

    private static void assertBranchState(GameTestHelper test, String name, Object expected) {
        var state = test.getBlockState(POS);
        var property = branchProperty(test, state, name);
        test.assertValueEqual(state.getValue(property), expected, name);
    }

    private static void plankShapeRecipe(GameTestHelper test, Identifier id, Identifier plankId,
                                         Identifier otherId, boolean stair, Identifier... additionalSpecies) {
        var plank = new ItemStack(block(test, plankId).asItem());
        var other = new ItemStack(block(test, otherId).asItem());
        var empty = ItemStack.EMPTY;
        if (stair) {
            assertPlankCraft(test, id, stairInput(plank, plank), 4);
            assertNoPlankCraft(test, id, stairInput(other, other));
            assertNoPlankCraft(test, id, stairInput(plank, other));
            assertNoPlankCraft(test, id, stairInput(plank, empty));
            assertNoPlankCraft(test, id, CraftingInput.of(3, 2, List.of(plank, plank, plank, plank, plank, plank)));
        } else {
            assertPlankCraft(test, id, CraftingInput.of(3, 1, List.of(plank, plank, plank)), 6);
            assertNoPlankCraft(test, id, CraftingInput.of(3, 1, List.of(other, other, other)));
            assertNoPlankCraft(test, id, CraftingInput.of(3, 1, List.of(plank, plank, other)));
            assertNoPlankCraft(test, id, CraftingInput.of(2, 1, List.of(plank, plank)));
            assertNoPlankCraft(test, id, CraftingInput.of(1, 3, List.of(plank, plank, plank)));
        }
        var rejectedUnlocks = new ArrayList<>(List.of(other, new ItemStack(Items.OAK_PLANKS)));
        for (var species : additionalSpecies) {
            var wrong = new ItemStack(block(test, species).asItem());
            assertNoPlankCraft(test, id, stair ? stairInput(wrong, wrong)
                    : CraftingInput.of(3, 1, List.of(wrong, wrong, wrong)));
            assertNoPlankCraft(test, id, stair ? stairInput(plank, wrong)
                    : CraftingInput.of(3, 1, List.of(plank, plank, wrong)));
            rejectedUnlocks.add(wrong);
        }
        assertPlankUnlock(test, id, plank, rejectedUnlocks);
        test.succeed();
    }

    private static CraftingInput stairInput(ItemStack plank, ItemStack last) {
        var empty = ItemStack.EMPTY;
        return CraftingInput.of(3, 3, List.of(plank, empty, empty, plank, plank, empty, plank, plank, last));
    }

    private static void plasmaticPlankPlacement(GameTestHelper test) {
        var plank = shapeBlock(test, PLASMATIC_PLANKS, Block.class);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        test.setBlock(POS.below(), Blocks.STONE);
        test.setBlock(POS, Blocks.AIR);
        var held = new ItemStack(plank);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        placeShape(test, player, POS.below(), Direction.UP, 1);
        test.assertBlockPresent(plank, POS);
        test.assertTrue(held.isEmpty(), "plank placement consumes one item");
        test.succeed();
    }

    private static void plankSlabPlacement(GameTestHelper test, Identifier id) {
        var slab = shapeBlock(test, id, SlabBlock.class);
        var state = slab.defaultBlockState().setValue(SlabBlock.WATERLOGGED, false);
        for (var face : List.of(Direction.UP, Direction.DOWN)) {
            var half = face == Direction.UP ? SlabType.BOTTOM : SlabType.TOP;
            var support = POS.relative(face.getOpposite());
            test.setBlock(POS, Blocks.AIR);
            test.setBlock(support, Blocks.STONE);
            var held = new ItemStack(slab, 2);
            var player = test.makeMockPlayer(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            placeShape(test, player, support, face, face == Direction.UP ? 1 : 0);
            test.assertBlockState(POS, state.setValue(SlabBlock.TYPE, half));
            test.assertValueEqual(held.getCount(), 1, "single slab consumes one item");
            placeShape(test, player, POS, face, 0.5);
            test.assertBlockState(POS, state.setValue(SlabBlock.TYPE, SlabType.DOUBLE));
            test.assertTrue(held.isEmpty(), "merging consumes the second slab");
            test.setBlock(support, Blocks.AIR);
        }
        test.succeed();
    }

    private static void plankStairPlacement(GameTestHelper test, Identifier id) {
        var stair = shapeBlock(test, id, StairBlock.class);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(0); // South.
        test.setBlock(POS.below(), Blocks.STONE);
        test.setBlock(POS, Blocks.AIR);
        var held = new ItemStack(stair, 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        placeShape(test, player, POS.below(), Direction.UP, 1);
        var straight = stair.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH)
                .setValue(StairBlock.HALF, Half.BOTTOM).setValue(StairBlock.SHAPE, StairsShape.STRAIGHT)
                .setValue(StairBlock.WATERLOGGED, false);
        test.assertBlockState(POS, straight);
        test.assertValueEqual(held.getCount(), 1, "straight stair consumes one item");

        test.setBlock(POS, Blocks.WATER);
        test.setBlock(POS.south(), Blocks.OAK_STAIRS.defaultBlockState()
                .setValue(StairBlock.FACING, Direction.EAST).setValue(StairBlock.HALF, Half.BOTTOM));
        placeShape(test, player, POS.below(), Direction.UP, 1);
        test.assertBlockState(POS, straight.setValue(StairBlock.SHAPE, StairsShape.OUTER_LEFT)
                .setValue(StairBlock.WATERLOGGED, true));
        test.assertTrue(test.getLevel().getFluidState(test.absolutePos(POS)).isSource(),
                "waterlogged stair retains source water");
        test.assertTrue(held.isEmpty(), "corner stair consumes one item");
        test.succeed();
    }

    private static void fenceInteraction(GameTestHelper test, Identifier fenceId, Identifier gateId) {
        var fence = shapeBlock(test, fenceId, FenceBlock.class);
        var gate = shapeBlock(test, gateId, FenceGateBlock.class);
        var gatePos = POS.east();
        var player = test.makeMockServerPlayerInLevel();
        try {
            player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            player.setPos(Vec3.atBottomCenterOf(test.absolutePos(POS.west(2))));
            player.setYRot(0); // South, across the fence-to-gate connection axis.
            test.setBlock(gatePos.below(), Blocks.STONE);
            test.setBlock(POS.below(), Blocks.STONE);
            click(test, player, new ItemStack(gate), gatePos.below(), Direction.UP);
            var closedGate = gate.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                    .setValue(BlockStateProperties.OPEN, false);
            test.assertBlockState(gatePos, closedGate);
            test.assertTrue(player.getMainHandItem().isEmpty(), "gate placement consumes one item");

            test.setBlock(POS, Blocks.WATER);
            click(test, player, new ItemStack(fence), POS.below(), Direction.UP);
            var wetFence = fence.defaultBlockState().setValue(BlockStateProperties.EAST, true)
                    .setValue(BlockStateProperties.WATERLOGGED, true);
            test.assertBlockState(POS, wetFence);
            test.assertTrue(test.getLevel().getFluidState(test.absolutePos(POS)).isSource(),
                    "waterlogged fence retains source water");
            test.assertTrue(player.getMainHandItem().isEmpty(), "fence placement consumes one item");

            click(test, player, ItemStack.EMPTY, gatePos, Direction.UP);
            test.assertBlockState(gatePos, closedGate.setValue(BlockStateProperties.OPEN, true));
            test.assertBlockState(POS, wetFence);
            click(test, player, ItemStack.EMPTY, gatePos, Direction.UP);
            test.assertBlockState(gatePos, closedGate);
            test.assertBlockState(POS, wetFence);
        } finally {
            test.getLevel().getServer().getPlayerList().remove(player);
        }
        test.succeed();
    }

    private static void fenceRecipe(GameTestHelper test, Identifier id, Identifier plankId,
                                    Identifier otherId, boolean gate, Identifier... additionalSpecies) {
        var plank = new ItemStack(block(test, plankId).asItem());
        var other = new ItemStack(block(test, otherId).asItem());
        var stick = new ItemStack(Items.STICK);
        var oak = new ItemStack(Items.OAK_PLANKS);
        assertPlankCraft(test, id, fenceInput(plank, plank, stick, gate), gate ? 1 : 3);
        assertNoPlankCraft(test, id, fenceInput(other, other, stick, gate));
        assertNoPlankCraft(test, id, fenceInput(oak, oak, stick, gate));
        assertNoPlankCraft(test, id, fenceInput(plank, other, stick, gate));
        assertNoPlankCraft(test, id, fenceInput(plank, ItemStack.EMPTY, stick, gate));
        assertNoPlankCraft(test, id, fenceInput(plank, plank, stick, !gate));
        var rejectedUnlocks = new ArrayList<>(List.of(stick, other, oak));
        for (var species : additionalSpecies) {
            var wrong = new ItemStack(block(test, species).asItem());
            assertNoPlankCraft(test, id, fenceInput(wrong, wrong, stick, gate));
            assertNoPlankCraft(test, id, fenceInput(plank, wrong, stick, gate));
            rejectedUnlocks.add(wrong);
        }
        assertPlankUnlock(test, id, plank, rejectedUnlocks);
        test.succeed();
    }

    private static CraftingInput fenceInput(ItemStack plank, ItemStack lastPlank, ItemStack stick, boolean gate) {
        return CraftingInput.of(3, 2, gate
                ? List.of(stick, plank, stick, stick, lastPlank, stick)
                : List.of(plank, stick, plank, plank, stick, lastPlank));
    }

    private static Block shapeBlock(GameTestHelper test, Identifier id, Class<? extends Block> type) {
        var block = block(test, id);
        var item = BuiltInRegistries.ITEM.getOptional(id)
                .orElseThrow(() -> test.assertionException(id + " item not registered"));
        test.assertTrue(type.isInstance(block), id + " is not a native " + type.getSimpleName());
        test.assertTrue(item instanceof BlockItem blockItem && blockItem.getBlock() == block,
                id + " item does not place its registered block");
        test.assertValueEqual(block.asItem(), item, id + " block-to-item mapping");
        return block;
    }

    private static void placeShape(GameTestHelper test, net.minecraft.world.entity.player.Player player,
                                   BlockPos pos, Direction face, double y) {
        var absolute = test.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(absolute).add(0, y, 0), face, absolute, false);
        var hand = InteractionHand.MAIN_HAND;
        var result = player.getItemInHand(hand).useOn(new UseOnContext(player, hand, hit));
        test.assertTrue(result.consumesAction(), "shape placement on " + face + ": " + result);
    }

    private static void click(GameTestHelper test, ServerPlayer player, ItemStack stack, BlockPos pos, Direction face) {
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var absolute = test.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(absolute).relative(face, 0.5), face, absolute, false);
        var result = player.gameMode.useItemOn(player, test.getLevel(), player.getItemInHand(hand), hand, hit);
        test.assertTrue(result.consumesAction(), "player use of " + stack + " on " + face + ": " + result);
    }

    private static void assertAxis(GameTestHelper test, Direction.Axis axis) {
        var state = test.getBlockState(POS);
        test.assertTrue(state.hasProperty(RotatedPillarBlock.AXIS), state + " has no axis");
        test.assertValueEqual(state.getValue(RotatedPillarBlock.AXIS), axis, state.getBlock() + " axis");
    }

    private static Block block(GameTestHelper test, Identifier id) {
        return BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> test.assertionException(id + " block not registered"));
    }
}
