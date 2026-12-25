package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.Blueprint;
import io.github.izakyl.folkways.core.build.BlueprintBuildOrder;
import io.github.izakyl.folkways.core.build.BuildContent;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictLayout;
import io.github.izakyl.folkways.core.build.district.DistrictPlan;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.FieldFence;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.colony.internal.ColonyMemberWrites;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.runtime.LaborFixture;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.testing.PerfBudget;
import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.travel.internal.graph.Roamer;
import io.github.izakyl.folkways.core.travel.internal.graph.Roaming;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.vanilla.farming.FarmingContent;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.PersonContent;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.core.work.support.walk.Walking;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.tags.BlockTags;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictGrowthGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictGrowthGameTests.class);
    }

    // Each sloped test is a batch of its own and takes its ground with it: a hill left behind is overhead of
    // whatever test is placed below it next, and reads as that test's ground.
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_sloped_road")
    public static void slopedRoadPolylineConnects(GameTestHelper helper) {
        var fixture = new Fixture(helper, 15, 3, 185);
        clearAfter(fixture, -8, 23, -8, 10);
        groundAround(fixture, -8, 23, -8, 10);
        raiseTerrace(fixture, 4, 15, 0, 2, 2);
        raiseTerrace(fixture, 7, 15, 0, 2, 4);
        District adjacent = paintSlope(fixture, "road", fixture.rect(0, 0, 4, 1));
        Set<Cell> line = Districts.polyline(List.of(new Cell(fixture.origin.getX() + 4, fixture.origin.getZ()),
            new Cell(fixture.origin.getX() + 14, fixture.origin.getZ())), 1);
        District district = paintSlope(fixture, "road", line);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () ->
            roadPositions(fixture, district).size() == line.size()
                && roadPositions(fixture, adjacent).size() == 4, "all sloped road cells printed"))
            .thenExecute(() -> {
                Set<BlockPos> road = new HashSet<>(roadPositions(fixture, district));
                road.addAll(roadPositions(fixture, adjacent));
                assertConnected(fixture, road);
                Walking.INSTANCE.fit(fixture.resident);
                fixture.resident.setOnGround(true);
                var path = fixture.resident.getNavigation().createPath(fixture.origin.east(14).above(4), 0);
                helper.assertTrue(path != null && path.canReach(), "resident can traverse the hill");
                fixture.close();
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_sloped_streets")
    public static void slopedResidentialStreetsConnect(GameTestHelper helper) {
        var fixture = new Fixture(helper, 43, 42, 205);
        clearAfter(fixture, -8, 51, -8, 50);
        groundAround(fixture, -8, 51, -8, 0);
        // The hillside runs on past the district on either side, the upper terrace with it.
        groundAround(fixture, -8, -1, 0, 43);
        groundAround(fixture, 44, 51, 0, 43);
        groundAround(fixture, -8, 51, 43, 50);
        raiseTerrace(fixture, -8, 0, 20, 50, 2);
        raiseTerrace(fixture, 43, 51, 20, 50, 2);
        raiseTerrace(fixture, 0, 43, 42, 50, 2);
        raiseTerrace(fixture, 0, 43, 20, 42, 2);
        // One-block steps connect the terraces without requiring a Clearing.
        raiseTerrace(fixture, 20, 23, 19, 20, 1);
        District adjacent = paintSlope(fixture, "road", fixture.rect(0, 0, 43, 1));
        Set<Cell> cells = fixture.rect(0, 1, 43, 18);
        cells.addAll(fixture.rect(0, 23, 43, 18));
        cells.addAll(fixture.rect(20, 19, 3, 4));
        District district = paintSlope(fixture, "residential", cells);
        helper.assertTrue(district.plan().lots().stream().anyMatch(lot -> lot.anchors().stream()
            .allMatch(anchor -> anchor.block().getY() == fixture.origin.getY() - 1)), "lowest terrace has lots");
        helper.assertTrue(district.plan().lots().stream().anyMatch(lot -> lot.anchors().stream()
            .allMatch(anchor -> anchor.block().getY() == fixture.origin.getY() + 1)), "highest terrace has lots");
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () ->
            roadPositions(fixture, district).size() == district.plan().roads().size()
                && roadPositions(fixture, adjacent).size() == adjacent.plan().roads().size(),
            "residential streets and adjacent road printed"))
            .thenExecute(() -> {
                Set<BlockPos> road = new HashSet<>(roadPositions(fixture, district));
                road.addAll(roadPositions(fixture, adjacent));
                assertConnected(fixture, road);
                var frontages = district.plan().lots().stream().map(Lot::frontage).collect(Collectors.toSet());
                helper.assertTrue(frontages.stream().allMatch(cell -> road.stream().anyMatch(at ->
                    at.getX() == cell.x() && at.getZ() == cell.z())), "all lots front the connected streets");
                List<BlockPos> lotRoads = road.stream().filter(at ->
                    frontages.contains(new Cell(at.getX(), at.getZ()))).toList();
                BlockPos low = lotRoads.stream().min(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
                BlockPos high = lotRoads.stream().max(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
                helper.assertValueEqual(high.getY() - low.getY(), 2, "lowest and highest lots front different terraces");
                fixture.resident.moveTo(low.getX() + 0.5, low.getY(), low.getZ() + 0.5);
                Walking.INSTANCE.fit(fixture.resident);
                fixture.resident.setOnGround(true);
                var path = fixture.resident.getNavigation().createPath(high, 0);
                helper.assertTrue(path != null && path.canReach(), "resident can walk between the lowest and highest lots");
                fixture.close();
            }).thenSucceed();
    }

    /** Clears what the test raised about its fixture once it ends, so no later test finds it overhead. */
    private static void clearAfter(Fixture fixture, int x1, int x2, int z1, int z2) {
        Cleanup.on(fixture.helper, () -> {
            for (BlockPos at : BlockPos.betweenClosed(fixture.origin.offset(x1, -2, z1),
                    fixture.origin.offset(x2, 24, z2))) {
                fixture.level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
            }
        });
    }

    /** Level ground about the fixture, for a road that grades its verges to stand on. */
    private static void groundAround(Fixture fixture, int x1, int x2, int z1, int z2) {
        for (int x = x1; x < x2; x++) {
            for (int z = z1; z < z2; z++) {
                BlockPos at = fixture.origin.offset(x, 0, z);
                if (fixture.level.getBlockState(at.below()).isAir()) {
                    fixture.level.setBlockAndUpdate(at.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                }
            }
        }
    }

    private static void raiseTerrace(Fixture fixture, int x1, int x2, int z1, int z2, int rise) {
        for (int x = x1; x < x2; x++) {
            for (int z = z1; z < z2; z++) {
                for (int y = 0; y < rise; y++) {
                    fixture.level.setBlockAndUpdate(fixture.origin.offset(x, y, z),
                        Blocks.GRASS_BLOCK.defaultBlockState());
                }
            }
        }
    }

    private static District paintSlope(Fixture fixture, String kind, Set<Cell> cells) {
        UUID id = UUID.randomUUID();
        Set<SurfaceCell> surfaces = cells.stream().map(cell -> {
            BlockPos ground = new BlockPos(cell.x(), fixture.origin.getY() - 1, cell.z());
            while (!fixture.level.getBlockState(ground.above()).isAir()) {
                ground = ground.above();
            }
            return new SurfaceCell(ground, Direction.UP);
        }).collect(Collectors.toSet());
        var result = Districts.paintSurfaces(fixture.level, fixture.colony, id,
            DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
            new CompoundTag(), 11, surfaces, false, false, false, "print", false,
            reason -> fixture.helper.fail("slope generation: " + reason));
        fixture.helper.assertTrue(result.applied(), "paint slope " + kind + ": " + result.reason());
        return Districts.all(fixture.colony).stream().filter(district -> district.id().equals(id))
            .findFirst().orElseThrow();
    }

    private static Set<BlockPos> roadPositions(Fixture fixture, District district) {
        return Districts.all(fixture.colony).stream().filter(current -> current.id().equals(district.id()))
            .flatMap(current -> current.filed().values().stream()).flatMap(filing -> filing.street().stream())
            .collect(Collectors.toSet());
    }

    private static void assertConnected(Fixture fixture, Set<BlockPos> road) {
        Set<BlockPos> reached = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        BlockPos root = road.stream().min(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
        queue.add(root);
        while (!queue.isEmpty()) {
            BlockPos at = queue.removeFirst();
            if (!road.contains(at) || !reached.add(at)) {
                continue;
            }
            // A lamp on the kerb is street furniture, not a break in the way.
            fixture.helper.assertTrue(Footing.withFeetAt(fixture.level, at)
                || DistrictReach.onHalfStep(fixture.level, at)
                || fixture.level.getBlockState(at).is(net.minecraft.tags.BlockTags.FENCES), "walkable paving at " + at);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                for (int dy = -1; dy <= 1; dy++) {
                    queue.add(at.relative(direction).offset(0, dy, 0));
                }
            }
        }
        fixture.helper.assertValueEqual(reached.size(), road.size(), "one connected network");
    }

    // Wider than its test cell: in a shared batch its paving reaches the next test and opens gates in that field's fence.
    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000,
        batch = "district_residential_plan")
    public static void residentialPlanFilesTogether(GameTestHelper helper) {
        var fixture = new Fixture(helper, 38, 18);
        fixture.road(38, true);
        Set<Cell> cells = fixture.rect(0, 1, 17, 17);
        cells.addAll(fixture.rect(20, 1, 17, 17));
        District district = fixture.paint("residential", cells);
        helper.assertValueEqual(district.plan().lots().size(), 2, "two separate fronting lots");
        helper.assertTrue(district.plan().lots().stream().noneMatch(lot -> lot.role().isEmpty()),
            "roles assigned in the plan");
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> {
                fixture.advance();
                var orders = fixture.orders();
                // A filed site can still be taking its initial reading; simulate construction only after it opens.
                return orders.size() >= 2 && orders.stream().allMatch(order -> order.progress().isPresent());
            }, "multiple district orders"))
            .thenExecute(() -> {
                for (var order : fixture.orders()) {
                    fixture.complete(order);
                }
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> fixture.buildingCount("timber/") >= 2, "built lots"))
            .thenExecute(fixture::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void roadPavesFastSurface(GameTestHelper helper) {
        var fixture = new Fixture(helper, 12, 3);
        Walking.INSTANCE.fit(fixture.resident);
        fixture.resident.setOnGround(true);
        var destination = fixture.origin.east(11);
        var before = fixture.resident.getNavigation().createPath(destination, 0);
        helper.assertTrue(before != null && before.canReach(), "unpaved route is reachable");
        fixture.road(12, false);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> fixture.hasOrder(":road"), "road order"))
            .thenExecute(() -> {
                for (int x = 0; x < 12; x++) {
                    helper.assertTrue(!fixture.level.getBlockState(fixture.origin.east(x).below()).is(Gait.FAST_WALK),
                        "planned streets do not change the surface");
                }
                var planned = fixture.resident.getNavigation().createPath(destination, 0);
                helper.assertTrue(planned != null && planned.canReach() && planned.sameAs(before),
                    "planning without paving leaves the resident's route unchanged");
                fixture.complete(fixture.orders().getFirst());
            })
            .thenWaitUntil(AsyncWait.until(helper, () -> fixture.buildingCount(":road") == 1, "road built"))
            .thenExecute(() -> {
                for (int x = 0; x < 12; x++) {
                    helper.assertTrue(fixture.level.getBlockState(fixture.origin.east(x).below()).is(Gait.FAST_WALK),
                        "completed street has a fast surface");
                }
            })
            .thenExecute(fixture::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void brokenDistrictRoadReroutes(GameTestHelper helper) {
        var fixture = new Fixture(helper, 24, 5);
        fixture.road(24, false);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> fixture.hasOrder(":road"),
            "road order")).thenExecute(() -> fixture.complete(fixture.orders().getFirst()))
            .thenWaitUntil(AsyncWait.until(helper, () -> fixture.buildingCount(":road") == 1, "road built"))
            .thenExecute(() -> {
                var from = WorldPos.of(fixture.level, fixture.origin);
                var to = WorldPos.of(fixture.level, fixture.origin.east(20));
                var roaming = new Roaming(fixture.level);
                var roamers = List.of(new Roamer(PersonBody.ID, Walking.INSTANCE, fixture.resident));
                var resident = new Resident(fixture.resident.getUUID(), PersonBody.ID);
                long now = fixture.level.getGameTime();
                roaming.advance(roamers, List.of(), now);
                helper.assertTrue(roaming.answered(ways -> ways.journey(resident, from, Set.of(to)),
                    roamers, List.of(), now) instanceof Faring.Yes, "intact district road is reachable");
                for (int x = 5; x <= 8; x++) {
                    for (int z = -1; z <= 1; z++) {
                        var block = fixture.origin.offset(x, -1, z);
                        ChangeCauses.environmental(fixture.level, block);
                        fixture.level.setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
                    }
                }
                ColonyMemberWrites.reconcile(fixture.level.getServer());
                var broken = WorldPos.of(fixture.level, fixture.origin.offset(6, -1, 0));
                helper.assertTrue(!fixture.level.getBlockState(broken.cell()).is(Gait.FAST_WALK),
                    "broken surface is no longer fast");
                roaming.advance(roamers, List.of(), now + 1);
                for (int attempt = 0; attempt < 3; attempt++) {
                    helper.assertTrue(roaming.answered(ways -> ways.journey(resident, from, Set.of(to)),
                        roamers, List.of(), now + 1 + attempt) instanceof Faring.Yes,
                        "the road remains reachable via a detour after the surface breaks");
                    Walking.INSTANCE.fit(fixture.resident);
                    fixture.resident.setOnGround(true);
                    var path = fixture.resident.getNavigation().createPath(to.cell(), 0);
                    helper.assertTrue(path != null && path.canReach(), "resident has a physical detour");
                    for (int i = 0; i < path.getNodeCount(); i++) {
                        var point = path.getNode(i).asBlockPos().subtract(fixture.origin);
                        helper.assertTrue(point.getX() < 5 || point.getX() > 8 || point.getZ() > 1
                            || point.getZ() < -1, "resident avoids the missing road surface");
                    }
                }
                for (int x = 5; x <= 8; x++) {
                    for (int z = -1; z <= 1; z++) {
                        fixture.level.setBlockAndUpdate(fixture.origin.offset(x, -1, z),
                            (z == 0 ? Blocks.STONE_BRICKS : Blocks.GRASS_BLOCK).defaultBlockState());
                    }
                }
                ColonyMemberWrites.reconcile(fixture.level.getServer());
                helper.assertTrue(fixture.level.getBlockState(broken.cell()).is(Gait.FAST_WALK),
                    "repaired surface is fast again");
                roaming.advance(roamers, List.of(), now + 5);
                helper.assertTrue(roaming.answered(ways -> ways.journey(resident, from, Set.of(to)),
                    roamers, List.of(), now + 5) instanceof Faring.Yes, "repaired street is again reachable");
                var path = fixture.resident.getNavigation().createPath(to.cell(), 0);
                helper.assertTrue(path != null && path.canReach(), "resident can traverse repaired street");
            }).thenExecute(fixture::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void demolishedHouseIsNeverOrderedAgain(GameTestHelper helper) {
        var fixture = new Fixture(helper, 20, 18, 150);
        clearAfter(fixture, -1, 20, -1, 18);
        for (BlockPos at : BlockPos.betweenClosed(fixture.origin.offset(-1, -4, -1),
                fixture.origin.offset(20, -2, 18))) {
            fixture.level.setBlock(at, Blocks.DIRT.defaultBlockState(), 2);
        }
        fixture.road(20, true);
        var district = fixture.paint("residential", fixture.rect(0, 1, 17, 17));
        Lot lot = district.plan().lots().getFirst();
        Set<UUID> completed = new HashSet<>();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return fixture.orders().stream().anyMatch(order -> order.progress().isPresent()
                && !Fixture.paving(order));
        }, "house order")).thenExecute(() -> fixture.complete(fixture.orders().stream()
            .filter(order -> order.progress().isPresent() && !Fixture.paving(order))
            .findFirst().orElseThrow())).thenWaitUntil(AsyncWait.until(helper, () ->
                DistrictGrowth.lotState(fixture.level, fixture.colony, district, lot).equals("built"), "house built"))
            .thenExecute(() -> {
                var house = Buildings.all(fixture.colony).stream()
                    .filter(building -> building.settings().getString("district:role").equals(lot.role()))
                    .findFirst().orElseThrow();
                var center = house.cells().getFirst();
                fixture.level.explode(null, center.getX() + .5, center.getY() + .5, center.getZ() + .5,
                    6, Level.ExplosionInteraction.TNT);
                ColonyMemberWrites.reconcile(fixture.level.getServer());
                var damaged = Buildings.all(fixture.colony).stream().filter(building -> building.id().equals(house.id()))
                    .findFirst().orElseThrow();
                helper.assertValueEqual(damaged, house, "explosion does not change the construction record");
                helper.assertValueEqual(DistrictGrowth.lotState(fixture.level, fixture.colony, district, lot),
                    "built", "damaged house still occupies its district lot");
                var player = helper.makeMockPlayer(GameType.CREATIVE);
                for (var cell : house.cells()) {
                    NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(fixture.level, cell,
                        fixture.level.getBlockState(cell), player));
                    fixture.level.removeBlock(cell, false);
                }
                ColonyMemberWrites.reconcile(fixture.level.getServer());
                // Restore the plot's terrain, not the house.
                for (var anchor : lot.anchors()) {
                    fixture.level.setBlockAndUpdate(anchor.block(), Blocks.GRASS_BLOCK.defaultBlockState());
                }
                helper.assertTrue(Buildings.all(fixture.colony).stream().anyMatch(building ->
                    building.id().equals(house.id())), "player demolition leaves the construction record");
                helper.assertValueEqual(DistrictGrowth.lotState(fixture.level, fixture.colony, district, lot),
                    "not_filed", "demolished lot is no longer built");
                completed.add(house.id());
                Buildings.delete(fixture.colony, house);
                helper.assertTrue(Buildings.all(fixture.colony).stream().noneMatch(building ->
                    completed.contains(building.id())), "even the independent construction record is removed");
            }).thenIdle(240).thenExecute(() -> {
                helper.assertTrue(fixture.orders().stream().noneMatch(order ->
                    !Fixture.paving(order)), "the empty lot never receives another order");
                helper.assertValueEqual(DistrictGrowth.lotState(fixture.level, fixture.colony, district, lot),
                    "not_filed", "filing history does not imply occupancy");
            }).thenExecute(fixture::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void farmPublishesWholeField(GameTestHelper helper) {
        var fixture = new Fixture(helper, 25, 20);
        try {
            CompoundTag knobs = crop("carrots");
            var district = fixture.paint("farm", fixture.rect(1, 1, 16, 16), knobs);
            assertField(fixture, district, "carrots");
            var extended = fixture.paint(district.id(), "farm", fixture.rect(16, 1, 5, 16), knobs, "");
            assertField(fixture, extended, "carrots");
            helper.assertValueEqual(extended.cells().size(), 320, "whole extended field");
            var kind = DistrictKinds.find(district.kind()).orElseThrow();
            helper.assertTrue(Districts.paint(fixture.level, fixture.colony, district.id(), kind, knobs,
                11, fixture.rect(1, 1, 2, 16), true, false).applied(), "erase strip");
            var cut = Districts.all(fixture.colony).getFirst();
            assertField(fixture, cut, "carrots");
            helper.assertValueEqual(cut.cells().size(), 288, "whole remaining field");
            Districts.delete(fixture.colony, district.id());
            helper.assertTrue(ColonyFront.of(fixture.colony).zone(district.id()).isEmpty(), "field removed");
            helper.succeed();
        } finally {
            fixture.close();
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void forestryUsesTreeChoice(GameTestHelper helper) {
        var fixture = new Fixture(helper, 12, 12);
        try {
            var district = fixture.paint("forestry", fixture.rect(1, 1, 10, 10), crop("birch_sapling"));
            assertField(fixture, district, "birch_sapling");
            helper.assertTrue(district.cells().stream().allMatch(cell ->
                fixture.level.getBlockState(cell.block().above()).isAir()), "ordinary paint does not plant");
            helper.succeed();
        } finally {
            fixture.close();
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void farmPaintKeepsDifferentCropsSeparate(GameTestHelper helper) {
        var fixture = new Fixture(helper, 20, 12);
        try {
            var carrots = fixture.paint("farm", fixture.rect(0, 0, 5, 5), crop("carrots"));
            var wheat = fixture.paint("farm", fixture.rect(5, 0, 5, 5), crop("wheat"));
            var extended = fixture.paint("farm", fixture.rect(10, 0, 5, 5), crop("wheat"));
            helper.assertValueEqual(wheat.id(), extended.id(), "same crop joins the adjacent field");
            helper.assertValueEqual(Districts.all(fixture.colony).size(), 2, "different crops stay separate");
            assertField(fixture, carrots, "carrots");
            assertField(fixture, extended, "wheat");
            helper.assertValueEqual(extended.cells().size(), 50, "same crop field extended");
            var kind = DistrictKinds.find(carrots.kind()).orElseThrow();
            var overlap = Districts.paint(fixture.level, fixture.colony, UUID.randomUUID(), kind, crop("potatoes"),
                11, fixture.rect(14, 0, 4, 5), false, false, false, "", true,
                Districts.Overlap.BLOCKED, reason -> {});
            helper.assertTrue(overlap.applied(), "different-crop overlap extends onto unheld ground");
            helper.assertValueEqual(Districts.all(fixture.colony).size(), 3, "overlap does not merge");
            var potatoes = overlap.districts().getLast();
            assertField(fixture, potatoes, "potatoes");
            helper.assertValueEqual(potatoes.cells().size(), 15, "the existing crop keeps its own ground");
            helper.succeed();
        } finally {
            fixture.close();
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 3000)
    public static void farmCultivatesNaturalSoils(GameTestHelper helper) {
        var fixture = new Fixture(helper, 9, 9);
        var labor = new LaborFixture(fixture.colony, fixture.level);
        Cleanup.on(helper, () -> {
            labor.close();
            fixture.close();
        });
        BlockPos start = fixture.origin.offset(2, -1, 2);
        List<Block> soils = List.of(Blocks.MOSS_BLOCK, Blocks.PODZOL, Blocks.MYCELIUM, Blocks.MUD, Blocks.PACKED_MUD);
        Set<BlockPos> ground = new HashSet<>();
        for (int i = 0; i < soils.size(); i++) {
            BlockPos cell = start.offset(i % 3, 0, i / 3);
            fixture.level.setBlockAndUpdate(cell, soils.get(i).defaultBlockState());
            ground.add(cell);
        }
        fixture.level.setBlockAndUpdate(start.above(), Blocks.SHORT_GRASS.defaultBlockState());
        BlockPos water = start.offset(2, 0, 1);
        fixture.level.setBlockAndUpdate(water.below(), Blocks.STONE.defaultBlockState());
        fixture.level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        BlockPos path = start.north();
        fixture.level.setBlockAndUpdate(path, Blocks.STONE_BRICKS.defaultBlockState());
        BlockPos fence = start.north(2);
        fixture.level.setBlockAndUpdate(fence.above(), Blocks.OAK_FENCE.defaultBlockState());

        Set<BlockPos> cells = new HashSet<>(ground);
        cells.addAll(List.of(water, path, fence));
        ColonyFront.of(fixture.colony).putZone(fixture.level, UUID.randomUUID(), FarmingContent.PLOT,
            cells, ColonySettings.empty());
        fixture.resident.pack().setItem(0, new ItemStack(Items.IRON_HOE));
        fixture.resident.pack().setItem(1, new ItemStack(Items.WHEAT_SEEDS, 64));
        fixture.resident.pack().setItem(2, new ItemStack(Items.BREAD, 64));
        fixture.resident.setNoAi(false);
        fixture.colony.entered(fixture.resident);
        helper.onEachTick(labor::tick);
        helper.startSequence().thenWaitUntil(() -> {
            for (BlockPos cell : ground) {
                helper.assertTrue(fixture.level.getBlockState(cell).is(Blocks.FARMLAND)
                    && fixture.level.getBlockState(cell.above()).is(Blocks.WHEAT),
                    "natural soil cultivated at " + cell);
            }
        }).thenExecute(() -> {
            helper.assertTrue(fixture.level.getBlockState(water).is(Blocks.WATER), "water stays");
            helper.assertTrue(fixture.level.getBlockState(path).is(Blocks.STONE_BRICKS), "paving stays");
            helper.assertTrue(fixture.level.getBlockState(fence.above()).is(Blocks.OAK_FENCE), "fence stays");
            helper.assertTrue(fixture.level.getBlockState(fence).is(Blocks.GRASS_BLOCK), "ground under fence stays");
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void completeFarmPlantsAndGrowsCrops(GameTestHelper helper) {
        var fixture = new Fixture(helper, 16, 16);
        try {
            BlockPos water = fixture.origin.offset(4, -1, 4);
            fixture.level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            var district = fixture.paint(UUID.randomUUID(), "farm", fixture.rect(1, 1, 14, 14),
                crop("carrots"), "print");
            assertField(fixture, district, "carrots");
            int planted = 0;
            int ripe = 0;
            for (SurfaceCell cell : district.cells()) {
                var soil = fixture.level.getBlockState(cell.block());
                var crop = fixture.level.getBlockState(cell.block().above());
                if (crop.is(Blocks.CARROTS)) {
                    helper.assertTrue(soil.is(Blocks.FARMLAND), "carrots grow on farmland");
                    helper.assertValueEqual(soil.getValue(FarmBlock.MOISTURE), 7, "hydrated farmland");
                    planted++;
                    if (((CropBlock) Blocks.CARROTS).isMaxAge(crop)) {
                        ripe++;
                    }
                }
            }
            helper.assertTrue(planted > 100, "most of the field is planted");
            helper.assertTrue(ripe > 0 && ripe < planted, "a mixture of crop ages");
            helper.assertTrue(fixture.level.getBlockState(water).is(Blocks.WATER), "existing water stays");
            helper.succeed();
        } finally {
            fixture.close();
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void completeForestryPlantsAndGrowsTrees(GameTestHelper helper) {
        assertPrintedForestry(helper, "birch_sapling", Blocks.BIRCH_SAPLING, Blocks.BIRCH_LOG, 4);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void completeForestrySpacesLargeTrees(GameTestHelper helper) {
        assertPrintedForestry(helper, "spruce_sapling", Blocks.SPRUCE_SAPLING, Blocks.SPRUCE_LOG, 5);
    }

    private static void assertPrintedForestry(GameTestHelper helper, String cropId, Block seed, Block log, int spacing) {
        var fixture = new Fixture(helper, 25, 25);
        try {
            var district = fixture.paint(UUID.randomUUID(), "forestry", fixture.rect(1, 1, 23, 23),
                crop(cropId), "print");
            assertField(fixture, district, cropId);
            Set<Cell> ring = FieldFence.ring(district);
            List<BlockPos> inside = district.cells().stream().filter(cell -> !ring.contains(cell.column()))
                .map(cell -> cell.block().above()).toList();
            List<BlockPos> saplings = inside.stream()
                .filter(at -> fixture.level.getBlockState(at).is(seed)).toList();
            helper.assertTrue(!saplings.isEmpty(), "some trees are still saplings");
            List<BlockPos> trunks = inside.stream()
                .filter(at -> fixture.level.getBlockState(at).is(log)).toList();
            helper.assertTrue(trunks.size() > 1, "some trees grew");
            Set<BlockPos> planted = new HashSet<>(saplings);
            planted.addAll(trunks);
            for (BlockPos tree : planted) {
                helper.assertTrue(planted.stream().noneMatch(other -> !other.equals(tree)
                    && Math.hypot(other.getX() - tree.getX(), other.getZ() - tree.getZ()) < spacing),
                    "trees respect species spacing");
            }
            for (BlockPos at : inside) {
                if (ring.stream().noneMatch(edge ->
                        Math.abs(edge.x() - at.getX()) <= 2 && Math.abs(edge.z() - at.getZ()) <= 2)) {
                    continue;
                }
                for (int y = at.getY(); y < at.getY() + 16; y++) {
                    BlockPos nearby = at.atY(y);
                    helper.assertTrue(!fixture.level.getBlockState(nearby).is(BlockTags.LOGS),
                        "no tree logs within two cells of the fence at " + nearby);
                }
            }
            helper.succeed();
        } finally {
            fixture.close();
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void roundBrushMatchesDisc(GameTestHelper helper) {
        var fixture = new Fixture(helper, 12, 12);
        try {
            var centre = new SurfaceCell(fixture.origin.offset(6, -1, 6), Direction.UP);
            for (int size : List.of(1, 3, 5, 7)) {
                Set<SurfaceCell> expected = new HashSet<>();
                for (int dx = -size / 2; dx <= size / 2; dx++) {
                    for (int dz = -size / 2; dz <= size / 2; dz++) {
                        double radius = size / 2.0 - 0.25;
                        if (dx * dx + dz * dz <= radius * radius) {
                            expected.add(new SurfaceCell(centre.block().offset(dx, 0, dz), Direction.UP));
                        }
                    }
                }
                helper.assertValueEqual(centre.roundBrush(fixture.level, size), expected, "disc size " + size);
            }
            helper.succeed();
        } finally {
            fixture.close();
        }
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2000)
    public static void completeFarmIsFencedWithAGateOntoItsRoad(GameTestHelper helper) {
        var fixture = new Fixture(helper, 26, 16);
        fixture.road(26, true);
        UUID id = UUID.randomUUID();
        var district = fixture.paint(id, "farm", fixture.rect(2, 1, 16, 12), crop("wheat"), "print");
        Set<Cell> ring = FieldFence.ring(district);
        helper.assertValueEqual(ring.size(), 2 * 16 + 2 * 10, "the fence takes the field's edge");
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> fenced(fixture, ring), "fence printed round the field"))
            .thenExecute(() -> {
                var gates = ring.stream().filter(cell -> fixture.level.getBlockState(fixture.at(cell))
                    .is(BlockTags.FENCE_GATES)).toList();
                helper.assertTrue(!gates.isEmpty(), "the fence has a gate");
                helper.assertTrue(gates.stream().allMatch(cell -> cell.z() == fixture.origin.getZ() + 1),
                    "gates open onto the road: " + gates);
                for (Cell cell : ring) {
                    var state = fixture.level.getBlockState(fixture.at(cell));
                    helper.assertTrue(gates.contains(cell) || FieldFence.railed(fixture.level, fixture.at(cell)),
                        "fence closed at " + cell + ": " + state);
                }
                for (Cell cell : gates) {
                    assertGate(fixture, new FieldFence.Gate(cell, Direction.NORTH), Blocks.STRIPPED_OAK_LOG,
                        Blocks.STRIPPED_OAK_LOG);
                }
                // Residents come in from the road through the gate.
                Walking.INSTANCE.fit(fixture.resident);
                fixture.resident.setOnGround(true);
                var path = fixture.resident.getNavigation().createPath(fixture.origin.offset(10, 0, 7), 0);
                helper.assertTrue(path != null && path.canReach(), "the resident walks into the field");
                boolean throughGate = false;
                for (int i = 0; i < path.getNodeCount(); i++) {
                    throughGate |= gates.contains(new Cell(path.getNode(i).x, path.getNode(i).z));
                }
                helper.assertTrue(throughGate, "the way in is through the gate");
                var zone = ColonyFront.of(fixture.colony).zone(id).orElseThrow();
                helper.assertTrue(zone.cells().stream().noneMatch(at -> ring.contains(new Cell(at.getX(), at.getZ()))),
                    "no crop is planted under the fence");
            })
            // Widening the field moves its fence out: the old eastern line is cleared for the crop.
            .thenExecute(() -> fixture.paint(id, "farm", fixture.rect(18, 1, 6, 12), crop("wheat"), "print"))
            .thenWaitUntil(AsyncWait.until(helper, () -> fenced(fixture, FieldFence.ring(fixture.district(id))),
                "fence printed round the widened field"))
            .thenExecute(() -> {
                for (int z = 2; z < 12; z++) {
                    BlockPos old = fixture.origin.offset(17, 0, z);
                    helper.assertTrue(!fixture.level.getBlockState(old).is(BlockTags.FENCES)
                        && !fixture.level.getBlockState(old).is(BlockTags.LOGS), "old fence line taken down at " + old);
                }
            })
            .thenExecute(fixture::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2000)
    public static void fieldFenceIsOrderedForResidents(GameTestHelper helper) {
        var fixture = new Fixture(helper, 20, 20);
        var district = fixture.paint(UUID.randomUUID(), "forestry", fixture.rect(3, 3, 12, 12),
            crop("oak_sapling"), "");
        var gates = FieldFence.gates(fixture.level, fixture.colony, district);
        helper.assertValueEqual(gates.size(), 1, "a field with no road beside it still has one way in");
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> fixture.hasOrder("district_field_gate")
                && fixture.hasOrder("district_field_fence"), "fence and gate ordered"))
            .thenExecute(() -> {
                helper.assertTrue(FieldFence.ring(district).stream().noneMatch(cell ->
                    FieldFence.railed(fixture.level, fixture.at(cell))), "residents, not the order, build the fence");
                fixture.orders().stream().filter(order -> order.pattern().contains("district_field"))
                    .forEach(fixture::complete);
                assertGate(fixture, gates.getFirst(), Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_OAK_LOG);
            })
            .thenExecute(fixture::close).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2000)
    public static void deletingFieldTakesDownItsFence(GameTestHelper helper) {
        var fixture = new Fixture(helper, 26, 16);
        Cleanup.on(helper, fixture::close);
        fixture.road(26, true);
        UUID id = UUID.randomUUID();
        var district = fixture.paint(id, "farm", fixture.rect(2, 1, 16, 12), crop("beetroots"), "print");
        Set<Cell> ring = FieldFence.ring(district);
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> fenced(fixture, ring)
                && !DistrictGrowth.generating(fixture.colony, id), "fence and gate printed"))
            .thenExecute(() -> {
                helper.assertTrue(ring.stream().anyMatch(cell -> fixture.level.getBlockState(fixture.at(cell))
                    .is(BlockTags.FENCE_GATES)), "a gate was built");
                helper.assertTrue(ring.stream().anyMatch(cell -> {
                    for (int y = 1; y < 6; y++) {
                        if (fixture.level.getBlockState(fixture.at(cell).above(y)).is(Blocks.LANTERN)) {
                            return true;
                        }
                    }
                    return false;
                }), "gate lanterns were built");
                for (var gate : FieldFence.gates(fixture.level, fixture.colony, district)) {
                    assertGate(fixture, gate, Blocks.MOSSY_STONE_BRICKS, Blocks.MOSSY_STONE_BRICK_WALL);
                }
                Districts.delete(fixture.colony, id);
                helper.assertTrue(ColonyFront.of(fixture.colony).zone(id).isEmpty(), "field facility removed");
                for (Cell cell : ring) {
                    BlockPos at = fixture.at(cell);
                    for (int y = 0; y < 6; y++) {
                        helper.assertFalse(fixture.level.getBlockState(at.above(y)).is(FieldFence.MATERIALS),
                            "fence, gate, posts and lanterns removed at " + at.above(y));
                    }
                    helper.assertTrue(fixture.level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK),
                        "field ground preserved at " + at.below());
                }
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 2000)
    public static void fieldGatePavesTheGapToItsRoad(GameTestHelper helper) {
        var fixture = new Fixture(helper, 26, 16);
        Cleanup.on(helper, fixture::close);
        fixture.road(26, true);
        UUID id = UUID.randomUUID();
        var district = fixture.paint(id, "farm", fixture.rect(2, 3, 16, 12), crop("potatoes"), "print");
        var gates = FieldFence.gates(fixture.level, fixture.colony, district);
        helper.assertValueEqual(gates.size(), 1, "one gate faces the nearby road");
        var gate = gates.getFirst();
        helper.assertValueEqual(gate.outward(), Direction.NORTH, "the gate faces the road");
        helper.startSequence()
            .thenWaitUntil(AsyncWait.until(helper, () -> fenced(fixture, FieldFence.ring(district))
                && !DistrictGrowth.generating(fixture.colony, id), "field gate and approach printed"))
            .thenExecute(() -> {
                assertGate(fixture, gate, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_WALL);
                BlockPos at = fixture.at(gate.at());
                for (int distance = 1; distance <= 2; distance++) {
                    helper.assertTrue(fixture.level.getBlockState(at.north(distance).below()).is(Blocks.DIRT_PATH),
                        "the approach crosses the gap to the road");
                }
                helper.assertTrue(fixture.level.getBlockState(at.north(3).below()).is(Blocks.STONE_BRICKS),
                    "the road itself is preserved");
                Set<Cell> posts = new HashSet<>(gate.cells());
                for (Cell cell : FieldFence.ring(district)) {
                    if (!posts.contains(cell)) {
                        helper.assertFalse(fixture.level.getBlockState(fixture.at(cell).above(2)).is(Blocks.LANTERN),
                            "ordinary fence posts have no lanterns");
                        helper.assertTrue(fixture.level.getBlockState(fixture.at(cell).above(2)).isAir(),
                            "ordinary posts are shorter than the gate posts");
                    }
                }
            }).thenSucceed();
    }

    private static void assertGate(Fixture fixture, FieldFence.Gate gate, Block post, Block cap) {
        var helper = fixture.helper;
        BlockPos middle = fixture.at(gate.at());
        helper.assertTrue(fixture.level.getBlockState(middle).is(BlockTags.FENCE_GATES), "the gate stands");
        for (Cell cell : List.of(gate.cells().getFirst(), gate.cells().getLast())) {
            BlockPos at = fixture.at(cell);
            helper.assertTrue(fixture.level.getBlockState(at).is(post), "distinct gate column");
            helper.assertTrue(fixture.level.getBlockState(at.above()).is(post), "tall gate column");
            helper.assertTrue(fixture.level.getBlockState(at.above(2)).is(cap), "gate column cap");
            helper.assertTrue(fixture.level.getBlockState(at.above(3)).is(Blocks.LANTERN), "gate lantern");
        }
        for (int depth = 1; depth <= 2; depth++) {
            helper.assertTrue(fixture.level.getBlockState(middle.relative(gate.outward().getOpposite(), depth)
                .below()).is(Blocks.DIRT_PATH), "the inner gate lane is paved");
        }
    }

    private static boolean fenced(Fixture fixture, Set<Cell> ring) {
        return !ring.isEmpty() && ring.stream().allMatch(cell -> FieldFence.railed(fixture.level, fixture.at(cell))
            || fixture.level.getBlockState(fixture.at(cell)).is(BlockTags.FENCE_GATES));
    }

    private static CompoundTag crop(String id) {
        CompoundTag knobs = new CompoundTag();
        knobs.putString("crop", "minecraft:" + id);
        return knobs;
    }

    private static void assertField(Fixture fixture, District district, String crop) {
        var helper = fixture.helper;
        helper.assertTrue(district.plan().lots().isEmpty() && district.plan().roads().isEmpty(),
            "no construction lots or streets");
        var zones = ColonyFront.of(fixture.colony).zonesIn(fixture.level).stream()
            .filter(zone -> zone.delegation().equals(FarmingContent.PLOT)).toList();
        helper.assertValueEqual(zones.size(), Districts.all(fixture.colony).size(), "one facility per field");
        var zone = zones.stream().filter(found -> found.id().equals(district.id())).findFirst().orElseThrow();
        Set<Cell> kept = FieldFence.kept(fixture.level, fixture.colony, district);
        helper.assertValueEqual(zone.cells(), district.cells().stream().filter(cell -> !kept.contains(cell.column()))
            .map(SurfaceCell::block).collect(Collectors.toSet()), "facility covers the floor inside its fence");
        helper.assertValueEqual(zone.settings().choice(FarmingContent.CROP),
            ResourceLocation.withDefaultNamespace(crop), "facility crop");
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 5000)
    public static void printedTerraceReportsBuilt(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1)).atY(180);
        Set<SurfaceCell> painted = new HashSet<>();
        for (int x = 0; x < 41; x++) {
            for (int z = 0; z < 41; z++) {
                BlockPos at = origin.offset(x, z / 4, z);
                level.getChunkAt(at);
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                painted.add(new SurfaceCell(at, Direction.UP));
            }
        }
        Cleanup.on(helper, () -> {
            Buildings.all(colony).forEach(building -> building.cells().forEach(at ->
                level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState())));
            painted.forEach(cell -> level.setBlockAndUpdate(cell.block(), Blocks.AIR.defaultBlockState()));
            colony.raze();
        });
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        CompoundTag knobs = new CompoundTag();
        knobs.putString("style", "pattern:nordic");
        UUID id = UUID.randomUUID();
        var result = Districts.paintSurfaces(level, colony, id, kind, knobs, 9, painted,
            false, false, false, "print");
        helper.assertTrue(result.applied(), "paint hillside");
        var district = Districts.all(colony).getFirst();
        helper.assertTrue(!district.plan().lots().isEmpty(), "hillside has lots");
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> !DistrictGrowth.generating(colony, id),
            "hillside printing finished")).thenExecute(() -> {
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.settings().getString("district:role").equals("terrace")), "a terrace was printed");
                helper.assertTrue(Buildings.all(colony).stream().anyMatch(building ->
                    building.source().contains("nordic/")), "a hillside house was printed");
                helper.assertTrue(district.plan().lots().stream().filter(lot -> !lot.role().isEmpty()).allMatch(lot ->
                    DistrictGrowth.lotState(level, colony, district, lot).equals("built")),
                    "printed hillside lots report built");
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void everyResidentialStyleGetsATavern(GameTestHelper helper) {
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        Set<Cell> cells = new HashSet<>();
        for (int x = 0; x < 150; x++) {
            for (int z = 0; z < 150; z++) {
                cells.add(new Cell(x, z));
            }
        }
        var plan = DistrictPlanner.plan(cells, DistrictPlan.EMPTY, kind.lots(), 9, List.of(), rect -> true);
        helper.assertTrue(plan.lots().size() >= 20, "large residential plan has at least twenty lots");
        for (String style : List.of("timber", "jp", "med", "hui", "nordic", "desert", "tropical")) {
            CompoundTag knobs = new CompoundTag();
            knobs.putString("style", style);
            var lots = DistrictLayout.assign(kind, knobs, DistrictPlan.EMPTY, plan.lots());
            helper.assertTrue(lots.stream().anyMatch(lot -> lot.role().equals("tavern")),
                style + " has a tavern: " + lots.stream().map(lot -> lot.rect() + ":" + lot.role()).toList());
        }
        helper.succeed();
    }

    // A district files a tavern with an installed offered item when its preferred furniture comes from an optional
    // integration; a slot offering nothing installed leaves the tavern lot unfiled for want of blocks.
    @GameTest(template = "empty_large", templateNamespace = "folkways_core")
    public static void everyResidentialTavernFurnishesWithoutOptionalIntegrations(GameTestHelper helper) {
        for (String style : List.of("timber", "jp", "med", "hui", "nordic", "desert", "tropical")) {
            var pattern = io.github.izakyl.folkways.core.build.draft.Patterns.find(
                ResourceLocation.fromNamespaceAndPath("folkways_vanilla", style + "/tavern")).orElseThrow();
            for (var knob : pattern.knobs().settings()) {
                if (!(knob instanceof io.github.izakyl.folkways.core.front.api.Schema.Setting.Items items)
                        || items.byDefault().stream().anyMatch(filter -> filter.kind()
                            != io.github.izakyl.folkways.core.item.api.ItemFilter.Kind.ITEM
                            || net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(filter.id()))) {
                    continue;
                }
                helper.assertTrue(pattern.face().offered(knob.key()).stream()
                    .map(option -> ResourceLocation.tryParse(option.key()))
                    .anyMatch(id -> id != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)),
                    style + " tavern offers an installed " + knob.key());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 1000,
        batch = "district_large_hillside")
    public static void largeResidentialPlanningBudget(GameTestHelper helper) {
        var level = helper.getLevel();
        var colony = Colonies.mint(level.getServer());
        var kind = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:residential")).orElseThrow();
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1)).atY(290);
        Set<SurfaceCell> painted = new HashSet<>();
        for (int x = 0; x < 150; x++) {
            for (int z = 0; z < 150; z++) {
                BlockPos at = origin.offset(x, (x + z) / 24, z);
                level.getChunkAt(at);
                level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
                painted.add(new SurfaceCell(at, Direction.UP));
            }
        }
        try {
            UUID id = UUID.randomUUID();
            Set<SurfaceCell> first = painted.stream().filter(cell -> cell.z() < origin.getZ() + 75)
                .collect(Collectors.toSet());
            long start = System.nanoTime();
            var initial = Districts.paintSurfaces(level, colony, id, kind, new CompoundTag(), 9,
                first, false, false, false, "");
            long initialElapsed = System.nanoTime() - start;
            helper.assertTrue(initial.applied(), "initial hillside paint");
            DistrictGrowth.stop(colony, id);
            start = System.nanoTime();
            var result = Districts.paintSurfaces(level, colony, id, kind, new CompoundTag(), 9,
                painted, false, false, true, "");
            long elapsed = System.nanoTime() - start;
            var lots = result.districts().getFirst().plan().lots();
            helper.assertTrue(lots.size() >= 20, "gentle hillside has at least twenty lots: " + lots.size());
            helper.assertTrue(lots.stream().anyMatch(lot -> lot.rect().z() > origin.getZ() + 75),
                "lots in the south of the hillside");
            PerfBudget.check(helper, "largeResidentialPlanningBudget", elapsed, elapsed, elapsed,
                1_000_000_000L, 1_000_000_000L);
            PerfBudget.check(helper, "largeResidentialInitialPaint", initialElapsed, initialElapsed, initialElapsed,
                1_000_000_000L, 1_000_000_000L);
            Districts.delete(colony, id);
            var road = DistrictKinds.find(ResourceLocation.parse("folkways_vanilla:road")).orElseThrow();
            List<Cell> points = new java.util.ArrayList<>();
            for (int z = 5; z < 145; z += 7) {
                points.add(new Cell(origin.getX() + 5, origin.getZ() + z));
                points.add(new Cell(origin.getX() + 144, origin.getZ() + z));
                points.add(new Cell(origin.getX() + 144, origin.getZ() + z + 3));
                points.add(new Cell(origin.getX() + 5, origin.getZ() + z + 3));
            }
            start = System.nanoTime();
            Set<Cell> roadCells = Districts.polyline(points, 3);
            var route = painted.stream().filter(cell -> roadCells.contains(cell.column())).collect(Collectors.toSet());
            Districts.paintSurfaces(level, colony, UUID.randomUUID(), road, new CompoundTag(), 9,
                route, false, false, true, "");
            long roadElapsed = System.nanoTime() - start;
            PerfBudget.check(helper, "longRoadPlanningBudget", roadElapsed, roadElapsed, roadElapsed,
                500_000_000L, 500_000_000L);
            CompoundTag med = new CompoundTag();
            med.putString("style", "pattern:med");
            Set<SurfaceCell> medium = painted.stream().filter(cell -> cell.x() < origin.getX() + 100
                && cell.z() < origin.getZ() + 100).collect(Collectors.toSet());
            var mediterranean = Districts.paintSurfaces(level, colony, UUID.randomUUID(), kind, med, 9,
                medium, false, false, true, "").districts().getFirst();
            long houses = mediterranean.plan().lots().stream().filter(lot -> lot.role().endsWith("home")).count();
            helper.assertTrue(houses >= 6,
                "medium Mediterranean hillside assigns more than three houses: "
                    + mediterranean.plan().lots().stream().map(lot -> lot.rect() + ":" + lot.role()).toList());
            helper.assertTrue(mediterranean.plan().lots().stream().noneMatch(lot -> lot.role().isEmpty()),
                "Mediterranean parcels fit the ordinary buildings");
            helper.succeed();
        } finally {
            colony.raze();
            painted.forEach(cell -> level.setBlockAndUpdate(cell.block(), Blocks.AIR.defaultBlockState()));
        }
    }

    static final class Fixture {
        final GameTestHelper helper;
        final ServerLevel level;
        final Colony colony;
        final BlockPos origin;
        final ResidentEntity resident;

        Fixture(GameTestHelper helper, int width, int depth) {
            this(helper, width, depth, 32);
        }

        Fixture(GameTestHelper helper, int width, int depth, int height) {
            this.helper = helper;
            this.level = helper.getLevel();
            colony = Colonies.mint(level.getServer());
            origin = helper.absolutePos(new BlockPos(0, 1, 0)).atY(height);
            for (int x = -1; x <= width; x++) {
                for (int z = -1; z <= depth; z++) {
                    BlockPos at = origin.offset(x, 0, z);
                    level.getChunkAt(at);
                    level.setBlockAndUpdate(at.below(), Blocks.GRASS_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                }
            }
            resident = PersonBody.RESIDENT.get().create(level);
            resident.setNoAi(true);
            resident.moveTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
            level.addFreshEntity(resident);
            colony.hold(PersonContent.ID, Claimed.Entity.of(resident)).orElseThrow();
            resident.joinColony(colony.id());
        }

        Set<Cell> rect(int x, int z, int width, int depth) {
            Set<Cell> cells = new HashSet<>();
            for (int a = x; a < x + width; a++) {
                for (int b = z; b < z + depth; b++) {
                    cells.add(new Cell(origin.getX() + a, origin.getZ() + b));
                }
            }
            return cells;
        }

        District paint(String kind, Set<Cell> cells) {
            return paint(kind, cells, new CompoundTag());
        }

        District paint(String kind, Set<Cell> cells, CompoundTag knobs) {
            return paint(UUID.randomUUID(), kind, cells, knobs, "");
        }

        District paint(UUID id, String kind, Set<Cell> cells, CompoundTag knobs, String realize) {
            Set<SurfaceCell> surfaces = cells.stream().map(cell -> new SurfaceCell(
                new BlockPos(cell.x(), origin.getY() - 1, cell.z()), Direction.UP)).collect(Collectors.toSet());
            var result = Districts.paintSurfaces(level, colony, id,
                DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
                knobs, 11, surfaces, false, false, false, realize);
            helper.assertTrue(result.applied(), "paint " + kind + ": " + result.reason());
            return Districts.all(colony).stream().filter(district -> district.id().equals(id)).findFirst()
                .orElseGet(() -> result.districts().getLast());
        }

        BlockPos at(Cell cell) {
            return new BlockPos(cell.x(), origin.getY(), cell.z());
        }

        District district(UUID id) {
            return Districts.all(colony).stream().filter(district -> district.id().equals(id)).findFirst()
                .orElseThrow();
        }

        void road(int length, boolean paved) {
            if (paved) {
                for (int x = 0; x < length; x++) {
                    level.setBlockAndUpdate(origin.offset(x, -1, 0), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            paint("road", rect(0, 0, length, 1));
        }

        /** Whether an order paves a way: a street, a road or a bridge on one. */
        static boolean paving(Commissioning.Order order) {
            return order.pattern().contains("district_road") || order.pattern().endsWith(":road")
                || order.pattern().endsWith(":arch_bridge");
        }

        void advance() {
            ColonyWays.advance(ColonyData.find(level.getServer(), colony.id()).orElseThrow(), level);
        }

        List<Commissioning.Order> orders() {
            return Commissioning.source().orElseThrow().orders(colony);
        }

        boolean hasOrder(String pattern) {
            advance();
            return orders().stream().anyMatch(order -> order.pattern().contains(pattern));
        }

        long buildingCount(String pattern) {
            return Buildings.all(colony).stream().filter(building -> building.source().contains(pattern)).count();
        }

        void assertLot(Commissioning.Order order, Lot lot) {
            var min = order.marks().getFirst();
            var max = order.marks().getLast();
            helper.assertValueEqual(min.getX(), lot.rect().x(), "nearest lot x");
            helper.assertValueEqual(min.getZ(), lot.rect().z(), "nearest lot z");
            helper.assertValueEqual(max.getX(), lot.rect().x() + lot.rect().width() - 1, "nearest lot width");
            helper.assertValueEqual(max.getZ(), lot.rect().z() + lot.rect().depth() - 1, "nearest lot depth");
        }

        // Match the construction target directly, as the existing construction GameTests do.
        void complete(Commissioning.Order requested) {
            Reader book = Reader.of(colony.kept(BuildContent.ID).getCompound("book"));
            var order = book.children("buildOrders").stream()
                .map(entry -> BlueprintBuildOrder.load(entry, level.registryAccess()).orElseThrow())
                .filter(filed -> filed.id().equals(requested.id())).findFirst().orElseThrow();
            var blueprint = book.children("blueprints").stream()
                .map(entry -> Blueprint.load(entry, level.registryAccess()).orElseThrow())
                .filter(drawing -> drawing.id().equals(order.blueprintId())).findFirst().orElseThrow();
            for (var block : blueprint.blocks()) {
                level.setBlock(order.anchor().cell().offset(block.offset()), block.state(),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }

        void close() {
            resident.discard();
            colony.raze();
        }
    }
}
