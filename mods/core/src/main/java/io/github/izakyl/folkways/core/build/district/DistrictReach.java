package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import java.util.Objects;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntBiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

public final class DistrictReach {

    private DistrictReach() {
    }

    private record Step(Cell cell, int cost, int estimate) {
    }

    /** A bounded A* search; an impassable cell has a negative cost. */
    public static List<Cell> path(Cell from, Cell to, ToIntBiFunction<Cell, Cell> cost) {
        return path(Set.of(from), Set.of(to), cost);
    }

    static List<Cell> path(Set<Cell> from, Set<Cell> goals, ToIntBiFunction<Cell, Cell> cost) {
        int minX = goals.stream().mapToInt(Cell::x).min().orElseThrow();
        int maxX = goals.stream().mapToInt(Cell::x).max().orElseThrow();
        int minZ = goals.stream().mapToInt(Cell::z).min().orElseThrow();
        int maxZ = goals.stream().mapToInt(Cell::z).max().orElseThrow();
        java.util.function.ToIntFunction<Cell> heuristic = cell ->
            Math.max(0, Math.max(minX - cell.x(), cell.x() - maxX))
                + Math.max(0, Math.max(minZ - cell.z(), cell.z() - maxZ));
        var open = new PriorityQueue<>(Comparator.comparingInt(Step::estimate).thenComparing(Step::cell));
        Map<Cell, Cell> parent = new HashMap<>();
        Map<Cell, Integer> distance = new HashMap<>();
        for (Cell source : from) {
            open.add(new Step(source, 0, heuristic.applyAsInt(source)));
            distance.put(source, 0);
        }
        while (!open.isEmpty() && distance.size() < 100_000) {
            Step step = open.remove();
            if (step.cost() != distance.get(step.cell())) {
                continue;
            }
            if (goals.contains(step.cell())) {
                List<Cell> result = new ArrayList<>();
                for (Cell at = step.cell(); at != null; at = parent.get(at)) {
                    result.add(at);
                }
                return result.reversed();
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Cell next = step.cell().move(direction);
                int extra = cost.applyAsInt(step.cell(), next);
                if (extra < 0) {
                    continue;
                }
                int total = step.cost() + extra;
                if (total < distance.getOrDefault(next, Integer.MAX_VALUE)) {
                    distance.put(next, total);
                    parent.put(next, step.cell());
                    open.add(new Step(next, total, total + heuristic.applyAsInt(next)));
                }
            }
        }
        return List.of();
    }

    /** Connect street components inside the painted area, leaving separate regions independent. */
    public static Set<Cell> connect(Set<Cell> streets, ToIntBiFunction<Cell, Cell> cost) {
        return connect(streets, Set.of(), cost);
    }

    public static Set<Cell> connect(Set<Cell> streets, Set<Cell> existing,
            ToIntBiFunction<Cell, Cell> cost) {
        Set<Cell> available = new HashSet<>(streets);
        available.addAll(existing);
        Set<Cell> roads = new HashSet<>();
        Set<Cell> remaining = new HashSet<>(streets);
        while (!remaining.isEmpty()) {
            Set<Cell> network = new HashSet<>();
            flood(remaining.stream().min(Cell::compareTo).orElseThrow(), available, network);
            remaining.removeAll(network);
            while (!remaining.isEmpty()) {
                List<Cell> path = path(network, remaining, cost);
                if (path.isEmpty()) {
                    break;
                }
                roads.addAll(path);
                for (Cell cell : path) {
                    flood(cell, available, network);
                }
                remaining.removeAll(network);
            }
        }
        roads.removeAll(streets);
        roads.removeAll(existing);
        return Set.copyOf(roads);
    }

    public static SurfaceRoads connect(ServerLevel level, SurfaceAtlas atlas, Set<Cell> floorRoads,
            Set<SurfaceCell> surfaces, List<Lot> lots) {
        return SurfaceRoads.plan(level, atlas, floorRoads, surfaces, lots);
    }

    /** The 4-connected pieces of a set of cells. */
    static List<Set<Cell>> components(Set<Cell> cells) {
        List<Set<Cell>> result = new ArrayList<>();
        Set<Cell> left = new java.util.TreeSet<>(cells);
        while (!left.isEmpty()) {
            Set<Cell> piece = new HashSet<>();
            flood(left.iterator().next(), cells, piece);
            left.removeAll(piece);
            result.add(piece);
        }
        return result;
    }

    private static void flood(Cell start, Set<Cell> available, Set<Cell> network) {
        var queue = new ArrayDeque<Cell>();
        if (network.add(start)) {
            queue.add(start);
        }
        while (!queue.isEmpty()) {
            Cell cell = queue.remove();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Cell next = cell.move(direction);
                if (available.contains(next) && network.add(next)) {
                    queue.add(next);
                }
            }
        }
    }

    private record Height(Cell cell, int y) {
    }

    /** Keep the natural terrain where possible, and limit a road's grade to a one-block walking step.
     * Existing road sections and crossings are fixed; the painted ground remains the datum for newly filed work.
     */
    public static Map<Cell, BlockPos> grade(ServerLevel level, Colony colony, District district, Set<Cell> roads) {
        Map<Cell, BlockPos> ground = new HashMap<>();
        Map<Cell, Integer> heights = new HashMap<>();
        Map<Cell, BlockPos> filed = new HashMap<>();
        district.filed().values().stream().flatMap(filing -> filing.street().stream()).forEach(at ->
            filed.put(new Cell(at.getX(), at.getZ()), at));
        Set<Cell> fixed = new HashSet<>(filed.keySet());
        fixed.addAll(district.plan().crossings().keySet());
        for (Cell cell : roads) {
            BlockPos at = filed.getOrDefault(cell, district.stance(level, cell));
            ground.put(cell, at);
            heights.put(cell, at.getY());
        }

        // An adjoining road belongs to another district: meet its height rather than grading it again.
        for (District other : Districts.all(colony)) {
            if (other.id().equals(district.id()) || !other.dimension().equals(district.dimension())
                    || DistrictKinds.find(other.kind()).map(kind -> !kind.network()).orElse(true)) {
                continue;
            }
            Map<Cell, BlockPos> otherFiled = new HashMap<>();
            other.filed().values().stream().flatMap(filing -> filing.street().stream()).forEach(at ->
                otherFiled.put(new Cell(at.getX(), at.getZ()), at));
            for (Cell cell : other.plan().roads()) {
                if (roads.contains(cell) || !level.hasChunkAt(cell.x(), cell.z())
                        || Direction.Plane.HORIZONTAL.stream().noneMatch(side -> roads.contains(cell.move(side)))) {
                    continue;
                }
                BlockPos at = otherFiled.getOrDefault(cell, other.stance(level, cell));
                boolean adjacent = Direction.Plane.HORIZONTAL.stream().map(cell::move).anyMatch(next ->
                    roads.contains(next) && Math.abs(ground.get(next).getY() - at.getY()) <= SiteGround.MAX_FOUNDATION);
                if (adjacent) {
                    ground.putIfAbsent(cell, at);
                    heights.putIfAbsent(cell, at.getY());
                    fixed.add(cell);
                }
            }
        }

        // Cut the high side where a fixed, lower street must be met. Then raise the low side of the remaining
        // terrain steps. Both sweeps propagate through the whole network, including turns and junctions.
        propagate(ground, heights, fixed, false);
        propagate(ground, heights, fixed, true);
        Map<Cell, BlockPos> result = new HashMap<>();
        for (Cell cell : roads) {
            result.put(cell, ground.get(cell).atY(heights.get(cell)));
        }
        return Map.copyOf(result);
    }

    static Map<Cell, Integer> raisedHeights(Map<Cell, BlockPos> ground) {
        Map<Cell, Integer> heights = new HashMap<>();
        ground.forEach((cell, at) -> heights.put(cell, at.getY()));
        propagate(ground, heights, Set.of(), true);
        return heights;
    }

    private static void propagate(Map<Cell, BlockPos> ground, Map<Cell, Integer> heights, Set<Cell> fixed,
            boolean raise) {
        Comparator<Height> order = Comparator.comparingInt(Height::y);
        var open = new PriorityQueue<Height>((raise ? order.reversed() : order).thenComparing(Height::cell));
        heights.forEach((cell, y) -> {
            if (raise || fixed.contains(cell)) {
                open.add(new Height(cell, y));
            }
        });
        Set<Cell> settled = new HashSet<>();
        while (!open.isEmpty()) {
            Height step = open.remove();
            if (!settled.add(step.cell())) {
                continue;
            }
            int limit = step.y() + (raise ? -1 : 1);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Cell next = step.cell().move(direction);
                if (!ground.containsKey(next) || fixed.contains(next) || settled.contains(next)) {
                    continue;
                }
                int height = heights.get(next);
                int adjusted = raise ? Math.max(height, limit) : Math.min(height, limit);
                if (adjusted != height) {
                    if (Math.abs(adjusted - ground.get(next).getY()) <= SiteGround.MAX_FOUNDATION) {
                        heights.put(next, adjusted);
                        open.add(new Height(next, adjusted));
                    }
                } else if (!raise) {
                    // The height bound can pass through an already low column to reach another hill.
                    open.add(new Height(next, limit));
                }
            }
        }
    }

    public static BlockPos stance(ServerLevel level, Cell cell) {
        return new BlockPos(cell.x(), SiteGround.groundY(level, cell.x(), cell.z()), cell.z());
    }

    private static Function<Cell, BlockPos> roadStances(ServerLevel level, Colony colony) {
        // A completed street records its own floor, including the passage under a gate.
        Map<Cell, BlockPos> stances = new HashMap<>();
        Districts.all(colony).stream().filter(district -> district.dimension().equals(level.dimension().location()))
            .flatMap(district -> district.filed().values().stream()).flatMap(filing -> filing.street().stream())
            .filter(at -> level.isLoaded(at) && standable(level, at)).forEach(at ->
                stances.merge(new Cell(at.getX(), at.getZ()), at,
                    (first, second) -> first.getY() <= second.getY() ? first : second));
        Set<SurfaceCell> surfaces = Districts.all(colony).stream()
            .filter(district -> district.dimension().equals(level.dimension().location()))
            .flatMap(district -> district.cells().stream()).collect(java.util.stream.Collectors.toSet());
        return cell -> stances.computeIfAbsent(cell, key -> Districts.stance(level, surfaces, key));
    }

    public static boolean walkable(ServerLevel level, Colony colony, Cell cell) {
        return walkable(level, colony, cell, roadStances(level, colony));
    }

    public static Set<Cell> walkableRoads(ServerLevel level, Colony colony, Set<Cell> roads) {
        var stances = roadStances(level, colony);
        return roads.stream().filter(road -> walkable(level, colony, road, stances))
            .collect(java.util.stream.Collectors.toSet());
    }

    private static boolean walkable(ServerLevel level, Colony colony, Cell cell, Function<Cell, BlockPos> stances) {
        if (!level.hasChunkAt(cell.x(), cell.z())) {
            return false;
        }
        BlockPos at = stances.apply(cell);
        return walkable(level, colony, at);
    }

    public static boolean walkable(ServerLevel level, Colony colony, BlockPos at) {
        if (!level.hasChunkAt(at) || !standable(level, at)) {
            return false;
        }
        Set<WorldPos> sources = new HashSet<>();
        // Area claims (including automatic damage control) do not establish a reachable colony site.
        var view = colony.view(level);
        view.claims().stream().filter(claim -> !view.suspended(claim.id()))
            .map(claim -> claim.what().singleCell()).flatMap(java.util.Optional::stream)
            .map(cell -> WorldSpaces.storage(level, cell)).flatMap(java.util.Optional::stream)
            .forEach(cell -> {
                addStance(level, sources, cell);
                addStance(level, sources, cell.above());
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    addStance(level, sources, cell.relative(direction));
                }
            });
        WorldPos goal = WorldPos.of(level, at);
        var bodies = colony.residents().stream().map(resident -> level.getEntity(resident.id()))
            .filter(Objects::nonNull).map(Bodies::of).flatMap(java.util.Optional::stream).toList();
        return ColonyWays.published(colony.id(), level).map(graph ->
            graph.reaches(level, ColonyWays.roamers(bodies), sources, goal)).orElse(false);
    }

    private static void addStance(ServerLevel level, Set<WorldPos> sources, BlockPos at) {
        if (level.hasChunkAt(at) && standable(level, at)) {
            sources.add(WorldPos.of(level, at));
        }
    }

    private static boolean standable(ServerLevel level, BlockPos at) {
        return (Footing.withFeetAt(level, at) || onHalfStep(level, at)) && level.getFluidState(at).isEmpty();
    }

    /** A road climbs in half steps: standing on a slab, a body's feet count in the cell above it. */
    public static boolean onHalfStep(ServerLevel level, BlockPos at) {
        BlockPos below = at.below();
        var shape = level.getBlockState(below).getCollisionShape(level, below);
        return !shape.isEmpty() && shape.max(net.minecraft.core.Direction.Axis.Y) >= 0.5D
            && !Footing.forbidsStandingAbove(level.getBlockState(below))
            && Footing.isPassable(level, at) && Footing.isPassable(level, at.above());
    }

    public static boolean mayStart(ServerLevel level, Colony colony, BlockPos entry, Cell frontage) {
        var stances = roadStances(level, colony);
        if (!level.hasChunkAt(frontage.x(), frontage.z()) || !level.hasChunkAt(entry) || !standable(level, entry)
                || Math.abs(entry.getY() - stances.apply(frontage).getY()) > 1) {
            return false;
        }
        return walkable(level, colony, frontage, stances);
    }
}
