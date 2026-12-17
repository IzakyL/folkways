package io.github.izakyl.folkways.core.build.district;

import com.google.common.collect.Lists;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The centre lines of a painted band of cells: what a pattern drawn along a path follows, how wide the band is
 * along each line, and which painted cells each line answers for. A stroke gives one line; where strokes meet or
 * branch, the band is split at the junction into lines that end there.
 */
public final class DistrictStrands {

    // Ring order about a cell: north, north-east, east, south-east, south, south-west, west, north-west.
    private static final int[] RING_X = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int[] RING_Z = {-1, -1, 0, 1, 1, 1, 0, -1};

    private DistrictStrands() {
    }

    /** One centre line: its cells in order, its corner points, the band's width along it and the cells it owns. */
    public record Strand(List<Cell> line, List<Cell> points, int width, Set<Cell> owned) {

        public Strand {
            line = List.copyOf(line);
            points = List.copyOf(points);
            owned = Set.copyOf(owned);
        }
    }

    public static List<Strand> of(Set<Cell> band) {
        if (band.isEmpty()) {
            return List.of();
        }
        Set<Cell> skeleton = thin(band);
        List<List<Cell>> chains = chains(skeleton);
        // A short spur off a junction is where thinning met a corner or the end of a wide stroke, not a branch.
        for (int round = 0; round < 3; round++) {
            Map<Cell, Integer> degree = degrees(skeleton);
            boolean pruned = false;
            for (List<Cell> chain : chains) {
                Cell first = chain.getFirst();
                Cell last = chain.get(chain.size() - 1);
                boolean firstEnd = degree.get(first) == 1;
                boolean lastEnd = degree.get(last) == 1;
                if (firstEnd == lastEnd) {
                    continue;
                }
                Cell joint = firstEnd ? last : first;
                int limit = Math.max(3, 2 * depth(band, joint) + 1);
                if (chain.size() <= limit) {
                    chain.stream().filter(cell -> !cell.equals(joint)).forEach(skeleton::remove);
                    pruned = true;
                }
            }
            if (!pruned) {
                break;
            }
            chains = chains(skeleton);
        }
        Map<Cell, Integer> degree = degrees(skeleton);
        chains = through(chains, degree);
        List<List<Cell>> lines = new ArrayList<>();
        for (List<Cell> chain : chains) {
            List<Cell> line = new ArrayList<>(chain);
            if (degree.getOrDefault(line.getFirst(), 0) <= 1) {
                line = Lists.reverse(extend(band, Lists.reverse(line)));
            }
            if (degree.getOrDefault(line.get(line.size() - 1), 0) <= 1) {
                line = extend(band, line);
            }
            // A closed ring has no end to start from; it is drawn as two halves.
            if (line.size() > 3 && line.getFirst().equals(line.get(line.size() - 1))) {
                int middle = line.size() / 2;
                lines.add(new ArrayList<>(line.subList(0, middle + 1)));
                lines.add(new ArrayList<>(line.subList(middle, line.size())));
            } else {
                lines.add(line);
            }
        }
        lines.sort(Comparator.comparing((List<Cell> line) -> line.getFirst()).thenComparingInt(List::size));
        Map<Cell, Integer> owners = owners(band, lines);
        List<Strand> result = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            List<Cell> line = lines.get(i);
            int index = i;
            Set<Cell> owned = new HashSet<>();
            owners.forEach((cell, owner) -> {
                if (owner == index) {
                    owned.add(cell);
                }
            });
            result.add(new Strand(line, simplify(line, 1.0), width(band, line), owned));
        }
        return List.copyOf(result);
    }

    /** Zhang-Suen thinning, then the corners of each staircase are dropped so every line is one cell thick. */
    static Set<Cell> thin(Set<Cell> band) {
        Set<Cell> on = new TreeSet<>(band);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int step = 0; step < 2; step++) {
                List<Cell> removed = new ArrayList<>();
                for (Cell cell : on) {
                    boolean[] ring = ring(on, cell);
                    int count = count(ring);
                    if (count < 2 || count > 6 || transitions(ring) != 1) {
                        continue;
                    }
                    boolean n = ring[0];
                    boolean e = ring[2];
                    boolean s = ring[4];
                    boolean w = ring[6];
                    boolean drop = step == 0 ? !(n && e && s) && !(e && s && w) : !(n && e && w) && !(n && s && w);
                    if (drop) {
                        removed.add(cell);
                    }
                }
                if (!removed.isEmpty()) {
                    removed.forEach(on::remove);
                    changed = true;
                }
            }
        }
        // A cell whose neighbours still touch one another without it only thickens the line.
        changed = true;
        while (changed) {
            changed = false;
            for (Cell cell : List.copyOf(on)) {
                List<Cell> around = neighbours(on, cell);
                if (around.size() >= 2 && around.size() <= 3 && connected(around)) {
                    on.remove(cell);
                    changed = true;
                }
            }
        }
        return on;
    }

    private static boolean connected(List<Cell> cells) {
        Set<Cell> seen = new HashSet<>();
        var queue = new ArrayDeque<Cell>();
        queue.add(cells.getFirst());
        seen.add(cells.getFirst());
        while (!queue.isEmpty()) {
            Cell at = queue.remove();
            for (Cell other : cells) {
                if (Math.abs(other.x() - at.x()) <= 1 && Math.abs(other.z() - at.z()) <= 1 && seen.add(other)) {
                    queue.add(other);
                }
            }
        }
        return seen.size() == cells.size();
    }

    private static boolean[] ring(Set<Cell> on, Cell cell) {
        boolean[] ring = new boolean[8];
        for (int i = 0; i < 8; i++) {
            ring[i] = on.contains(new Cell(cell.x() + RING_X[i], cell.z() + RING_Z[i]));
        }
        return ring;
    }

    private static int count(boolean[] ring) {
        int count = 0;
        for (boolean on : ring) {
            count += on ? 1 : 0;
        }
        return count;
    }

    private static int transitions(boolean[] ring) {
        int count = 0;
        for (int i = 0; i < 8; i++) {
            if (!ring[i] && ring[(i + 1) % 8]) {
                count++;
            }
        }
        return count;
    }

    private static List<Cell> neighbours(Set<Cell> on, Cell cell) {
        List<Cell> result = new ArrayList<>(8);
        for (int i = 0; i < 8; i++) {
            Cell next = new Cell(cell.x() + RING_X[i], cell.z() + RING_Z[i]);
            if (on.contains(next)) {
                result.add(next);
            }
        }
        return result;
    }

    private static Map<Cell, Integer> degrees(Set<Cell> skeleton) {
        Map<Cell, Integer> degree = new HashMap<>();
        skeleton.forEach(cell -> degree.put(cell, neighbours(skeleton, cell).size()));
        return degree;
    }

    /** The skeleton as chains from one end or junction to the next. */
    private static List<List<Cell>> chains(Set<Cell> skeleton) {
        Map<Cell, Integer> degree = degrees(skeleton);
        List<List<Cell>> result = new ArrayList<>();
        Set<List<Cell>> walked = new HashSet<>();
        Set<Cell> visited = new HashSet<>();
        List<Cell> nodes = skeleton.stream().filter(cell -> degree.get(cell) != 2).sorted().toList();
        for (Cell node : nodes) {
            visited.add(node);
            if (degree.get(node) == 0) {
                result.add(List.of(node, node));
                continue;
            }
            for (Cell next : neighbours(skeleton, node)) {
                if (walked.contains(List.of(node, next))) {
                    continue;
                }
                List<Cell> chain = walk(skeleton, degree, node, next, visited);
                walked.add(List.of(node, next));
                walked.add(List.of(chain.get(chain.size() - 1), chain.get(chain.size() - 2)));
                result.add(chain);
            }
        }
        // What is left is a ring with no end or junction on it.
        for (Cell cell : new TreeSet<>(skeleton)) {
            if (visited.contains(cell)) {
                continue;
            }
            visited.add(cell);
            List<Cell> around = neighbours(skeleton, cell);
            List<Cell> chain = walk(skeleton, degree, cell, around.getFirst(), visited);
            chain.add(cell);
            result.add(chain);
        }
        return result;
    }

    private static List<Cell> walk(Set<Cell> skeleton, Map<Cell, Integer> degree, Cell from, Cell next,
            Set<Cell> visited) {
        List<Cell> chain = new ArrayList<>(List.of(from, next));
        Cell previous = from;
        Cell at = next;
        while (degree.get(at) == 2 && visited.add(at)) {
            Cell before = previous;
            Cell onward = neighbours(skeleton, at).stream().filter(cell -> !cell.equals(before)
                && (!visited.contains(cell) || degree.get(cell) != 2)).findFirst().orElse(null);
            if (onward == null) {
                break;
            }
            previous = at;
            at = onward;
            chain.add(at);
        }
        return chain;
    }

    /**
     * At a junction the two chains that run on most nearly straight are one line through it, so a side road ends
     * at the road it joins rather than cutting that road in two.
     */
    private static List<List<Cell>> through(List<List<Cell>> chains, Map<Cell, Integer> degree) {
        List<List<Cell>> result = new ArrayList<>(chains.stream().map(chain -> (List<Cell>) new ArrayList<>(chain))
            .toList());
        boolean joined = true;
        while (joined) {
            joined = false;
            search:
            for (int i = 0; i < result.size(); i++) {
                for (int j = i + 1; j < result.size(); j++) {
                    List<Cell> one = result.get(i);
                    List<Cell> other = result.get(j);
                    if (one.getFirst().equals(one.get(one.size() - 1)) || other.getFirst().equals(other.get(other.size() - 1))) {
                        continue;
                    }
                    for (int flip = 0; flip < 4; flip++) {
                        List<Cell> a = flip % 2 == 0 ? one : Lists.reverse(one);
                        List<Cell> b = flip / 2 == 0 ? other : Lists.reverse(other);
                        Cell joint = a.get(a.size() - 1);
                        if (!joint.equals(b.getFirst()) || degree.getOrDefault(joint, 0) < 3
                                || !straightest(result, a, b, joint)) {
                            continue;
                        }
                        List<Cell> line = new ArrayList<>(a);
                        line.addAll(b.subList(1, b.size()));
                        result.remove(j);
                        result.set(i, line);
                        joined = true;
                        break search;
                    }
                }
            }
        }
        return result;
    }

    private static boolean straightest(List<List<Cell>> chains, List<Cell> into, List<Cell> out, Cell joint) {
        double bend = bend(into, out);
        if (bend > 0.5) {
            return false;
        }
        // No other pair of chains at this junction runs straighter.
        List<List<Cell>> leaving = new ArrayList<>();
        for (List<Cell> chain : chains) {
            if (chain.getFirst().equals(joint)) {
                leaving.add(chain);
            } else if (chain.get(chain.size() - 1).equals(joint)) {
                leaving.add(Lists.reverse(chain));
            }
        }
        for (int i = 0; i < leaving.size(); i++) {
            for (int j = i + 1; j < leaving.size(); j++) {
                if (bend(Lists.reverse(leaving.get(i)), leaving.get(j)) < bend - 1e-9) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 1 minus the cosine of the turn from the end of one chain into the start of the next. */
    private static double bend(List<Cell> into, List<Cell> out) {
        Cell joint = into.get(into.size() - 1);
        Cell before = into.get(Math.max(0, into.size() - 6));
        Cell after = out.get(Math.min(out.size() - 1, 5));
        double ax = joint.x() - before.x();
        double az = joint.z() - before.z();
        double bx = after.x() - joint.x();
        double bz = after.z() - joint.z();
        double la = Math.hypot(ax, az);
        double lb = Math.hypot(bx, bz);
        if (la == 0 || lb == 0) {
            return 2;
        }
        return 1 - (ax * bx + az * bz) / (la * lb);
    }

    /** Thinning stops short of a stroke's end by half its width; carry the line on to the painted edge. */
    private static List<Cell> extend(Set<Cell> band, List<Cell> line) {
        List<Cell> result = new ArrayList<>(line);
        Cell end = line.get(line.size() - 1);
        Cell back = line.get(Math.max(0, line.size() - 4));
        double dx = end.x() - back.x();
        double dz = end.z() - back.z();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length == 0) {
            return result;
        }
        dx /= length;
        dz /= length;
        Set<Cell> taken = new HashSet<>(line);
        for (int step = 1; step < 64; step++) {
            Cell next = new Cell((int) Math.round(end.x() + dx * step), (int) Math.round(end.z() + dz * step));
            if (!band.contains(next)) {
                break;
            }
            if (taken.add(next)) {
                result.add(next);
            }
        }
        return result;
    }

    /** How wide the band runs across a cell of a line: the painted run through it, square to the line. */
    private static int width(Set<Cell> band, List<Cell> line) {
        List<Integer> widths = new ArrayList<>();
        for (int i = 0; i < line.size(); i++) {
            Cell before = line.get(Math.max(0, i - 2));
            Cell after = line.get(Math.min(line.size() - 1, i + 2));
            int dx = Math.abs(after.x() - before.x());
            int dz = Math.abs(after.z() - before.z());
            Cell cell = line.get(i);
            int across = dx > 2 * dz ? run(band, cell, 0, 1) : dz > 2 * dx ? run(band, cell, 1, 0)
                : Math.min(run(band, cell, 0, 1), run(band, cell, 1, 0));
            widths.add(across);
        }
        widths.sort(Integer::compareTo);
        return Math.max(1, widths.get(widths.size() / 2));
    }

    /** How many rings of painted cells surround a cell before the first unpainted one. */
    private static int depth(Set<Cell> band, Cell cell) {
        for (int ring = 1; ring < 64; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if ((Math.abs(dx) == ring || Math.abs(dz) == ring)
                            && !band.contains(new Cell(cell.x() + dx, cell.z() + dz))) {
                        return ring;
                    }
                }
            }
        }
        return 64;
    }

    private static int run(Set<Cell> band, Cell cell, int dx, int dz) {
        if (!band.contains(cell)) {
            return 0;
        }
        int count = 1;
        for (int sign : new int[]{-1, 1}) {
            for (int step = 1; step < 64 && band.contains(new Cell(cell.x() + sign * dx * step,
                    cell.z() + sign * dz * step)); step++) {
                count++;
            }
        }
        return count;
    }

    /** Each painted cell belongs to the line nearest it through the band. */
    private static Map<Cell, Integer> owners(Set<Cell> band, List<List<Cell>> lines) {
        Map<Cell, Integer> owners = new HashMap<>();
        var queue = new ArrayDeque<Cell>();
        for (int i = 0; i < lines.size(); i++) {
            for (Cell cell : lines.get(i)) {
                if (band.contains(cell) && owners.putIfAbsent(cell, i) == null) {
                    queue.add(cell);
                }
            }
        }
        while (!queue.isEmpty()) {
            Cell at = queue.remove();
            for (int i = 0; i < 8; i += 2) {
                Cell next = new Cell(at.x() + RING_X[i], at.z() + RING_Z[i]);
                if (band.contains(next) && owners.putIfAbsent(next, owners.get(at)) == null) {
                    queue.add(next);
                }
            }
        }
        // A painted island no line reaches keeps to the nearest line all the same.
        for (Cell cell : band) {
            if (!owners.containsKey(cell)) {
                int best = 0;
                int nearest = Integer.MAX_VALUE;
                for (int i = 0; i < lines.size(); i++) {
                    for (Cell on : lines.get(i)) {
                        if (on.distance(cell) < nearest) {
                            nearest = on.distance(cell);
                            best = i;
                        }
                    }
                }
                owners.put(cell, best);
            }
        }
        return owners;
    }

    /** Douglas-Peucker: the fewest corners that keep the line within tolerance of every cell on it. */
    public static List<Cell> simplify(List<Cell> line, double tolerance) {
        if (line.size() <= 2) {
            return List.copyOf(line);
        }
        boolean[] keep = new boolean[line.size()];
        keep[0] = true;
        keep[line.size() - 1] = true;
        var stack = new ArrayDeque<int[]>();
        stack.push(new int[]{0, line.size() - 1});
        while (!stack.isEmpty()) {
            int[] span = stack.pop();
            Cell a = line.get(span[0]);
            Cell b = line.get(span[1]);
            double worst = -1;
            int at = -1;
            for (int i = span[0] + 1; i < span[1]; i++) {
                double off = offset(a, b, line.get(i));
                if (off > worst) {
                    worst = off;
                    at = i;
                }
            }
            if (at >= 0 && worst > tolerance) {
                keep[at] = true;
                stack.push(new int[]{span[0], at});
                stack.push(new int[]{at, span[1]});
            }
        }
        List<Cell> result = new ArrayList<>();
        for (int i = 0; i < line.size(); i++) {
            if (keep[i]) {
                result.add(line.get(i));
            }
        }
        return result;
    }

    private static double offset(Cell a, Cell b, Cell p) {
        double dx = b.x() - a.x();
        double dz = b.z() - a.z();
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length == 0) {
            return Math.hypot(p.x() - a.x(), p.z() - a.z());
        }
        return Math.abs(dx * (a.z() - p.z()) - dz * (a.x() - p.x())) / length;
    }
}
