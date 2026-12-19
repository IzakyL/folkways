package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner.Parameters;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner.Range;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DistrictPlannerTest {

    private static final Parameters PARAMETERS =
        new Parameters(new Range(4, 7), new Range(4, 8), 20, 48, 2, 16, 0.1, true);

    private static final Parameters RESIDENTIAL =
        new Parameters(new Range(17, 27), new Range(17, 36), 1, 972, 3, 64, 0, true);

    private static final Parameters ORGANIC =
        new Parameters(new Range(17, 27), new Range(17, 36), 1, 972, 3, 64, 0.6, true);

    private static Set<Cell> square() {
        return square(40);
    }

    private static Set<Cell> square(int size) {
        Set<Cell> cells = new HashSet<>();
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                cells.add(new Cell(x, z));
            }
        }
        return cells;
    }

    private static DistrictPlan plan(Set<Cell> cells, DistrictPlan old) {
        return DistrictPlanner.plan(cells, old, PARAMETERS, 1234, List.of("home", "shop"), rect -> true);
    }

    @Test
    public void lotsFrontStreetAndRespectDimensions() {
        Set<Cell> cells = square();
        DistrictPlan result = plan(cells, DistrictPlan.EMPTY);
        assertFalse(result.lots().isEmpty());
        Set<Cell> used = new HashSet<>(result.streets());
        used.addAll(result.connections());
        for (var lot : result.lots()) {
            assertAccess(result, lot, Set.of());
            int width = lot.facing().getAxis() == net.minecraft.core.Direction.Axis.Z
                ? lot.rect().width() : lot.rect().depth();
            int depth = lot.rect().area() / width;
            assertTrue(width >= 4 && width <= 7);
            assertTrue(depth >= 4 && depth <= 8);
            assertTrue(lot.rect().area() >= 20 && lot.rect().area() <= 48);
            lot.rect().cells().forEach(cell -> {
                assertTrue(cells.contains(cell));
                assertTrue(used.add(cell));
            });
        }
    }

    @Test
    public void residentialFrontageSubdividesIntoParcels() {
        Set<Cell> cells = square(41);
        Set<Cell> external = new HashSet<>();
        for (int x = 0; x < 41; x++) {
            external.add(new Cell(x, -1));
        }
        DistrictPlan result = residential(cells, external);
        assertTrue(result.lots().size() >= 4);
        Set<Cell> streets = new HashSet<>(external);
        streets.addAll(result.streets());
        assertTrue(result.lots().stream().allMatch(lot -> streets.contains(lot.frontage())));
        assertEquals(result, residential(cells, external));
    }

    @Test
    public void deepResidentialDistrictGetsInternalStreets() {
        Set<Cell> cells = square(80);
        DistrictPlan result = residential(cells, Set.of());
        assertFalse(result.streets().isEmpty());
        assertTrue(result.lots().size() >= 6);
        assertTrue(result.lots().stream().allMatch(lot -> result.streets().contains(lot.frontage())));
        int depth = RESIDENTIAL.lotDepth().max() + RESIDENTIAL.streetWidth();
        assertTrue(cells.stream().allMatch(cell ->
            result.streets().stream().anyMatch(street -> cell.distance(street) <= depth)));
        assertEquals(result, residential(cells, Set.of()));
    }

    @Test
    public void fieldAndWoodlotSizesProduceSeveralParcels() {
        Parameters fields = new Parameters(new Range(5, 13), new Range(5, 13), 1, 169, 1, 24, 0, true);
        DistrictPlan result = DistrictPlanner.plan(square(41), DistrictPlan.EMPTY, fields, 1234,
            List.of("field"), rect -> true);
        assertTrue(result.lots().size() >= 6);
        assertTrue(result.lots().stream().allMatch(lot -> result.streets().contains(lot.frontage())));
    }

    private static DistrictPlan residential(Set<Cell> cells, Set<Cell> external) {
        return DistrictPlanner.plan(cells, DistrictPlan.EMPTY, RESIDENTIAL, 1234, List.of(), rect -> true, external);
    }

    @Test
    public void ordinaryGroundKeepsTheFloorDespitePaintedStepSides() {
        Set<SurfaceCell> top = new HashSet<>();
        Set<SurfaceCell> brush = new HashSet<>();
        for (int x = 0; x < 40; x++) {
            for (int z = 0; z < 40; z++) {
                BlockPos at = new BlockPos(x, z / 4, z);
                SurfaceCell floor = new SurfaceCell(at, Direction.UP);
                top.add(floor);
                brush.add(floor);
                if (z >= 20 && x % 4 == 0) {
                    brush.add(new SurfaceCell(at.below(2), Direction.WEST));
                }
            }
        }
        assertEquals(top, SurfaceAtlas.groundFloor(brush).orElseThrow());
    }

    @Test
    public void irregularResidentialIsNotAGrid() {
        Set<Cell> cells = square(96);
        DistrictPlan straight = residential(cells, Set.of());
        DistrictPlan organic = organic(cells, DistrictPlan.EMPTY, Set.of());
        assertFalse(bends(straight.streets()));
        assertTrue(bends(organic.streets()));
        assertTrue(frontEdges(organic) >= 3);
        assertOrganicLots(cells, organic, Set.of());
        assertEquals(organic, organic(cells, DistrictPlan.EMPTY, Set.of()));
    }

    private static boolean bends(Set<Cell> streets) {
        for (int width = ORGANIC.streetWidth() - 1; width <= ORGANIC.streetWidth(); width++) {
            if (bends(streets, width)) {
                return true;
            }
        }
        return false;
    }

    private static boolean bends(Set<Cell> streets, int width) {
        for (Cell cell : streets) {
            for (Direction along : List.of(Direction.EAST, Direction.SOUTH)) {
                Direction across = along == Direction.EAST ? Direction.SOUTH : Direction.EAST;
                if (band(streets, cell, across, width)
                        && (band(streets, cell.move(along).move(across), across, width)
                            || band(streets, cell.move(along).move(across.getOpposite()), across, width))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean band(Set<Cell> streets, Cell start, Direction across, int width) {
        if (streets.contains(start.move(across.getOpposite()))) {
            return false;
        }
        Cell cell = start;
        for (int i = 0; i < width; i++) {
            if (!streets.contains(cell)) {
                return false;
            }
            cell = cell.move(across);
        }
        return !streets.contains(cell);
    }

    private static long frontEdges(DistrictPlan plan) {
        long max = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            long count = plan.lots().stream().filter(lot -> lot.facing() == facing)
                .mapToInt(lot -> facing.getAxis() == Direction.Axis.Z ? lot.entry().z() : lot.entry().x())
                .distinct().count();
            max = Math.max(max, count);
        }
        return max;
    }

    @Test
    public void irregularResidentialKeepsIntactLots() {
        Set<Cell> cells = square(96);
        Set<Cell> external = new HashSet<>();
        for (int x = 0; x < 96; x++) {
            external.add(new Cell(x, -1));
        }
        DistrictPlan first = organic(cells, DistrictPlan.EMPTY, external);
        assertOrganicLots(cells, first, external);
        assertEquals(first, organic(cells, DistrictPlan.EMPTY, external));
        cells.removeIf(cell -> cell.x() < 8 && cell.z() < 8);
        DistrictPlan revised = organic(cells, first, external);
        assertOrganicLots(cells, revised, external);
        for (var lot : first.lots()) {
            if (lot.rect().cells().allMatch(cells::contains)
                    && (revised.streets().contains(lot.frontage()) || revised.connections().contains(lot.frontage())
                        || external.contains(lot.frontage()))) {
                assertTrue(revised.lots().contains(lot));
            }
        }
    }

    private static DistrictPlan organic(Set<Cell> cells, DistrictPlan previous, Set<Cell> external) {
        return DistrictPlanner.plan(cells, previous, ORGANIC, 1234, List.of(), rect -> true, external);
    }

    private static void assertOrganicLots(Set<Cell> cells, DistrictPlan plan, Set<Cell> external) {
        assertTrue(plan.lots().size() >= 6);
        Set<Cell> streets = new HashSet<>(plan.streets());
        streets.addAll(external);
        Set<Cell> used = new HashSet<>(streets);
        used.addAll(plan.connections());
        for (var lot : plan.lots()) {
            assertAccess(plan, lot, external);
            int width = lot.facing().getAxis() == Direction.Axis.Z ? lot.rect().width() : lot.rect().depth();
            int depth = lot.rect().area() / width;
            assertTrue(width >= ORGANIC.lotWidth().min() && width <= ORGANIC.lotWidth().max());
            assertTrue(depth >= ORGANIC.lotDepth().min() && depth <= ORGANIC.lotDepth().max());
            assertTrue(lot.rect().area() >= ORGANIC.lotAreaMin() && lot.rect().area() <= ORGANIC.lotAreaMax());
            lot.rect().cells().forEach(cell -> {
                assertTrue(cells.contains(cell));
                assertTrue(used.add(cell));
            });
        }
    }

    private static void assertAccess(DistrictPlan plan, DistrictPlan.Lot lot, Set<Cell> external) {
        Set<Cell> streets = new HashSet<>(plan.streets());
        streets.addAll(external);
        Cell access = lot.frontage();
        while (plan.connections().contains(access)) {
            access = access.move(lot.facing());
        }
        assertTrue("Lot must have a straight access lane to a street: " + lot, streets.contains(access));
    }

    @Test
    public void sameSeedProducesSamePlan() {
        assertEquals(plan(square(), DistrictPlan.EMPTY), plan(square(), DistrictPlan.EMPTY));
    }

    @Test
    public void erasingCornerPreservesOtherLots() {
        Set<Cell> cells = square();
        DistrictPlan first = plan(cells, DistrictPlan.EMPTY);
        cells.removeIf(cell -> cell.x() < 8 && cell.z() < 8);
        DistrictPlan revised = plan(cells, first);
        for (var lot : first.lots()) {
            if (lot.rect().cells().allMatch(cells::contains) && cells.contains(lot.frontage())) {
                assertTrue(revised.lots().contains(lot));
            }
        }
    }

    @Test
    public void separatePaintedIslandsBothGetFrontageAndConnect() {
        Set<Cell> cells = new HashSet<>();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                cells.add(new Cell(x, z));
                cells.add(new Cell(x + 30, z));
            }
        }
        DistrictPlan result = plan(cells, DistrictPlan.EMPTY);
        assertTrue(result.lots().stream().anyMatch(lot -> lot.rect().x() < 16));
        assertTrue(result.lots().stream().anyMatch(lot -> lot.rect().x() >= 30));
        Set<Cell> network = new HashSet<>(result.streets());
        network.addAll(result.connections());
        network.addAll(DistrictReach.connect(result.streets(), (from, to) -> cells.contains(to) ? 1 : -1));
        for (var lot : result.lots()) {
            assertAccess(result, lot, Set.of());
            assertTrue(!DistrictReach.path(lot.frontage(), network.stream().filter(cell -> (cell.x() < 16)
                == (lot.frontage().x() < 16)).min(Cell::compareTo).orElseThrow(),
                (from, to) -> network.contains(to) ? 1 : -1).isEmpty());
        }
    }

    @Test
    public void rightOfWayCutOnlyReplansAffectedLots() {
        Set<Cell> cells = square();
        DistrictPlan first = plan(cells, DistrictPlan.EMPTY);
        cells.removeIf(cell -> cell.x() == 11);
        DistrictPlan revised = plan(cells, first);
        for (var lot : first.lots()) {
            if (lot.rect().cells().allMatch(cells::contains) && cells.contains(lot.frontage())) {
                assertTrue(revised.lots().contains(lot));
            }
        }
    }
}
