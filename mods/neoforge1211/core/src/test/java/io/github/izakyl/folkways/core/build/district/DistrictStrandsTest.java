package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictStrands.Strand;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class DistrictStrandsTest {

    private static Set<Cell> rect(int x, int z, int width, int depth) {
        Set<Cell> cells = new HashSet<>();
        for (int a = x; a < x + width; a++) {
            for (int b = z; b < z + depth; b++) {
                cells.add(new Cell(a, b));
            }
        }
        return cells;
    }

    private static Set<Cell> owned(List<Strand> strands) {
        Set<Cell> all = new HashSet<>();
        for (Strand strand : strands) {
            for (Cell cell : strand.owned()) {
                assertTrue("each cell has one owner", all.add(cell));
            }
        }
        return all;
    }

    @Test
    public void straightStrokeIsOneLineEndToEnd() {
        Set<Cell> band = rect(0, 0, 40, 3);
        List<Strand> strands = DistrictStrands.of(band);
        assertEquals(1, strands.size());
        Strand strand = strands.getFirst();
        assertEquals(3, strand.width());
        assertEquals(2, strand.points().size());
        int low = Math.min(strand.points().get(0).x(), strand.points().get(1).x());
        int high = Math.max(strand.points().get(0).x(), strand.points().get(1).x());
        assertEquals(0, low);
        assertEquals(39, high);
        assertTrue(strand.points().stream().allMatch(cell -> cell.z() == 1));
        assertEquals(band, owned(strands));
    }

    @Test
    public void wideStrokeKeepsItsWidth() {
        List<Strand> strands = DistrictStrands.of(rect(0, 0, 5, 50));
        assertEquals(1, strands.size());
        assertEquals(5, strands.getFirst().width());
    }

    @Test
    public void bendIsOneLineWithACorner() {
        Set<Cell> band = rect(0, 0, 30, 3);
        band.addAll(rect(27, 0, 3, 30));
        List<Strand> strands = DistrictStrands.of(band);
        assertEquals(1, strands.size());
        assertEquals(3, strands.getFirst().points().size());
        assertEquals(band, owned(strands));
    }

    @Test
    public void sideRoadEndsAtTheRoadItJoins() {
        Set<Cell> band = rect(0, 0, 41, 3);
        band.addAll(rect(19, 3, 3, 20));
        List<Strand> strands = DistrictStrands.of(band);
        assertEquals(2, strands.size());
        assertTrue("the through road stays one straight line",
            strands.stream().anyMatch(strand -> strand.points().size() == 2 && strand.line().size() >= 40));
        assertEquals(band, owned(strands));
        assertTrue(strands.stream().allMatch(strand -> strand.width() == 3));
    }

    @Test
    public void diagonalStrokeIsOneStraightLine() {
        Set<Cell> band = Districts.polyline(List.of(new Cell(0, 0), new Cell(30, 30)), 3);
        List<Strand> strands = DistrictStrands.of(band);
        assertEquals(1, strands.size());
        assertEquals(2, strands.getFirst().points().size());
    }
}
