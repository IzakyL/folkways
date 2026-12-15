package io.github.izakyl.folkways.hostilecamps;

import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyGround;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysHostileCampsMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysHostileCampsMod.ID)
@PrefixGameTestTemplate(false)
public final class CampGameTests {
    private static final BlockPos CENTER = new BlockPos(9, 9, 9);

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(CampGameTests.class);
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void plainsPlaceSpawnerAndUnopenedLootChest(GameTestHelper helper) {
        terrain(helper);
        CampModule module = module(helper, "spawner_hut");
        helper.assertTrue(module.size().equals(new BlockPos(7, 5, 7)) && module.clearance() == 2,
            "module dimensions come from the drawing and clearance defaults to two");
        var site = find(helper, module, 0);
        helper.assertTrue(site.floorY() == helper.absolutePos(CENTER.below()).getY(), "a flat floor is flush with the grass");
        helper.assertTrue(helper.getLevel().getBlockState(site.origin()).is(Blocks.GRASS_BLOCK),
            "finding a site does not change the terrain");
        var placed = CampPlacer.place(helper.getLevel(), module, site);
        helper.assertTrue(helper.getLevel().getBlockState(site.origin()).is(Blocks.COBBLESTONE),
            "the solid pattern floor was placed");
        helper.assertTrue(placed.spawners().size() == 1 && placed.lootContainers().size() == 1,
            "exactly one spawner and one loot container are returned");
        var spawner = (SpawnerBlockEntity) helper.getLevel().getBlockEntity(placed.spawners().getFirst());
        helper.assertTrue(spawner.saveWithoutMetadata(helper.getLevel().registryAccess()).getCompound("SpawnData")
            .getCompound("entity").getString("id").equals("minecraft:zombie"), "the spawner contains zombies");
        var chest = (RandomizableContainerBlockEntity) helper.getLevel()
            .getBlockEntity(placed.lootContainers().getFirst());
        helper.assertTrue(chest.getLootTable() != null && chest.getLootTable().location()
            .equals(ResourceLocation.withDefaultNamespace("chests/pillager_outpost")),
            "the chest keeps its unopened pillager outpost loot table");
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void slopeIsFilledAndOverheadClearanceIsEmpty(GameTestHelper helper) {
        terrain(helper);
        CampModule module = module(helper, "spawner_hut");
        for (int x = 0; x < 7; x++) {
            int rise = x < 3 ? 2 : x < 5 ? 1 : 0;
            for (int z = 0; z < 7; z++) {
                for (int y = 0; y < rise; y++) {
                    set(helper, CENTER.offset(x, y, z), Blocks.DIRT);
                }
            }
        }
        set(helper, CENTER.offset(0, 6, 0), Blocks.OAK_LEAVES);
        var site = find(helper, module, 0);
        helper.assertTrue(site.floorY() == helper.absolutePos(CENTER).getY(),
            "the floor splits the two-block rise, with a single step at each bank");
        var placed = CampPlacer.place(helper.getLevel(), module, site);
        BoundingBox box = site.boundingBox();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int y = helper.absolutePos(CENTER).getY() - 1; y < site.floorY(); y++) {
                    helper.assertTrue(!helper.getLevel().getBlockState(new BlockPos(x, y, z)).isAir(),
                        "every foundation column reaches the original ground without air");
                }
                for (int y = placed.boundingBox().maxY() + 1; y <= box.maxY(); y++) {
                    helper.assertTrue(helper.getLevel().getBlockState(new BlockPos(x, y, z)).isAir(),
                        "all overhead clearance is air");
                }
            }
        }
        terrain(helper);
        for (int column = 24; column < 49; column++) {
            BlockPos pos = CENTER.offset(column / 7, 0, column % 7);
            set(helper, pos, Blocks.DIRT);
            if (column == 48) {
                set(helper, pos.above(), Blocks.DIRT);
            }
        }
        helper.assertTrue(find(helper, module, 0).floorY() == helper.absolutePos(CENTER).getY(),
            "even a single high column is within a step of the floor");
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void singleStepFollowsTheLargerBank(GameTestHelper helper) {
        for (int raised : List.of(2, 5)) {
            terrain(helper);
            for (int x = 0; x < raised; x++) {
                for (int z = 0; z < 7; z++) {
                    set(helper, CENTER.offset(x, 0, z), Blocks.DIRT);
                }
            }
            var site = find(helper, module(helper, "spawner_hut"), 0);
            int bankY = helper.absolutePos(raised == 2 ? CENTER.below() : CENTER).getY();
            helper.assertTrue(site.floorY() == bankY, "the larger bank stays flush with the floor");
        }
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void forestLogsAndLeavesAreCleared(GameTestHelper helper) {
        terrain(helper);
        set(helper, CENTER.offset(1, 0, 1), Blocks.BIRCH_LOG);
        set(helper, CENTER.offset(1, 1, 1), Blocks.BIRCH_LOG);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                set(helper, CENTER.offset(x, 2, z), Blocks.BIRCH_LEAVES);
            }
        }
        var module = module(helper, "spawner_hut");
        var site = find(helper, module, 0);
        CampPlacer.place(helper.getLevel(), module, site);
        helper.assertTrue(helper.getLevel().getBlockState(site.origin().offset(1, 1, 1)).isAir(),
            "the tree trunk inside the hut was cleared");
        helper.assertTrue(!helper.getLevel().getBlockState(site.origin().offset(1, 2, 1)).is(Blocks.BIRCH_LEAVES),
            "the tree canopy inside the hut was cleared");
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void tallTreesReadAsGroundAndAreCutDownWhole(GameTestHelper helper) {
        terrain(helper);
        BlockPos trunk = CENTER.offset(3, 0, 3);
        for (int y = 0; y < 8; y++) {
            set(helper, trunk.above(y), Blocks.BIRCH_LOG);
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                for (int y = 6; y <= 8; y++) {
                    if (x != 0 || z != 0 || y == 8) {
                        set(helper, trunk.offset(x, y, z), Blocks.BIRCH_LEAVES);
                    }
                }
            }
        }
        var module = module(helper, "spawner_hut");
        var site = find(helper, module, 0);
        helper.assertTrue(site.floorY() == helper.absolutePos(CENTER.below()).getY(),
            "a tree trunk does not raise the ground it stands on");
        CampPlacer.place(helper.getLevel(), module, site);
        BoundingBox box = site.boundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
            box.maxX(), helper.absolutePos(CENTER).getY() + 12, box.maxZ())) {
            var state = helper.getLevel().getBlockState(pos);
            helper.assertFalse(state.is(Blocks.BIRCH_LOG) || state.is(Blocks.BIRCH_LEAVES),
                "no part of the tree is left over the camp at " + pos);
        }
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void steepTerrainIsRejected(GameTestHelper helper) {
        terrain(helper);
        for (int y = 0; y < 5; y++) {
            set(helper, CENTER.above(y), Blocks.DIRT);
        }
        rejected(helper, "a height difference of five exceeds the slope limit");
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void playerBlocksAndBlockEntitiesAreRejected(GameTestHelper helper) {
        terrain(helper);
        set(helper, CENTER.offset(2, 0, 2), Blocks.OAK_PLANKS);
        helper.assertTrue(search(helper, module(helper, "spawner_hut"), 0).isEmpty(), "planks are protected");
        set(helper, CENTER.offset(2, 0, 2), Blocks.CHEST);
        rejected(helper, "chests and their contents are protected");
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void waterAndWaterloggedBlocksAreRejected(GameTestHelper helper) {
        terrain(helper);
        set(helper, CENTER.offset(2, 0, 2), Blocks.WATER);
        helper.assertTrue(search(helper, module(helper, "spawner_hut"), 0).isEmpty(), "water is rejected");
        helper.getLevel().setBlock(helper.absolutePos(CENTER.offset(2, 0, 2)), Blocks.OAK_LEAVES.defaultBlockState()
            .setValue(BlockStateProperties.WATERLOGGED, true), Block.UPDATE_CLIENTS);
        rejected(helper, "waterlogged replaceable leaves are also rejected");
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void colonyClaimsInsideClearanceAreRejected(GameTestHelper helper) {
        terrain(helper);
        var colony = ColonyGround.found(helper.getLevel());
        Cleanup.on(helper, colony::raze);
        BlockPos claimed = helper.absolutePos(CENTER.offset(3, 5, 3));
        helper.assertTrue(colony.hold(ResourceLocation.fromNamespaceAndPath(FolkwaysHostileCampsMod.ID, "test/claim"),
            new Claimed.Area(Set.of(WorldPos.of(helper.getLevel(), claimed)))).isPresent(),
            "fixture owns one air cell in the overhead clearance");
        helper.assertTrue(colony.claims().stream().anyMatch(claim -> claim.what().cells()
            .contains(WorldPos.of(helper.getLevel(), claimed))), "fixture retains the claimed area cell");
        rejected(helper, "a claim in any part of the clearance volume protects the site");
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void searchFindsANearbyUnobstructedSite(GameTestHelper helper) {
        terrain(helper);
        BlockPos planks = CENTER.offset(2, 0, 2);
        set(helper, planks, Blocks.OAK_PLANKS);
        CampModule module = module(helper, "spawner_hut");
        var site = find(helper, module, 4);
        helper.assertTrue(!site.boundingBox().isInside(helper.absolutePos(planks)),
            "the nearby site does not overlap the obstructing planks");
        CampPlacer.place(helper.getLevel(), module, site);
        helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(planks)).is(Blocks.OAK_PLANKS),
            "search and placement preserve the player block");
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void rotationsAndMirrorsTransformBoundsAndSpecialBlocks(GameTestHelper helper) {
        for (Rotation rotation : Rotation.values()) {
            for (Mirror mirror : Mirror.values()) {
                terrain(helper);
                CampModule module = module(helper, "spawner_hut");
                var site = CampSites.find(helper.getLevel(), helper.absolutePos(CENTER), module,
                    rotation, mirror, 0, RandomSource.create(7)).orElseThrow();
                var placed = CampPlacer.place(helper.getLevel(), module, site);
                StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setMirror(mirror);
                BlockPos spawner = StructureTemplate.calculateRelativePosition(settings, new BlockPos(3, 1, 3))
                    .offset(site.origin());
                BlockPos chest = StructureTemplate.calculateRelativePosition(settings, new BlockPos(4, 1, 3))
                    .offset(site.origin());
                helper.assertTrue(placed.spawners().equals(List.of(spawner))
                    && placed.lootContainers().equals(List.of(chest)),
                    "returned positions follow rotation and mirror");
                BoundingBox box = placed.boundingBox();
                for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
                    box.maxX(), box.minY(), box.maxZ())) {
                    helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.COBBLESTONE),
                        "the transformed bounding box matches the whole solid floor");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void supportModulesPlaceWithSolidFloors(GameTestHelper helper) {
        for (String name : List.of("tent", "watchtower")) {
            terrain(helper);
            CampModule module = module(helper, name);
            var placed = CampPlacer.place(helper.getLevel(), module, find(helper, module, 0));
            BoundingBox box = placed.boundingBox();
            for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.minY(), box.maxZ())) {
                helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.OAK_PLANKS),
                    "every support module floor cell is solid");
            }
            helper.assertTrue(placed.spawners().isEmpty() && placed.lootContainers().isEmpty(),
                "tent and watchtower contain no special block entities");
        }
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void foundationDepthLimitAndBuriedObstaclesAreEnforced(GameTestHelper helper) {
        terrain(helper);
        // A removable cap keeps the sampled surface level above a nonsolid foundation column.
        for (int y = 2; y <= 7; y++) {
            set(helper, new BlockPos(10, y, 10), Blocks.OAK_LEAVES);
        }
        set(helper, new BlockPos(10, 8, 10), Blocks.DIRT);
        var module = module(helper, "spawner_hut");
        var site = find(helper, module, 0);
        CampPlacer.place(helper.getLevel(), module, site);
        for (int y = 2; y <= 7; y++) {
            helper.assertTrue(helper.getLevel().getBlockState(helper.absolutePos(new BlockPos(10, y, 10)))
                .is(Blocks.COBBLESTONE), "six nonsolid foundation cells are filled");
        }
        terrain(helper);
        for (int y = 1; y <= 7; y++) {
            set(helper, new BlockPos(10, y, 10), Blocks.OAK_LEAVES);
        }
        set(helper, new BlockPos(10, 8, 10), Blocks.DIRT);
        helper.assertTrue(search(helper, module, 0).isEmpty(), "seven foundation cells exceed the limit");
        terrain(helper);
        set(helper, CENTER.below(), Blocks.OAK_PLANKS);
        helper.assertTrue(search(helper, module, 0).isEmpty(), "player blocks in the foundation are protected");
        set(helper, CENTER.below(), Blocks.GRASS_BLOCK);
        set(helper, CENTER.below(2), Blocks.IRON_ORE);
        rejected(helper, "ores are not replaceable foundation ground");
    }

    @GameTest(template = "platform", skyAccess = true)
    public static void absentChunksStayUnloaded(GameTestHelper helper) {
        BlockPos absent = new BlockPos(25_000_000, 80, 25_000_000);
        helper.assertTrue(!helper.getLevel().hasChunkAt(absent), "fixture starts outside loaded chunks");
        helper.assertTrue(CampSites.find(helper.getLevel(), absent, module(helper, "spawner_hut"),
            Rotation.NONE, Mirror.NONE, 0, RandomSource.create(7)).isEmpty(), "unloaded columns are rejected");
        helper.assertTrue(!helper.getLevel().hasChunkAt(absent), "search did not load the missing chunk");
        helper.succeed();
    }

    @GameTest(template = "platform", skyAccess = true, timeoutTicks = 200)
    public static void everyCampStylePlacesWithRecordedSpawners(GameTestHelper helper) {
        Map<String, String> styles = Map.of("bandit_camp", "plains", "snow_trapper", "snowy_plains",
            "desert_nomad", "desert", "swamp_stilts", "mangrove_swamp", "raider_dock", "river",
            "undead_ruin", "dark_forest", "mountain_mine", "stony_peaks");
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (String style : styles.keySet()) {
            var definition = CampDefinitions.all().get(ResourceLocation.fromNamespaceAndPath(
                FolkwaysHostileCampsMod.ID, style));
            helper.assertTrue(definition != null && definition.stages().size() == 3,
                style + " has three growth stages");
            var biome = biomes.getHolderOrThrow(ResourceKey.create(Registries.BIOME,
                ResourceLocation.withDefaultNamespace(styles.get(style))));
            helper.assertTrue(CampDefinitions.forBiome(CampDefinitions.all(), biome).contains(definition),
                style + " matches its biome");
            for (int stage = 0; stage < definition.stages().size(); stage++) {
                for (var id : definition.draw(stage, RandomSource.create(7))) {
                    terrain(helper);
                    if (stage == 0 && definition.shallowWater()) {
                        for (int x = 0; x < 7; x++) {
                            for (int z = 0; z < 7; z++) {
                                set(helper, CENTER.offset(x, -1, z), Blocks.WATER);
                                set(helper, CENTER.offset(x, -2, z), Blocks.WATER);
                            }
                        }
                    }
                    CampModule module = CampModule.load(helper.getLevel(), id, definition.shallowWater());
                    var site = find(helper, module, 0);
                    boolean onWater = stage == 0 && definition.shallowWater();
                    if (onWater) {
                        helper.assertTrue(site.floorY() == helper.absolutePos(CENTER).getY(),
                            style + " sets its floor above the water surface: " + site.floorY()
                                + " expected " + helper.absolutePos(CENTER).getY());
                    }
                    var placed = CampPlacer.place(helper.getLevel(), module, site, definition);
                    boolean weathered = BlockPos.betweenClosedStream(placed.boundingBox())
                        .anyMatch(pos -> helper.getLevel().getBlockState(pos).is(Blocks.COBWEB));
                    helper.assertTrue(weathered, id + " retains signs of disrepair at stage " + stage);
                    if (onWater) {
                        int wet = 0;
                        for (int x = 0; x < 7; x++) {
                            for (int z = 0; z < 7; z++) {
                                if (helper.getLevel().getBlockState(site.origin().offset(x, -1, z)).is(Blocks.WATER)) {
                                    wet++;
                                }
                            }
                        }
                        helper.assertTrue(wet >= 20, style + " keeps water under the raised deck: " + wet);
                        helper.assertTrue(helper.getLevel().getBlockState(site.origin().below(2))
                            .is(net.minecraft.tags.BlockTags.LOGS), style + " pier extends through the water");
                    }
                    if (stage != 1) {
                        helper.assertTrue(placed.spawners().size() == 1 && placed.lootContainers().size() == 1,
                            id + " registers its spawner and loot");
                        var spawner = (SpawnerBlockEntity) helper.getLevel().getBlockEntity(placed.spawners().getFirst());
                        String mob = spawner.saveWithoutMetadata(helper.getLevel().registryAccess())
                            .getCompound("SpawnData").getCompound("entity").getString("id");
                        helper.assertTrue(definition.mobs().stream().anyMatch(type ->
                            BuiltInRegistries.ENTITY_TYPE.getKey(type).toString().equals(mob)),
                            id + " uses a mob from its style");
                        var chest = (RandomizableContainerBlockEntity) helper.getLevel()
                            .getBlockEntity(placed.lootContainers().getFirst());
                        helper.assertTrue(chest.getLootTable().location().equals(definition.loot()),
                            id + " uses its style loot table");
                    }
                }
            }
        }
        helper.succeed();
    }

    private static void terrain(GameTestHelper helper) {
        for (int x = 1; x < 23; x++) {
            for (int z = 1; z < 23; z++) {
                for (int y = 1; y < 23; y++) {
                    set(helper, new BlockPos(x, y, z), y < 8 ? Blocks.DIRT : y == 8 ? Blocks.GRASS_BLOCK : Blocks.AIR);
                }
            }
        }
    }

    private static void set(GameTestHelper helper, BlockPos pos, Block block) {
        helper.getLevel().setBlock(helper.absolutePos(pos), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static CampModule module(GameTestHelper helper, String name) {
        return CampModule.load(helper.getLevel(), ResourceLocation.fromNamespaceAndPath(FolkwaysHostileCampsMod.ID,
            "camp/" + name));
    }

    private static Optional<CampSites.Site> search(GameTestHelper helper, CampModule module, int radius) {
        return CampSites.find(helper.getLevel(), helper.absolutePos(CENTER), module, Rotation.NONE, Mirror.NONE,
            radius, RandomSource.create(7));
    }

    private static CampSites.Site find(GameTestHelper helper, CampModule module, int radius) {
        return search(helper, module, radius).orElseThrow(() -> new AssertionError("expected a suitable camp site"));
    }

    private static void rejected(GameTestHelper helper, String message) {
        helper.assertTrue(search(helper, module(helper, "spawner_hut"), 0).isEmpty(), message);
        helper.succeed();
    }
}
