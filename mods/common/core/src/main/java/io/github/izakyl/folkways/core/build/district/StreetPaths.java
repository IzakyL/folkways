package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.ToIntBiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

final class StreetPaths {

    private StreetPaths() {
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
                java.util.Collections.reverse(result);
                return result;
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

    static Map<Cell, Integer> raisedHeights(Map<Cell, BlockPos> ground) {
        Map<Cell, Integer> heights = new HashMap<>();
        ground.forEach((cell, at) -> heights.put(cell, at.getY()));
        propagate(ground, heights, Set.of(), true);
        return heights;
    }

    static void propagate(Map<Cell, BlockPos> ground, Map<Cell, Integer> heights, Set<Cell> fixed,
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
}
