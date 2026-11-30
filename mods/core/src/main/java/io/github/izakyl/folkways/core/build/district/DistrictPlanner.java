package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Rect;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import net.minecraft.core.Direction;

public final class DistrictPlanner {

    private DistrictPlanner() {
    }

    public record Range(int min, int max) {

        public Range {
            if (min < 1 || max < min || max > 512) {
                throw new IllegalArgumentException("Invalid size range");
            }
        }
    }

    public record Parameters(Range lotWidth, Range lotDepth, int lotAreaMin, int lotAreaMax,
            int streetWidth, int streetSpacing, double irregularity, boolean forceStreetAccess) {

        public Parameters {
            if (lotAreaMin < 1 || lotAreaMax < lotAreaMin || streetWidth < 1 || streetSpacing <= streetWidth
                    || !Double.isFinite(irregularity) || irregularity < 0 || irregularity > 1 || !forceStreetAccess) {
                throw new IllegalArgumentException("Invalid lot parameters");
            }
        }
    }

    public static DistrictPlan plan(Set<Cell> cells, DistrictPlan previous, Parameters parameters, long seed,
            List<String> roles, Predicate<Rect> suitable) {
        return plan(cells, previous, parameters, seed, roles, suitable, Set.of());
    }

    public static DistrictPlan plan(Set<Cell> cells, DistrictPlan previous, Parameters parameters, long seed,
            List<String> roles, Predicate<Rect> suitable, Set<Cell> externalStreets) {
        return plan(cells, previous, parameters, seed, roles, suitable, externalStreets, Set.of());
    }

    /**
     * As above, keeping the pinned lots whatever has changed about them: a lot already built on or ordered keeps its
     * place, though a road now crosses its yard or the lots about it would be laid out otherwise.
     */
    public static DistrictPlan plan(Set<Cell> cells, DistrictPlan previous, Parameters parameters, long seed,
            List<String> roles, Predicate<Rect> suitable, Set<Cell> externalStreets, Set<Lot> pinned) {
        Set<Cell> free = new HashSet<>(cells);
        // Seed the layout in its own coordinates, not by where in the world it happens to be painted.
        int originX = cells.stream().mapToInt(Cell::x).min().orElse(0);
        int originZ = cells.stream().mapToInt(Cell::z).min().orElse(0);
        Set<Cell> streets = new TreeSet<>(previous.streets());
        streets.retainAll(cells);
        Set<Cell> connections = new TreeSet<>(previous.connections());
        connections.retainAll(cells);
        connections.removeAll(streets);
        List<Lot> lots = new ArrayList<>();
        for (Lot lot : previous.lots()) {
            if (pinned.contains(lot)) {
                lots.add(lot);
                lot.rect().cells().forEach(free::remove);
                lot.rect().cells().forEach(streets::remove);
                lot.rect().cells().forEach(connections::remove);
            }
        }
        // Keep intact parcels, including their seed and role, rather than reassigning the entire district.
        for (Lot lot : previous.lots()) {
            if (!pinned.contains(lot) && lot.rect().cells().allMatch(cells::contains)
                    && (streets.contains(lot.frontage()) || connections.contains(lot.frontage())
                        || externalStreets.contains(lot.frontage()))) {
                lots.add(lot);
                lot.rect().cells().forEach(free::remove);
            }
        }
        free.removeAll(streets);
        free.removeAll(connections);
        Set<Cell> frontage = new TreeSet<>(streets);
        frontage.addAll(connections);
        frontage.addAll(externalStreets);
        for (Set<Cell> component : components(free)) {
            if (parameters.irregularity == 0 || component.size() >= parameters.lotWidth.min * parameters.lotDepth.min) {
                split(component, streets, frontage, parameters, seed, originX, originZ, 0);
            }
        }
        // Bending street bands may miss a narrow neck. Join them before lots block the connecting ground.
        // Straight layouts already reserve their full frontage; do not cut a cross street through those lots.
        if (parameters.irregularity > 0) {
            Set<Cell> exits = new TreeSet<>(streets);
            exits.addAll(connections);
            externalStreets.stream().filter(road -> Direction.Plane.HORIZONTAL.stream()
                .anyMatch(side -> free.contains(road.move(side)) || streets.contains(road.move(side))))
                .forEach(exits::add);
            Set<Cell> links = DistrictReach.connect(exits, (from, to) ->
                free.contains(to) || streets.contains(to) || exits.contains(to) ? 1 : -1);
            streets.addAll(links);
        }
        free.removeAll(streets);
        frontage.addAll(streets);
        // Reserve genuinely broad parcels before ordinary lots can consume their frontage or depth.
        long broadQuota = parameters.lotWidth.max >= 20
            ? cells.size() / (30L * parameters.lotWidth.min * parameters.lotDepth.min) : 0;
        broadQuota -= lots.stream().filter(lot -> {
            boolean sideways = lot.facing().getAxis() == Direction.Axis.X;
            return (sideways ? lot.rect().depth() : lot.rect().width()) >= broadWidth(parameters)
                && (sideways ? lot.rect().width() : lot.rect().depth()) >= broadDepth(parameters);
        }).count();
        for (boolean broad : List.of(true, false)) {
            for (Cell road : frontage) {
                if (broad && broadQuota <= 0) {
                    break;
                }
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    if (broad && broadQuota <= 0) {
                        break;
                    }
                    Cell start = road.move(facing.getOpposite());
                    // A parcel may start on the verge at a bend rather than directly against the street.
                    for (int inset = 0; inset <= setback(parameters) && free.contains(start);
                            inset++, start = start.move(facing.getOpposite())) {
                        long localSeed = seed ^ ((long) (start.x() - originX) << 32) ^ (start.z() - originZ);
                        Random random = new Random(localSeed);
                        Rect best = parcel(start, facing, free, frontage, parameters, random, suitable, broad);
                        if (best != null) {
                            String role = roles.isEmpty() ? "" : roles.get(random.nextInt(roles.size()));
                            Lot lot = new Lot(best, facing, role, localSeed);
                            lots.add(lot);
                            best.cells().forEach(free::remove);
                            // At a bend, the verge can run past the middle of a rectangular lot's front.
                            // Reserve a narrow lane from its gate to the existing street, before another lot takes it.
                            Cell access = lot.frontage();
                            while (!frontage.contains(access)) {
                                connections.add(access);
                                free.remove(access);
                                access = access.move(facing);
                            }
                            if (broad) {
                                broadQuota--;
                            }
                            break;
                        }
                    }
                }
            }
        }
        return new DistrictPlan(streets, lots, connections, previous.crossings());
    }

    private static int setback(Parameters p) {
        return p.irregularity > 0 ? Math.max(1, (int) Math.round(p.irregularity * 6)) : 0;
    }

    private static int broadWidth(Parameters p) {
        return Math.max(p.lotWidth.min, p.lotWidth.max - 2);
    }

    private static int broadDepth(Parameters p) {
        return Math.max(p.lotDepth.min, Math.min(p.lotDepth.max, p.lotWidth.max + 2));
    }

    private static Rect parcel(Cell start, Direction facing, Set<Cell> free, Set<Cell> frontage,
            Parameters p, Random random, Predicate<Rect> suitable, boolean broad) {
        Direction along = facing.getAxis() == Direction.Axis.Z ? Direction.EAST : Direction.SOUTH;
        // An irregular district lets a parcel run on past a bend in its street, its far end set back behind a verge.
        int setback = setback(p);
        int span = 0;
        for (Cell cell = start; span < p.lotWidth.max + p.lotWidth.min
                && free.contains(cell) && fronts(cell, facing, free, frontage, setback);
                cell = cell.move(along)) {
            span++;
        }
        int min = broad ? broadWidth(p) : p.lotWidth.min;
        int max = Math.min(p.lotWidth.max, span);
        if (max < min) {
            return null;
        }
        // Choose a typical frontage, leaving room for another parcel where possible.
        int width = broad ? max : min + Math.min(random.nextInt(max - min + 1), random.nextInt(max - min + 1));
        if (!broad && span >= 2 * min) {
            width = Math.min(width, span - min);
        }
        for (int i = 0; i <= max - min; i++) {
            int w = i <= width - min ? width - i : min + i;
            int depth = availableDepth(start, along, facing.getOpposite(), w,
                Math.min(p.lotDepth.max, p.lotAreaMax / w), free);
            int shallowest = Math.max(broad ? broadDepth(p) : p.lotDepth.min, (p.lotAreaMin + w - 1) / w);
            // Irregular parcels take a seeded depth, so their back fences do not line up either.
            int first = !broad && setback > 0 && depth > shallowest
                ? shallowest + Math.min(random.nextInt(depth - shallowest + 1),
                    random.nextInt(depth - shallowest + 1)) : depth;
            for (int k = 0; k <= depth - shallowest; k++) {
                int d = k <= depth - first ? first + k : first - (k - (depth - first));
                if (d < shallowest || d > depth || w * d < p.lotAreaMin) {
                    continue;
                }
                Rect rect = rectangle(start, facing, w, d);
                if (suitable.test(rect)) {
                    return rect;
                }
            }
        }
        return null;
    }

    private static int availableDepth(Cell start, Direction along, Direction back, int width, int limit,
            Set<Cell> free) {
        Cell row = start;
        for (int d = 0; d < limit; d++, row = row.move(back)) {
            Cell cell = row;
            for (int w = 0; w < width; w++, cell = cell.move(along)) {
                if (!free.contains(cell)) {
                    return d;
                }
            }
        }
        return limit;
    }

    /**
     * How far an irregular street strays from its line at each step along it. Long main streets sweep from one side
     * of their line to the other; lanes have smaller bends with enough straight frontage for parcels.
     */
    private static int[] bends(int from, int to, int across, Parameters p, long seed, boolean main) {
        int[] result = new int[to - from + 1];
        boolean sweeping = main && result.length >= 4 * p.lotWidth.min;
        int amplitude = p.streetWidth >= 2
            ? Math.min((int) Math.round(p.irregularity * (sweeping ? 11 : 7)), across / 6) : 0;
        if (amplitude == 0) {
            return result;
        }
        Random random = new Random(seed);
        int current = sweeping ? (random.nextBoolean() ? amplitude : -amplitude)
            : random.nextInt(2 * amplitude + 1) - amplitude;
        int target = current;
        int run = sweeping ? p.lotWidth.min / 2 : p.lotWidth.min + random.nextInt(Math.max(1, p.lotWidth.min / 2));
        for (int at = 0; at < result.length; at++) {
            if (current == target && run-- <= 0) {
                // A long main street sweeps across its centre; smaller lanes drift between straight stretches
                // long enough to leave frontage for a house on either side.
                if (sweeping) {
                    target = -current;
                    run = p.lotWidth.min * 2;
                } else {
                    int sideways = Math.max(1, amplitude / 3) + random.nextInt(Math.max(1, amplitude / 2));
                    int direction = current == 0 ? (random.nextBoolean() ? 1 : -1) : -Integer.signum(current);
                    target = Math.max(-amplitude, Math.min(amplitude, current + direction * sideways));
                    run = p.lotWidth.min + random.nextInt(Math.max(1, p.lotWidth.min / 2));
                }
            }
            if (at % (sweeping ? 3 : 2) == 0) {
                current += Integer.signum(target - current);
            }
            result[at] = current;
        }
        return result;
    }

    private static boolean fronts(Cell cell, Direction facing, Set<Cell> free, Set<Cell> frontage, int setback) {
        Cell ahead = cell.move(facing);
        for (int distance = 0; distance <= setback; distance++, ahead = ahead.move(facing)) {
            if (frontage.contains(ahead)) {
                return true;
            }
            if (!free.contains(ahead)) {
                return false;
            }
        }
        return false;
    }

    private static Rect rectangle(Cell start, Direction facing, int width, int depth) {
        return switch (facing) {
            case NORTH -> new Rect(start.x(), start.z(), width, depth);
            case SOUTH -> new Rect(start.x(), start.z() - depth + 1, width, depth);
            case WEST -> new Rect(start.x(), start.z(), depth, width);
            case EAST -> new Rect(start.x() - depth + 1, start.z(), depth, width);
            default -> throw new IllegalArgumentException("Vertical facing");
        };
    }

    private static List<Set<Cell>> components(Set<Cell> cells) {
        Set<Cell> remaining = new TreeSet<>(cells);
        List<Set<Cell>> result = new ArrayList<>();
        while (!remaining.isEmpty()) {
            var pending = new ArrayDeque<Cell>();
            Set<Cell> component = new HashSet<>();
            pending.add(remaining.iterator().next());
            while (!pending.isEmpty()) {
                Cell cell = pending.remove();
                if (remaining.remove(cell)) {
                    component.add(cell);
                    for (Direction direction : Direction.Plane.HORIZONTAL) {
                        pending.add(cell.move(direction));
                    }
                }
            }
            result.add(component);
        }
        return result;
    }

    private static boolean withinDepth(Set<Cell> free, Set<Cell> frontage, int depth) {
        Set<Cell> reached = new HashSet<>();
        var pending = new ArrayDeque<Cell>();
        for (Cell cell : free) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (frontage.contains(cell.move(direction))) {
                    reached.add(cell);
                    pending.add(cell);
                    break;
                }
            }
        }
        for (int distance = 1; distance < depth && !pending.isEmpty(); distance++) {
            int count = pending.size();
            for (int i = 0; i < count; i++) {
                Cell cell = pending.remove();
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    Cell next = cell.move(direction);
                    if (free.contains(next) && reached.add(next)) {
                        pending.add(next);
                    }
                }
            }
        }
        return reached.size() == free.size();
    }

    private static void split(Set<Cell> free, Set<Cell> streets, Set<Cell> frontage, Parameters p, long seed,
            int originX, int originZ, int generation) {
        if (free.isEmpty() || free.size() < p.lotAreaMin) {
            return;
        }
        int minX = free.stream().mapToInt(Cell::x).min().orElseThrow();
        int maxX = free.stream().mapToInt(Cell::x).max().orElseThrow();
        int minZ = free.stream().mapToInt(Cell::z).min().orElseThrow();
        int maxZ = free.stream().mapToInt(Cell::z).max().orElseThrow();
        boolean alongX = maxX - minX >= maxZ - minZ;
        if (maxX - minX == maxZ - minZ) {
            long xFrontage = free.stream().filter(cell ->
                frontage.contains(cell.move(Direction.EAST)) || frontage.contains(cell.move(Direction.WEST))).count();
            long zFrontage = free.stream().filter(cell ->
                frontage.contains(cell.move(Direction.NORTH)) || frontage.contains(cell.move(Direction.SOUTH))).count();
            alongX = xFrontage >= zFrontage;
        }
        int min = alongX ? minX : minZ;
        int max = alongX ? maxX : maxZ;
        if (max - min < p.streetSpacing && (withinDepth(free, frontage, p.lotDepth.max + p.streetWidth)
                || max - min + 1 < 2 * p.lotDepth.min + p.streetWidth
                    && free.stream().anyMatch(cell -> Direction.Plane.HORIZONTAL.stream()
                        .anyMatch(direction -> frontage.contains(cell.move(direction)))))) {
            // A further central street would leave neither side with the depth an ordinary lot needs.
            return;
        }
        int jitter = (int) ((max - min) * p.irregularity / (generation == 0 ? 12 : 8));
        int middle = min + (max - min) / 2;
        if (jitter > 0) {
            long localSeed = seed ^ (minX - originX) ^ ((long) (minZ - originZ) << 32);
            middle += new Random(localSeed).nextInt(2 * jitter + 1) - jitter;
        }
        int width = p.irregularity > 0 && generation > 0 && p.streetWidth > 2 ? p.streetWidth - 1 : p.streetWidth;
        int cut = middle - width / 2;
        int slack = max - min + 1 - 2 * p.lotDepth.min - width;
        if (slack >= 0) {
            cut = Math.max(min + p.lotDepth.min, Math.min(cut, max + 1 - p.lotDepth.min - width));
        }
        int[] bends = bends(alongX ? minZ : minX, alongX ? maxZ : maxX, max - min, p,
            seed ^ ((long) (minX - originX) << 32) ^ (minZ - originZ)
                ^ ((long) (maxX - originX) << 16) ^ ((long) (maxZ - originZ) << 48), generation == 0);
        // Near the minimum width for two rows, a jog would consume the only usable frontage.
        if (slack >= 0) {
            for (int i = 0; i < bends.length; i++) {
                bends[i] = Math.max(min + p.lotDepth.min - cut,
                    Math.min(bends[i], max + 1 - p.lotDepth.min - width - cut));
            }
        }
        int lowest = alongX ? minZ : minX;
        Set<Cell> first = new HashSet<>();
        Set<Cell> second = new HashSet<>();
        for (Cell cell : free) {
            int coordinate = (alongX ? cell.x() : cell.z()) - bends[(alongX ? cell.z() : cell.x()) - lowest];
            if (coordinate < cut) {
                first.add(cell);
            } else if (coordinate >= cut + width) {
                second.add(cell);
            } else {
                streets.add(cell);
                frontage.add(cell);
            }
        }
        if (first.size() < free.size()) {
            for (Set<Cell> component : components(first)) {
                split(component, streets, frontage, p, seed, originX, originZ, generation + 1);
            }
        }
        if (second.size() < free.size()) {
            for (Set<Cell> component : components(second)) {
                split(component, streets, frontage, p, seed, originX, originZ, generation + 1);
            }
        }
    }
}
