package io.github.izakyl.folkways.core.build.district;

import it.unimi.dsi.fastutil.HashCommon;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.Direction;

public record DistrictPlan(Set<Cell> streets, List<Lot> lots, Set<Cell> connections, Map<Cell, String> crossings) {

    public static final int VERSION = 1;
    public static final DistrictPlan EMPTY = new DistrictPlan(Set.of(), List.of(), Set.of());

    public DistrictPlan {
        streets = Set.copyOf(streets);
        lots = List.copyOf(lots);
        connections = Set.copyOf(connections);
        crossings = Map.copyOf(crossings);
    }

    public DistrictPlan(Set<Cell> streets, List<Lot> lots, Set<Cell> connections) {
        this(streets, lots, connections, Map.of());
    }

    public Set<Cell> roads() {
        Set<Cell> result = new HashSet<>(streets);
        result.addAll(connections);
        return Set.copyOf(result);
    }

    public record Cell(int x, int z) implements Comparable<Cell> {

        public Cell move(Direction direction) {
            return new Cell(x + direction.getStepX(), z + direction.getStepZ());
        }

        public int distance(Cell other) {
            return Math.abs(x - other.x) + Math.abs(z - other.z);
        }

        @Override
        public int hashCode() {
            // Dense painted grids otherwise collide in both hash maps and immutable sets.
            return HashCommon.mix(x) ^ Integer.rotateLeft(HashCommon.mix(z), 16);
        }

        @Override
        public int compareTo(Cell other) {
            int byX = Integer.compare(x, other.x);
            return byX == 0 ? Integer.compare(z, other.z) : byX;
        }
    }

    public record Rect(int x, int z, int width, int depth) {

        public Stream<Cell> cells() {
            return IntStream.range(x, x + width).boxed()
                .flatMap(a -> IntStream.range(z, z + depth).mapToObj(b -> new Cell(a, b)));
        }

        public int area() {
            return width * depth;
        }
    }

    public record Lot(Rect rect, Direction facing, String role, long seed, Direction normal,
            Set<SurfaceCell> anchors, boolean local) {

        public Lot {
            anchors = Set.copyOf(anchors);
        }

        public Lot(Rect rect, Direction facing, String role, long seed) {
            this(rect, facing, role, seed, Direction.UP, Set.of(), false);
        }

        public Lot mounted(Direction normal, Set<SurfaceCell> anchors) {
            return new Lot(rect, facing, role, seed, normal, anchors, local);
        }

        public Lot inChart(Direction normal, Set<SurfaceCell> anchors) {
            return new Lot(rect, facing, role, seed, normal, anchors, true);
        }

        public Lot withRole(String role) {
            return new Lot(rect, facing, role, seed, normal, anchors, local);
        }

        public net.minecraft.world.level.levelgen.structure.BoundingBox box() {
            return SurfaceAtlas.box(anchors, normal);
        }

        public String mount() {
            return SurfaceAtlas.mount(normal);
        }

        public Cell entry() {
            return switch (facing) {
                case NORTH -> new Cell(rect.x + rect.width / 2, rect.z);
                case SOUTH -> new Cell(rect.x + rect.width / 2, rect.z + rect.depth - 1);
                case WEST -> new Cell(rect.x, rect.z + rect.depth / 2);
                case EAST -> new Cell(rect.x + rect.width - 1, rect.z + rect.depth / 2);
                default -> throw new IllegalStateException("Vertical lot");
            };
        }

        public Cell frontage() {
            return entry().move(facing);
        }
    }
}
