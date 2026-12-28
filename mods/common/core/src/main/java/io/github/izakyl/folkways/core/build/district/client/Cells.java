package io.github.izakyl.folkways.core.build.district.client;

import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;

/** Ground cells (x, z) packed in a long, as the district tool keeps and sends them. */
final class Cells {

    private Cells() {
    }

    static long of(int x, int z) {
        return (long) x << 32 | (z & 0xFFFFFFFFL);
    }

    static int x(long cell) {
        return (int) (cell >> 32);
    }

    static int z(long cell) {
        return (int) cell;
    }

    /** The square a brush of that size lays around a cell, as the server lays a line of that width. */
    static void brush(Set<Long> into, int x, int z, int size) {
        for (int dx = -size / 2; dx < size - size / 2; dx++) {
            for (int dz = -size / 2; dz < size - size / 2; dz++) {
                into.add(of(x + dx, z + dz));
            }
        }
    }

    /** The cells from one to the other, stepping a cell at a time without cutting corners. */
    static List<Long> between(long from, long to) {
        List<Long> walked = new ArrayList<>();
        int x0 = x(from);
        int z0 = z(from);
        int x1 = x(to);
        int z1 = z(to);
        int span = Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0));
        int px = x0;
        int pz = z0;
        for (int step = 0; step <= span; step++) {
            int x = span == 0 ? x0 : x0 + (int) Math.round((x1 - x0) * (double) step / span);
            int z = span == 0 ? z0 : z0 + (int) Math.round((z1 - z0) * (double) step / span);
            if (x != px && z != pz) {
                walked.add(of(x, pz));
            }
            walked.add(of(x, z));
            px = x;
            pz = z;
        }
        return walked;
    }

    /** A line through the points, widened as a right of way is. */
    static Set<Long> line(List<Long> points, int width) {
        Set<Long> laid = new LinkedHashSet<>();
        for (int at = 0; at < points.size(); at++) {
            long from = points.get(Math.max(0, at - 1));
            for (long cell : between(from, points.get(at))) {
                brush(laid, x(cell), z(cell), width);
            }
        }
        return laid;
    }

    static void surfaceBrush(Set<SurfaceCell> into, SurfaceCell cell, int size) {
        var level = Minecraft.getInstance().level;
        if (level != null) {
            into.addAll(cell.roundBrush(level, size));
        }
    }

    static List<SurfaceCell> surfaceBetween(SurfaceCell from, SurfaceCell to) {
        var level = Minecraft.getInstance().level;
        if (level == null) {
            return List.of(to);
        }
        // Searched toward the far end first: a stretch a long way across would run out of cells to look at going
        // round evenly in every direction, and leave only its two ends.
        var parent = new HashMap<SurfaceCell, SurfaceCell>();
        var walked = new HashMap<SurfaceCell, Integer>();
        var queue = new java.util.PriorityQueue<SurfaceCell>(java.util.Comparator.comparingInt(
            (SurfaceCell cell) -> walked.get(cell) + Math.abs(cell.x() - to.x()) + Math.abs(cell.z() - to.z())
                + Math.abs(cell.block().getY() - to.block().getY())));
        parent.put(from, null);
        walked.put(from, 0);
        queue.add(from);
        while (!queue.isEmpty() && parent.size() < 10000) {
            SurfaceCell at = queue.remove();
            if (at.equals(to)) {
                List<SurfaceCell> result = new ArrayList<>();
                for (SurfaceCell cell = at; cell != null; cell = parent.get(cell)) {
                    result.add(cell);
                }
                return result;
            }
            for (SurfaceCell next : at.neighbors(level)) {
                if (!parent.containsKey(next)) {
                    parent.put(next, at);
                    walked.put(next, walked.get(at) + 1);
                    queue.add(next);
                }
            }
        }
        return List.of(to);
    }

    static Set<SurfaceCell> surfaceLine(List<SurfaceCell> points, int width) {
        Set<SurfaceCell> result = new LinkedHashSet<>();
        for (int i = 0; i < points.size(); i++) {
            for (SurfaceCell cell : surfaceBetween(points.get(Math.max(0, i - 1)), points.get(i))) {
                var level = Minecraft.getInstance().level;
                if (level != null) {
                    result.addAll(cell.brush(level, width / 2));
                }
            }
        }
        // A line across a completed floor lot is a band across its footprint, not a climb up its walls.
        Set<Long> band = line(points.stream().map(point -> of(point.x(), point.z())).toList(), width);
        var lots = ClientDistricts.near().stream().flatMap(plan -> plan.lots().stream())
            .filter(lot -> lot.state().equals("built") && lot.normal() == Direction.UP)
            .filter(lot -> band.stream().anyMatch(cell -> lot.contains(x(cell), z(cell))))
            .toList();
        if (!lots.isEmpty()) {
            result.removeIf(cell -> lots.stream().anyMatch(lot -> lot.contains(cell.x(), cell.z())));
            for (var lot : lots) {
                lot.anchors().stream().filter(SurfaceCell::floor)
                    .filter(cell -> band.contains(of(cell.x(), cell.z()))).forEach(result::add);
            }
        }
        return result;
    }

    static String surfaceWritten(Collection<SurfaceCell> cells) {
        return cells.stream().map(cell -> cell.x() + "," + cell.block().getY() + "," + cell.z()
            + "," + cell.face().get3DDataValue()).collect(Collectors.joining(";"));
    }

    static String written(Collection<Long> cells) {
        return cells.stream().map(cell -> x(cell) + "," + z(cell)).collect(Collectors.joining(";"));
    }
}
