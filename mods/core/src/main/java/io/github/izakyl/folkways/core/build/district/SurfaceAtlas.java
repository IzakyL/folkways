package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Rect;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public record SurfaceAtlas(List<Chart> charts, Set<SurfaceCell> excluded, Set<Seam> seams, SurfaceRoads roads) {

    public SurfaceAtlas {
        charts = List.copyOf(charts);
        excluded = Set.copyOf(excluded);
        seams = Set.copyOf(seams);
    }

    public SurfaceAtlas(List<Chart> charts, Set<SurfaceCell> excluded, Set<Seam> seams) {
        this(charts, excluded, seams, SurfaceRoads.EMPTY);
    }

    public record Chart(Direction normal, Map<Cell, SurfaceCell> cells, Set<SurfaceCell> surfaces,
            Set<Cell> streets, Set<Cell> connections) {

        public Chart {
            cells = Map.copyOf(cells);
            surfaces = Set.copyOf(surfaces);
            streets = Set.copyOf(streets);
            connections = Set.copyOf(connections);
        }

        public Chart(Direction normal, Map<Cell, SurfaceCell> cells, Set<SurfaceCell> surfaces) {
            this(normal, cells, surfaces, Set.of(), Set.of());
        }

        public Chart roads(Set<Cell> streets, Set<Cell> connections) {
            return new Chart(normal, cells, surfaces, streets, connections);
        }

        public Set<SurfaceCell> anchors(Rect rect) {
            return rect.cells().map(cells::get).collect(java.util.stream.Collectors.toUnmodifiableSet());
        }
    }

    public record Seam(SurfaceCell first, SurfaceCell second) {
    }

    public CompoundTag save() {
        return Writer.of().blob("roads", roads.save()).intArray("excluded", District.packSurfaces(excluded))
            .children("charts", charts, chart -> Writer.of().string("normal", chart.normal().getName())
                .intArray("surfaces", District.packSurfaces(chart.surfaces()))
                .intArray("projected", District.packSurfaces(Set.copyOf(chart.cells().values())))
                .intArray("streets", District.pack(chart.streets()))
                .intArray("connections", District.pack(chart.connections())).tag())
            .children("seams", seams.stream().sorted(java.util.Comparator.comparing(Seam::first)
                .thenComparing(Seam::second)).toList(), seam -> Writer.of()
                .intArray("first", District.packSurfaces(Set.of(seam.first())))
                .intArray("second", District.packSurfaces(Set.of(seam.second()))).tag()).tag();
    }

    public static SurfaceAtlas load(Reader reader) {
        List<Chart> charts = reader.children("charts").stream().map(chart -> {
            Direction normal = Direction.byName(chart.string("normal").orElseThrow());
            Map<Cell, SurfaceCell> projected = new HashMap<>();
            District.unpackSurfaces(chart, "projected").forEach(cell -> projected.put(project(cell, normal), cell));
            return new Chart(normal, projected, District.unpackSurfaces(chart, "surfaces"),
                District.unpack(chart, "streets"), District.unpack(chart, "connections"));
        }).toList();
        Set<Seam> seams = new HashSet<>();
        for (Reader seam : reader.children("seams")) {
            seams.add(new Seam(District.unpackSurfaces(seam, "first").iterator().next(),
                District.unpackSurfaces(seam, "second").iterator().next()));
        }
        return new SurfaceAtlas(charts, District.unpackSurfaces(reader, "excluded"), seams,
            SurfaceRoads.load(Reader.of(reader.blob("roads").orElseThrow())));
    }

    public static String mount(Direction normal) {
        return switch (normal) {
            case UP -> "floor";
            case DOWN -> "ceiling";
            default -> "wall";
        };
    }

    public static Cell project(SurfaceCell cell, Direction normal) {
        BlockPos at = cell.block();
        return switch (normal.getAxis()) {
            case Y -> new Cell(at.getX(), at.getZ());
            case X -> new Cell(at.getZ(), at.getY());
            case Z -> new Cell(at.getX(), at.getY());
        };
    }

    public static Vec3 normal(Level level, SurfaceCell cell) {
        Vec3 sum = Vec3.ZERO;
        for (SurfaceCell nearby : cell.brush(level, FolkwaysConfig.surfaceSmoothingRadius())) {
            sum = sum.add(Vec3.atLowerCornerOf(nearby.face().getNormal()));
        }
        return sum.lengthSqr() == 0 ? Vec3.atLowerCornerOf(cell.face().getNormal()) : sum.normalize();
    }

    public static Direction classify(Vec3 normal) {
        if (Math.abs(normal.y) > Math.sqrt(0.5)) {
            return normal.y > 0 ? Direction.UP : Direction.DOWN;
        }
        if (Math.abs(normal.x) >= Math.abs(normal.z)) {
            return normal.x >= 0 ? Direction.EAST : Direction.WEST;
        }
        return normal.z >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    public static boolean coplanar(Set<SurfaceCell> painted) {
        if (painted.isEmpty()) {
            return true;
        }
        SurfaceCell first = painted.iterator().next();
        return painted.stream().allMatch(cell -> cell.face() == first.face()
            && cell.block().get(first.face().getAxis()) == first.block().get(first.face().getAxis()));
    }

    /**
     * The floor of a painted patch of ordinary ground, when that is what it is: a brush dragged over the ground takes
     * the sides of its block steps, the undersides of its small overhangs and the odd hollow under them along with
     * its top, and those are no surfaces to build on of their own. Each column keeps its top; empty when more than
     * a twentieth of what was painted is anything else (a cliff face, a cave's floor) or of the floor is steeper than
     * a step.
     */
    public static java.util.Optional<Set<SurfaceCell>> groundFloor(Set<SurfaceCell> painted) {
        Map<Cell, SurfaceCell> tops = new HashMap<>();
        for (SurfaceCell cell : painted) {
            if (cell.face() == Direction.UP) {
                tops.merge(cell.column(), cell, (one, other) -> one.block().getY() >= other.block().getY() ? one : other);
            }
        }
        int foreign = 0;
        for (SurfaceCell cell : painted) {
            SurfaceCell top = tops.get(cell.column());
            if (top == cell) {
                continue;
            }
            if (top == null || cell.block().getY() > top.block().getY()
                    || top.block().getY() - cell.block().getY() > SiteGround.MAX_SLOPE) {
                foreign++;
            }
        }
        int pairs = 0;
        int steep = 0;
        for (var entry : tops.entrySet()) {
            for (Direction direction : new Direction[] {Direction.EAST, Direction.SOUTH}) {
                SurfaceCell next = tops.get(entry.getKey().move(direction));
                if (next != null) {
                    pairs++;
                    if (Math.abs(next.block().getY() - entry.getValue().block().getY()) > SiteGround.MAX_SLOPE) {
                        steep++;
                    }
                }
            }
        }
        if (tops.isEmpty() || foreign * 20 > painted.size() || steep * 20 > pairs) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new HashSet<>(tops.values()));
    }

    /** An explicitly painted, single-valued floor with ordinary block steps is already a floor height field. */
    public static boolean gentleFloor(Set<SurfaceCell> painted) {
        Map<Cell, Integer> heights = new HashMap<>();
        for (SurfaceCell cell : painted) {
            if (cell.face() != Direction.UP || heights.putIfAbsent(cell.column(), cell.block().getY()) != null) {
                return false;
            }
        }
        for (var entry : heights.entrySet()) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Integer next = heights.get(entry.getKey().move(direction));
                if (next != null && Math.abs(entry.getValue() - next) > SiteGround.MAX_SLOPE) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean curvatureFits(Level level, Set<SurfaceCell> anchors) {
        if (coplanar(anchors)) {
            return true;
        }
        List<Vec3> normals = anchors.stream().map(cell -> normal(level, cell)).toList();
        double limit = Math.cos(Math.toRadians(FolkwaysConfig.surfaceCurvatureDegrees()));
        for (int i = 0; i < normals.size(); i++) {
            for (int j = 0; j < i; j++) {
                if (normals.get(i).dot(normals.get(j)) < limit) {
                    return false;
                }
            }
        }
        return true;
    }

    public static SurfaceAtlas build(Level level, Set<SurfaceCell> painted) {
        return build(level, painted, coplanar(painted) || gentleFloor(painted));
    }

    /** The atlas of what was painted; a flat one takes each face's own normal rather than the ground's curvature. */
    public static SurfaceAtlas build(Level level, Set<SurfaceCell> painted, boolean flat) {
        if (flat && painted.stream().allMatch(cell -> cell.face() == Direction.UP)) {
            Map<Cell, SurfaceCell> floor = new HashMap<>();
            painted.forEach(cell -> floor.put(cell.column(), cell));
            if (floor.size() == painted.size()) {
                List<Chart> charts = new ArrayList<>();
                Set<Cell> remaining = new TreeSet<>(floor.keySet());
                while (!remaining.isEmpty()) {
                    Map<Cell, SurfaceCell> chart = new HashMap<>();
                    var pending = new ArrayDeque<Cell>();
                    pending.add(remaining.iterator().next());
                    while (!pending.isEmpty()) {
                        Cell cell = pending.remove();
                        if (remaining.remove(cell)) {
                            chart.put(cell, floor.get(cell));
                            for (Direction direction : Direction.Plane.HORIZONTAL) {
                                pending.add(cell.move(direction));
                            }
                        }
                    }
                    charts.add(new Chart(Direction.UP, chart, Set.copyOf(chart.values())));
                }
                return new SurfaceAtlas(charts, Set.of(), Set.of());
            }
        }
        Map<SurfaceCell, Vec3> normals = new HashMap<>();
        painted.forEach(cell -> normals.put(cell, flat ? Vec3.atLowerCornerOf(cell.face().getNormal())
            : normal(level, cell)));
        Set<SurfaceCell> excluded = new HashSet<>();
        double limit = Math.cos(Math.toRadians(FolkwaysConfig.surfaceCurvatureDegrees()));
        for (SurfaceCell cell : flat ? Set.<SurfaceCell>of() : painted) {
            Vec3 n = normals.get(cell);
            for (SurfaceCell nearby : cell.brush(level, 2 * FolkwaysConfig.surfaceSmoothingRadius() - 1)) {
                Vec3 other = normals.get(nearby);
                if (other != null && n.dot(other) < limit) {
                    excluded.add(cell);
                    break;
                }
            }
        }
        Set<SurfaceCell> remaining = new TreeSet<>(painted);
        remaining.removeAll(excluded);
        List<Chart> charts = new ArrayList<>();
        Map<SurfaceCell, Integer> owners = new HashMap<>();
        while (!remaining.isEmpty()) {
            SurfaceCell first = remaining.iterator().next();
            Direction normal = classify(normals.get(first));
            Map<Cell, SurfaceCell> map = new HashMap<>();
            Set<SurfaceCell> members = new HashSet<>();
            var pending = new ArrayDeque<SurfaceCell>();
            pending.add(first);
            while (!pending.isEmpty()) {
                SurfaceCell cell = pending.remove();
                Cell projected = project(cell, normal);
                if (!remaining.contains(cell) || classify(normals.get(cell)) != normal
                        || (cell.face() == normal && map.containsKey(projected))) {
                    continue;
                }
                remaining.remove(cell);
                members.add(cell);
                if (cell.face() == normal) {
                    map.put(projected, cell);
                }
                owners.put(cell, charts.size());
                cell.neighbors(level).stream().sorted().forEach(pending::add);
            }
            charts.add(new Chart(normal, map, members));
        }
        Set<Seam> seams = new HashSet<>();
        for (var entry : owners.entrySet()) {
            SurfaceCell first = entry.getKey();
            for (SurfaceCell second : first.neighbors(level)) {
                Integer owner = owners.get(second);
                if (owner != null && !owner.equals(entry.getValue()) && first.compareTo(second) < 0) {
                    seams.add(new Seam(first, second));
                }
            }
        }
        return new SurfaceAtlas(List.copyOf(charts), Set.copyOf(excluded), Set.copyOf(seams));
    }

    public static BoundingBox extent(Set<SurfaceCell> anchors, Direction normal) {
        BoundingBox body = box(anchors, normal);
        BoundingBox surface = BoundingBox.encapsulatingPositions(anchors.stream().map(SurfaceCell::block).toList())
            .orElseThrow();
        return new BoundingBox(Math.min(body.minX(), surface.minX()), Math.min(body.minY(), surface.minY()),
            Math.min(body.minZ(), surface.minZ()), Math.max(body.maxX(), surface.maxX()),
            Math.max(body.maxY(), surface.maxY()), Math.max(body.maxZ(), surface.maxZ()));
    }

    public static BoundingBox box(Set<SurfaceCell> anchors, Direction normal) {
        BoundingBox surface = BoundingBox.encapsulatingPositions(anchors.stream().map(SurfaceCell::block).toList())
            .orElseThrow();
        int x = surface.minX(), y = surface.minY(), z = surface.minZ();
        int xx = surface.maxX(), yy = surface.maxY(), zz = surface.maxZ();
        return switch (normal) {
            case UP -> new BoundingBox(x, yy + 1, z, xx, yy + 5, zz);
            case DOWN -> new BoundingBox(x, y - 6, z, xx, y - 2, zz);
            case NORTH -> new BoundingBox(x, Math.min(y + 2, yy), z - 5, xx, yy, z - 1);
            case SOUTH -> new BoundingBox(x, Math.min(y + 2, yy), zz + 1, xx, yy, zz + 5);
            case WEST -> new BoundingBox(x - 5, Math.min(y + 2, yy), z, x - 1, yy, zz);
            case EAST -> new BoundingBox(xx + 1, Math.min(y + 2, yy), z, xx + 5, yy, zz);
        };
    }
}
