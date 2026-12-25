package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.build.Building;
import io.github.izakyl.folkways.core.build.Buildings;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.DistrictStrands;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.item.api.ItemDrops;
import io.github.izakyl.folkways.core.testing.AsyncWait;
import io.github.izakyl.folkways.core.testing.Cleanup;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.vanilla.DistrictGrowthGameTests.Fixture;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A right of way painted over districts already laid out: what it takes down, what it leaves standing, and how the
 * districts it cuts are laid out again around it.
 */
@EventBusSubscriber(modid = FolkwaysVanillaMod.ID, bus = EventBusSubscriber.Bus.MOD)
@GameTestHolder(FolkwaysVanillaMod.ID)
@PrefixGameTestTemplate(false)
public final class DistrictOverlapGameTests {

    @SubscribeEvent
    public static void register(RegisterGameTestsEvent event) {
        event.register(DistrictOverlapGameTests.class);
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 8000,
        batch = "district_overlap_demolition")
    public static void roadThroughCompletedHouse(GameTestHelper helper) {
        var town = town(helper);
        Fixture fixture = town.fixture;
        // The elevated 60x40 town and its verges extend beyond the empty_large structure's forced chunks.
        // Keep the whole fixture loaded for the asynchronous draws and the resident's path probes. The
        // batch runner releases the forced chunks before spawning the next batch.
        for (int x = (fixture.origin.getX() - 16) >> 4; x <= (fixture.origin.getX() + 76) >> 4; x++) {
            for (int z = (fixture.origin.getZ() - 24) >> 4; z <= (fixture.origin.getZ() + 56) >> 4; z++) {
                fixture.level.setChunkForced(x, z, true);
            }
        }
        UUID road = UUID.randomUUID();
        Map<UUID, Building> struck = new HashMap<>();
        Map<UUID, Building> spared = new HashMap<>();
        Set<Lot> clipped = new HashSet<>();
        Map<Integer, BlockPos> line = new HashMap<>();
        List<String> refusals = new ArrayList<>();
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, town.id);
        }, "town printed")).thenExecute(() -> {
            List<Building> houses = Buildings.all(fixture.colony).stream()
                .filter(building -> building.settings().getString("district:id").equals(town.id.toString()))
                .filter(building -> !Set.of("street", "strand", "surface_street", "terrace")
                    .contains(building.settings().getString("district:role"))).toList();
            helper.assertTrue(houses.size() > 1, "multiple houses complete");
            District district = current(fixture, town.id);
            Map<String, Lot> lots = new HashMap<>();
            district.plan().lots().forEach(lot -> lots.put(DistrictGrowth.lotKey(lot), lot));
            int originX = fixture.origin.getX();
            int originZ = fixture.origin.getZ();
            Set<Cell> band = Set.of();
            List<Cell> route = List.of();
            // The layout depends on the ground and on which houses fit. A road along either axis can
            // exercise the same cut, even when the printed houses are arranged side by side.
            search: for (int width : List.of(5, 3, 1)) {
                for (boolean northSouth : List.of(true, false)) {
                    for (int across = 0; across < (northSouth ? 60 : 40); across++) {
                        Cell from = northSouth ? new Cell(originX + across, originZ + 1)
                            : new Cell(originX, originZ + 1 + across);
                        Cell to = northSouth ? new Cell(originX + across, originZ + 40)
                            : new Cell(originX + 59, originZ + 1 + across);
                        Set<Cell> candidate = Districts.polyline(List.of(from, to), width);
                        struck.clear();
                        spared.clear();
                        clipped.clear();
                        for (Building building : houses) {
                            Lot lot = lots.get(building.settings().getString("district:lot"));
                            if (footprint(building).stream().anyMatch(candidate::contains)) {
                                struck.put(building.id(), building);
                            } else {
                                spared.put(building.id(), building);
                                if (lot.rect().cells().anyMatch(candidate::contains) && lot.rect().cells()
                                        .filter(candidate::contains).noneMatch(cell -> Districts.occupied(fixture.level,
                                            cell, Districts.stance(fixture.level, lot.anchors(), cell)))) {
                                    clipped.add(lot);
                                }
                            }
                        }
                        if (!struck.isEmpty() && !clipped.isEmpty()) {
                            band = candidate;
                            route = List.of(from, to);
                            break search;
                        }
                    }
                }
            }
            helper.assertTrue(!band.isEmpty(), "the road strikes a house and clips another yard");
            Set<SurfaceCell> roof = new HashSet<>();
            for (Cell cell : band) {
                BlockPos at = new BlockPos(cell.x(), fixture.origin.getY() + 25, cell.z());
                while (fixture.level.getBlockState(at).isAir() && at.getY() >= fixture.origin.getY()) {
                    at = at.below();
                }
                roof.add(new SurfaceCell(at, Direction.UP));
            }
            var kind = DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, "road"))
                .orElseThrow();
            var asked = Districts.paintSurfaces(fixture.level, fixture.colony, road, kind, new CompoundTag(), 11,
                roof, false, false, false, "print", false, refusals::add);
            helper.assertTrue(!asked.applied() && !asked.conflicts().isEmpty(), "demolition asks for confirmation");
            var painted = Districts.paintSurfaces(fixture.level, fixture.colony, road, kind, new CompoundTag(), 11,
                roof, false, true, false, "print", false, refusals::add);
            helper.assertTrue(painted.applied(), "confirmed road painted: " + painted.reason());
            // Print-mode demolition is synchronous; check the old house before asynchronous
            // district growth has a chance to put new buildings in the same space.
            for (Building building : struck.values()) {
                helper.assertTrue(building.cells().stream().filter(at -> at.getY() > fixture.origin.getY() + 6)
                    .allMatch(at -> fixture.level.getBlockState(at).isAir()), "struck house taken down before rebuilding");
            }
            current(fixture, road);
            Cell from = route.getFirst();
            Cell to = route.getLast();
            for (int i = 0; i <= from.distance(to); i++) {
                line.put(i, new BlockPos(from.x() + Integer.signum(to.x() - from.x()) * i,
                    fixture.origin.getY(), from.z() + Integer.signum(to.z() - from.z()) * i));
            }
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !line.isEmpty() && Districts.all(fixture.colony).stream().noneMatch(district ->
                DistrictGrowth.generating(fixture.colony, district.id()));
        }, "road printed")).thenExecute(() -> {
            List<Building> standing = Buildings.all(fixture.colony);
            Set<UUID> remaining = standing.stream().map(Building::id)
                .collect(java.util.stream.Collectors.toSet());
            // Replanning can print a replacement house in part of the retired house's footprint.
            // Only cells not occupied by a surviving or newly printed building must be empty.
            Set<BlockPos> rebuilt = new HashSet<>();
            standing.forEach(building -> rebuilt.addAll(building.cells()));
            for (Building building : struck.values()) {
                helper.assertTrue(!remaining.contains(building.id()), "struck house retired");
                List<BlockPos> retired = building.cells().stream()
                    .filter(at -> at.getY() > fixture.origin.getY() + 6 && !rebuilt.contains(at)).toList();
                helper.assertFalse(retired.isEmpty(), "the road leaves part of the old house unoccupied");
                helper.assertTrue(retired.stream().allMatch(at -> fixture.level.getBlockState(at).isAir()),
                    "struck house taken down outside the replacement buildings");
            }
            for (Building building : spared.values()) {
                helper.assertTrue(remaining.contains(building.id()), "untouched house remains registered");
                helper.assertTrue(building.cells().stream().anyMatch(at -> at.getY() > fixture.origin.getY() + 4
                    && !fixture.level.getBlockState(at).isAir()), "untouched house stands");
            }
            District district = current(fixture, town.id);
            for (Lot lot : clipped) {
                helper.assertTrue(district.plan().lots().contains(lot), "a house with a clipped yard keeps its lot");
                helper.assertTrue(district.filed().containsKey(DistrictGrowth.lotKey(lot)), "its filing is retained");
            }
            for (Building building : struck.values()) {
                helper.assertTrue(district.plan().lots().stream().noneMatch(lot -> DistrictGrowth.lotKey(lot)
                    .equals(building.settings().getString("district:lot"))), "demolished house loses its lot");
            }
            helper.assertTrue(refusals.isEmpty(), "road filed without refusals: " + refusals);
            District finished = current(fixture, road);
            List<BlockPos> filed = finished.filed().values().stream()
                .flatMap(filing -> filing.street().stream()).toList();
            helper.assertFalse(filed.isEmpty(), "road filed");
            // Use the actual printed stances (a replacement road need not stay at the original
            // ground height), and walk in local legs so a 60-block cut does not exhaust the
            // resident's single-path search range when there are bends or height changes.
            int end = line.keySet().stream().max(Integer::compare).orElseThrow();
            Map<Integer, BlockPos> stops = new HashMap<>();
            int previous = -1;
            for (int i = 0; ; i = Math.min(i + 12, end)) {
                BlockPos expected = line.get(i);
                BlockPos stand = filed.stream().min(Comparator.comparingInt((BlockPos at) ->
                    Math.abs(at.getX() - expected.getX()) + Math.abs(at.getZ() - expected.getZ()))
                    .thenComparingInt(at -> Math.abs(at.getY() - expected.getY()))
                    .thenComparing(Comparator.naturalOrder())).orElseThrow();
                helper.assertTrue(Math.abs(stand.getX() - expected.getX()) + Math.abs(stand.getZ() - expected.getZ())
                    <= 3, "the printed road reaches the cut at " + expected);
                stops.put(i, stand);
                if (previous >= 0) {
                    DistrictRoadGameTests.assertWalks(fixture, stops, previous, i);
                }
                if (i == end) {
                    break;
                }
                previous = i;
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 8000,
        batch = "district_overlap_road")
    public static void roadThroughTownTakesDownOnlyWhatIsInItsWay(GameTestHelper helper) {
        var fixture = town(helper);
        UUID town = fixture.id;
        Map<String, Lot> before = new HashMap<>();
        Set<String> standing = new HashSet<>();
        Set<String> struck = new HashSet<>();
        Set<Cell> band = Districts.polyline(List.of(cell(fixture, 28, 1), cell(fixture, 28, 40)), 3);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.fixture.advance();
            return !DistrictGrowth.generating(fixture.fixture.colony, town);
        }, "town printed")).thenExecute(() -> {
            District district = current(fixture.fixture, town);
            for (Lot lot : district.plan().lots()) {
                before.put(DistrictGrowth.lotKey(lot), lot);
                if (DistrictGrowth.lotState(fixture.fixture.level, fixture.fixture.colony, district, lot).equals("built")) {
                    standing.add(DistrictGrowth.lotKey(lot));
                }
            }
            helper.assertTrue(!standing.isEmpty(), "the town has houses before the road comes");
            var asked = paint(fixture.fixture, "road", band, false);
            Set<Cell> inTheWay = new TreeSet<>();
            Set<Cell> ways = Districts.roads(fixture.fixture.colony, fixture.fixture.level);
            for (Cell cell : band) {
                if (ways.contains(cell)) {
                    continue;
                }
                BlockPos ground = district.cells().stream().filter(surface -> surface.face() == Direction.UP
                    && surface.column().equals(cell)).findFirst().map(surface -> surface.block().above())
                    .orElseGet(() -> Districts.stance(fixture.fixture.level, district.cells(), cell));
                if (Districts.builtOn(fixture.fixture.level, ground)) {
                    inTheWay.add(cell);
                }
            }
            for (Building building : Buildings.all(fixture.fixture.colony)) {
                if (building.settings().getString("district:id").equals(town.toString())
                        && standing.contains(building.settings().getString("district:lot"))) {
                    footprint(building).stream().filter(band::contains).forEach(inTheWay::add);
                }
            }
            for (String key : standing) {
                if (before.get(key).rect().cells().anyMatch(inTheWay::contains)) {
                    struck.add(key);
                }
            }
            helper.assertValueEqual(new TreeSet<>(asked.conflicts()), inTheWay,
                "the painter confirms exactly what stands on the road's ground");
            paint(fixture.fixture, "road", band, true);
        }).thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.fixture.advance();
            return Districts.all(fixture.fixture.colony).stream().noneMatch(district ->
                DistrictGrowth.generating(fixture.fixture.colony, district.id()));
        }, "road printed")).thenExecute(() -> {
            District district = current(fixture.fixture, town);
            Set<String> after = new HashSet<>();
            district.plan().lots().forEach(lot -> after.add(DistrictGrowth.lotKey(lot)));
            for (String key : standing) {
                Lot lot = before.get(key);
                if (!after.contains(key)) {
                    helper.assertTrue(struck.contains(key), "a house off the road keeps its lot: " + lot.rect());
                } else {
                    helper.assertValueEqual(district.plan().lots().stream().filter(kept ->
                        DistrictGrowth.lotKey(kept).equals(key)).findFirst().orElseThrow(), lot,
                        "a house the road passes keeps its lot as it was");
                    helper.assertValueEqual(DistrictGrowth.lotState(fixture.fixture.level, fixture.fixture.colony,
                        district, lot), "built", "a house the road passes still stands");
                }
            }
            assertConnected(fixture.fixture, district);
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 8000,
        batch = "district_overlap_wall")
    public static void wallAcrossTownGatesTheRoad(GameTestHelper helper) {
        var fixture = town(helper);
        UUID town = fixture.id;
        Set<Cell> band = Districts.polyline(List.of(cell(fixture, 29, -14), cell(fixture, 29, 40)), 3);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.fixture.advance();
            return !DistrictGrowth.generating(fixture.fixture.colony, town);
        }, "town printed")).thenExecute(() -> paint(fixture.fixture, "wall", band, true))
            .thenWaitUntil(AsyncWait.until(helper, () -> {
                fixture.fixture.advance();
                return Districts.all(fixture.fixture.colony).stream().noneMatch(district ->
                    DistrictGrowth.generating(fixture.fixture.colony, district.id()));
            }, "wall printed")).thenExecute(() -> {
                District district = current(fixture.fixture, town);
                helper.assertTrue(district.plan().lots().stream().noneMatch(lot -> lot.rect().cells()
                    .anyMatch(band::contains) && !DistrictGrowth.lotState(fixture.fixture.level,
                        fixture.fixture.colony, district, lot).equals("built")),
                    "no new lot is laid out under the wall");
                assertConnected(fixture.fixture, district);
                // The road along the town's edge passes the wall through its gate.
                var resident = fixture.fixture.resident;
                BlockPos west = fixture.fixture.origin.east(20);
                resident.moveTo(west.getX() + 0.5, west.getY(), west.getZ() + 0.5);
                io.github.izakyl.folkways.core.work.support.walk.Walking.INSTANCE.fit(resident);
                resident.setOnGround(true);
                var path = resident.getNavigation().createPath(fixture.fixture.origin.east(38), 0);
                helper.assertTrue(path != null && path.canReach(), "the road passes the wall");
                BlockPos gate = fixture.fixture.origin.east(29);
                int standing = 0;
                for (int z = 1; z <= 40; z++) {
                    if (fixture.fixture.level.getBlockState(gate.south(z).above(3)).isSolid()) {
                        standing++;
                    }
                }
                helper.assertTrue(standing >= 28, "the wall stands across the town, but for its gates: " + standing);
            }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 8000,
        batch = "district_overlap_railway")
    public static void railwayCrossesRoadOnTheLevel(GameTestHelper helper) {
        var kind = DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, "railway"));
        if (!BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("create:track"))) {
            helper.assertTrue(kind.isEmpty(), "without Create there is no railway district");
            helper.succeed();
            return;
        }
        helper.assertTrue(kind.isPresent(), "with Create a railway can be painted");
        var fixture = new Fixture(helper, 50, 3, 32);
        Cleanup.on(helper, fixture::close);
        ground(fixture, 50, 40);
        fixture.road(50, false);
        Set<Cell> band = Districts.polyline(List.of(new Cell(fixture.origin.getX() + 25, fixture.origin.getZ() - 19),
            new Cell(fixture.origin.getX() + 25, fixture.origin.getZ() + 19)), 3);
        paint(fixture, "railway", band, true);
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return Districts.all(fixture.colony).stream().noneMatch(district ->
                DistrictGrowth.generating(fixture.colony, district.id()));
        }, "railway laid")).thenExecute(() -> {
            var track = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:track"));
            int laid = 0;
            for (BlockPos at : BlockPos.betweenClosed(fixture.origin.offset(23, -2, -19),
                    fixture.origin.offset(27, 3, 19))) {
                if (fixture.level.getBlockState(at).is(track)) {
                    laid++;
                }
            }
            helper.assertTrue(laid >= 30, "track runs the length of the railway: " + laid);
            BlockPos crossing = fixture.origin.east(25);
            helper.assertTrue(Footing.isPassable(fixture.level, crossing.above())
                && !fixture.level.getBlockState(crossing.above()).isSolid(), "the road crosses the line on the level");
        }).thenSucceed();
    }

    private static Set<Cell> footprint(Building building) {
        Set<Cell> columns = new HashSet<>();
        building.cells().forEach(at -> columns.add(new Cell(at.getX(), at.getZ())));
        return columns;
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", timeoutTicks = 8000,
        batch = "district_overlap_house_approaches")
    public static void everyHouseFacesAndWalksToStreet(GameTestHelper helper) {
        Town town = town(helper);
        Fixture fixture = town.fixture;
        helper.startSequence().thenWaitUntil(AsyncWait.until(helper, () -> {
            fixture.advance();
            return !DistrictGrowth.generating(fixture.colony, town.id);
        }, "town printed")).thenExecute(() -> {
            District district = current(fixture, town.id);
            assertConnected(fixture, district);
            boolean bends = DistrictStrands.of(district.plan().streets()).stream().anyMatch(strand -> {
                List<Cell> points = strand.points();
                for (int i = 1; i < points.size(); i++) {
                    if (points.get(i).x() != points.get(i - 1).x() && points.get(i).z() != points.get(i - 1).z()) {
                        return true;
                    }
                }
                return false;
            });
            helper.assertTrue(bends, "at least one street runs at a non-right angle");
            Map<String, Lot> lots = new HashMap<>();
            district.plan().lots().forEach(lot -> lots.put(DistrictGrowth.lotKey(lot), lot));
            List<Building> homes = Buildings.all(fixture.colony).stream()
                .filter(building -> building.settings().getString("district:id").equals(town.id.toString()))
                .filter(building -> Set.of("home", "small_home").contains(building.settings().getString("district:role")))
                .toList();
            helper.assertTrue(homes.size() > 1, "multiple houses were printed");
            for (Building home : homes) {
                Lot lot = lots.get(home.settings().getString("district:lot"));
                List<BlockPos> approach = home.marks().cells().getOrDefault("district:approach", List.of());
                helper.assertTrue(!approach.isEmpty(), "house has a paved approach: " + home.anchor());
                BlockPos door = approach.getFirst().relative(lot.facing().getOpposite());
                helper.assertTrue(java.util.stream.Stream.of(door, door.above(), door.below()).anyMatch(at -> {
                    var state = fixture.level.getBlockState(at);
                    return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
                }), "the approach ends outside the front door: " + door);
                BlockPos road = home.marks().cells().get("district:start").getFirst();
                helper.assertTrue(Districts.roads(fixture.colony, fixture.level).contains(new Cell(road.getX(), road.getZ())),
                    "the approach reaches the planned road network");
                helper.assertTrue(approach.stream().anyMatch(at ->
                    fixture.level.getBlockState(at.below()).is(Blocks.STONE_BRICKS)),
                    "the yard is paved with the district's road material");
                BlockPos previous = road;
                for (BlockPos at : approach.reversed()) {
                    helper.assertTrue(Math.abs(at.getY() - previous.getY()) <= 1
                        && Math.abs(at.getX() - previous.getX()) + Math.abs(at.getZ() - previous.getZ()) == 1,
                        "the approach is a continuous walking step: " + previous + " to " + at);
                    helper.assertTrue(Footing.withFeetAt(fixture.level, at) || DistrictReach.onHalfStep(fixture.level, at),
                        "the approach can be stood on: " + at);
                    previous = at;
                }
                DistrictRoadGameTests.assertWalks(fixture, Map.of(0, approach.getFirst(), 1, road), 0, 1);
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty_large", templateNamespace = "folkways_core", batch = "district_overlap_organic")
    public static void organicPlanKeepsLotsAndLanes(GameTestHelper helper) {
        var kind = DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, "residential"))
            .orElseThrow();
        Set<Cell> land = new DistrictPlan.Rect(0, 0, 100, 100).cells().collect(java.util.stream.Collectors.toSet());
        var plan = DistrictPlanner.plan(land, DistrictPlan.EMPTY, kind.lots(), 11, List.of(), rect -> true);
        var again = DistrictPlanner.plan(new TreeSet<>(land), DistrictPlan.EMPTY, kind.lots(), 11, List.of(), rect -> true);
        helper.assertValueEqual(plan, again, "the organic plan is deterministic");
        helper.assertTrue(plan.lots().size() >= 10, "the streets leave room for a town");
        Set<Cell> roads = plan.roads();
        Cell main = plan.streets().stream().min(Cell::compareTo).orElseThrow();
        helper.assertTrue(plan.lots().stream().allMatch(lot -> roads.contains(lot.frontage())
            && !DistrictReach.path(lot.frontage(), main, (from, to) -> roads.contains(to) ? 1 : -1).isEmpty()),
            "all parcels retain connected street frontage");
        helper.assertTrue(plan.lots().stream().anyMatch(lot -> plan.connections().contains(lot.frontage())),
            "a verge lane connects a set-back parcel to the main street");
        var widths = DistrictStrands.of(plan.streets()).stream().map(DistrictStrands.Strand::width).distinct().toList();
        helper.assertTrue(widths.contains(kind.lots().streetWidth()) && widths.contains(kind.lots().streetWidth() - 1),
            "main streets and lanes have different widths: " + widths);
        helper.succeed();
    }

    private record Town(Fixture fixture, UUID id) {
    }

    /** A road along the south edge and a printed town north of it. */
    private static Town town(GameTestHelper helper) {
        var fixture = new Fixture(helper, 60, 40, 32);
        Cleanup.on(helper, fixture::close);
        ground(fixture, 60, 40);
        fixture.road(60, true);
        UUID id = UUID.randomUUID();
        fixture.paint(id, "residential", fixture.rect(0, 1, 60, 40), new CompoundTag(), "print");
        return new Town(fixture, id);
    }

    /** Level ground about the fixture, room for a road's verges and a wall's towers; gone when the test is. */
    private static void ground(Fixture fixture, int width, int depth) {
        BlockPos origin = fixture.origin;
        for (int x = -16; x < width + 16; x++) {
            for (int z = -24; z < depth + 16; z++) {
                for (int y = 0; y <= 40; y++) {
                    BlockPos at = origin.offset(x, y, z);
                    if (!fixture.level.getBlockState(at).isAir()) {
                        fixture.level.setBlock(at, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
                fixture.level.setBlock(origin.offset(x, -2, z), Blocks.DIRT.defaultBlockState(), 2);
                fixture.level.setBlock(origin.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            }
        }
        Cleanup.on(fixture.helper, () -> {
            BlockPos min = origin.offset(-16, -2, -24);
            BlockPos max = origin.offset(width + 16, 40, depth + 16);
            // The elevated town extends beyond its GameTest structure. Removing supports can
            // drop torches, doors and other blocks into the next batch's fixtures far below.
            var removed = ItemDrops.capture(fixture.level, new AABB(min).minmax(new AABB(max)).inflate(1), () -> {
                for (BlockPos at : BlockPos.betweenClosed(min, max)) {
                    fixture.level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                return null;
            });
            if (!removed.items().isEmpty()) {
                com.mojang.logging.LogUtils.getLogger().info("Discarded elevated district teardown drops at {}: {}",
                    origin, removed.items());
            }
        });
    }

    private static Cell cell(Town town, int x, int z) {
        return new Cell(town.fixture.origin.getX() + x, town.fixture.origin.getZ() + z);
    }

    private static Districts.Paint paint(Fixture fixture, String kind, Set<Cell> band, boolean confirm) {
        return Districts.paint(fixture.level, fixture.colony, UUID.randomUUID(),
            DistrictKinds.find(ResourceLocation.fromNamespaceAndPath(FolkwaysVanillaMod.ID, kind)).orElseThrow(),
            new CompoundTag(), 11, band, false, confirm, false, "print", false, reason -> {});
    }

    private static District current(Fixture fixture, UUID id) {
        return Districts.all(fixture.colony).stream().filter(district -> district.id().equals(id))
            .findFirst().orElseThrow(() -> new GameTestAssertException("missing district " + id));
    }

    /** Every street left in the district reaches a road outside it, and every lot fronts a way. */
    private static void assertConnected(Fixture fixture, District district) {
        Set<Cell> outside = Districts.roads(fixture.colony, fixture.level);
        outside.removeAll(district.plan().roads());
        Set<Cell> streets = new HashSet<>(district.plan().roads());
        Set<Cell> left = new TreeSet<>(streets);
        while (!left.isEmpty()) {
            Set<Cell> piece = new HashSet<>();
            var queue = new ArrayDeque<Cell>(List.of(left.iterator().next()));
            while (!queue.isEmpty()) {
                Cell at = queue.remove();
                if (!streets.contains(at) || !piece.add(at)) {
                    continue;
                }
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    queue.add(at.move(side));
                }
            }
            left.removeAll(piece);
            fixture.helper.assertTrue(piece.stream().anyMatch(cell -> Direction.Plane.HORIZONTAL.stream()
                .anyMatch(side -> outside.contains(cell.move(side)))), "a street piece reaches a road: " + piece);
        }
        Set<Cell> ways = new HashSet<>(outside);
        ways.addAll(streets);
        for (Lot lot : district.plan().lots()) {
            fixture.helper.assertTrue(ways.contains(lot.frontage()), "a lot fronts a way: " + lot.rect());
        }
    }
}
