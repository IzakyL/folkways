package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The fence a field district stands round its own edge. It takes the field's outermost cells, so it never reaches
 * onto a road or a neighbour, and the field's facility keeps to the cells inside it. Gates open where the edge meets
 * a road, or, failing one, toward the nearest road or holding.
 */
public final class FieldFence {

    /** What a field fence is built of, and so what may be taken down where the fence no longer runs. */
    public static final TagKey<Block> MATERIALS = TagKey.create(Registries.BLOCK,
        PlatformIds.of("folkways_core", "field_fence"));
    /** Road frontage this long opens a further gate. */
    private static final int GATE_SPACING = 20;
    /** How far a field without a road beside it looks for the way its gate should face. */
    private static final int REACH = 96;
    /** The tallest stack of fence work taken down from a retired cell; anything taller is not a fence. */
    private static final int TALLEST = 7;
    /** The longest line of fence one order lays; a path hint holds a bounded number of points. */
    private static final int MOST_RUN = 1024;

    private FieldFence() {
    }

    /** A gate in the fence: the cell it opens on, which way is out, and the post standing either side of it. */
    public record Gate(Cell at, Direction outward) {

        public List<Cell> cells() {
            return List.of(at.move(outward.getCounterClockWise()), at, at.move(outward.getClockWise()));
        }
    }

    public static boolean fenced(DistrictKind kind) {
        return kind != null && kind.field() != null && !kind.fence().isEmpty();
    }

    /**
     * The painted cells with an unpainted cell among their eight neighbours: a ring that steps only straight from
     * cell to cell, so it is closed round notches and corners alike. A field too thin to keep any ground inside its
     * fence is not fenced.
     */
    public static Set<Cell> ring(Set<Cell> floor) {
        Set<Cell> ring = new HashSet<>();
        for (Cell cell : floor) {
            outer:
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (!floor.contains(new Cell(cell.x() + dx, cell.z() + dz))) {
                        ring.add(cell);
                        break outer;
                    }
                }
            }
        }
        return ring.size() == floor.size() ? Set.of() : Set.copyOf(ring);
    }

    public static Set<Cell> ring(District district) {
        return fenced(DistrictKinds.find(district.kind()).orElse(null)) ? ring(district.floorCells()) : Set.of();
    }

    /**
     * The cells a fenced field keeps out of its crop: the fence itself, and a lane three cells wide and two deep in
     * from each gate, so the way in is never planted over, flooded for irrigation or grown shut by a canopy.
     */
    public static Set<Cell> kept(ServerLevel level, Colony colony, District district) {
        Set<Cell> ring = ring(district);
        if (ring.isEmpty()) {
            return Set.of();
        }
        Set<Cell> floor = district.floorCells();
        Set<Cell> kept = new HashSet<>(ring);
        for (Gate gate : gates(level, colony, district)) {
            Direction in = gate.outward().getOpposite();
            for (int depth = 1; depth <= 2; depth++) {
                for (Cell side : gate.cells()) {
                    Cell lane = new Cell(side.x() + in.getStepX() * depth, side.z() + in.getStepZ() * depth);
                    if (floor.contains(lane)) {
                        kept.add(lane);
                    }
                }
            }
        }
        // A field too small to spare the lanes keeps all its inside ground for the crop.
        return kept.size() < floor.size() ? kept : ring;
    }

    /** Where the fence of a field opens, read from the roads, paving and holdings around it now. */
    public static List<Gate> gates(ServerLevel level, Colony colony, District district) {
        Set<Cell> floor = district.floorCells();
        Set<Cell> ring = ring(district);
        if (ring.isEmpty()) {
            return List.of();
        }
        ResourceLocation dimension = level.dimension().location();
        Set<Cell> roads = Districts.roads(colony, level);
        Map<Cell, Integer> heights = new HashMap<>();
        ToIntFunction<Cell> height = cell -> heights.computeIfAbsent(cell, key -> floor.contains(key)
            ? district.stance(level, key).getY() : DistrictReach.stance(level, key).getY());
        Predicate<Cell> road = cell -> roads.contains(cell) || level.hasChunkAt(cell.x(), cell.z())
            && level.getBlockState(new BlockPos(cell.x(), height.applyAsInt(cell) - 1, cell.z())).is(Gait.FAST_WALK);
        return gates(floor, ring, road, height, () -> toward(level, colony, district, roads, dimension));
    }

    static List<Gate> gates(Set<Cell> floor, Set<Cell> ring, Predicate<Cell> road, ToIntFunction<Cell> height,
            java.util.function.Supplier<Optional<Cell>> toward) {
        List<Gate> candidates = new ArrayList<>();
        for (Cell cell : new TreeSet<>(ring)) {
            for (Direction outward : Direction.Plane.HORIZONTAL) {
                Cell out = cell.move(outward);
                Cell in = cell.move(outward.getOpposite());
                if (!floor.contains(out) && floor.contains(in) && !ring.contains(in)
                        && ring.contains(cell.move(outward.getClockWise()))
                        && ring.contains(cell.move(outward.getCounterClockWise()))
                        && Math.abs(height.applyAsInt(cell) - height.applyAsInt(in)) <= 1
                        && Math.abs(height.applyAsInt(cell) - height.applyAsInt(out)) <= 1) {
                    candidates.add(new Gate(cell, outward));
                    break;
                }
            }
        }
        List<Gate> chosen = new ArrayList<>();
        Set<Cell> taken = new HashSet<>();
        Map<Cell, Gate> fronting = new HashMap<>();
        candidates.stream().filter(gate -> road.test(gate.at().move(gate.outward())))
            .forEach(gate -> fronting.put(gate.at(), gate));
        Set<Cell> seen = new HashSet<>();
        for (Cell start : new TreeSet<>(fronting.keySet())) {
            if (!seen.add(start)) {
                continue;
            }
            // One stretch of edge along a road: its gates stand evenly along it, one per so many cells.
            List<Cell> stretch = new ArrayList<>(List.of(start));
            for (int i = 0; i < stretch.size(); i++) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    Cell next = stretch.get(i).move(side);
                    if (fronting.containsKey(next) && seen.add(next)) {
                        stretch.add(next);
                    }
                }
            }
            stretch.sort(Comparator.naturalOrder());
            int count = Math.max(1, (stretch.size() + GATE_SPACING / 2) / GATE_SPACING);
            for (int j = 0; j < count; j++) {
                take(fronting.get(stretch.get((2 * j + 1) * stretch.size() / (2 * count))), chosen, taken);
            }
        }
        if (chosen.isEmpty() && !candidates.isEmpty()) {
            // No road meets the field: one gate, on the side facing the nearest road or holding.
            double cx = floor.stream().mapToInt(Cell::x).average().orElse(0);
            double cz = floor.stream().mapToInt(Cell::z).average().orElse(0);
            Optional<Cell> aim = toward.get();
            take(candidates.stream().min(Comparator.<Gate>comparingDouble(gate -> {
                Cell out = gate.at().move(gate.outward());
                return aim.map(target -> (double) out.distance(target))
                    .orElseGet(() -> Math.hypot(gate.at().x() - cx, gate.at().z() - cz));
            }).thenComparing(Gate::at)).orElseThrow(), chosen, taken);
        }
        return List.copyOf(chosen);
    }

    private static void take(Gate gate, List<Gate> chosen, Set<Cell> taken) {
        if (gate.cells().stream().anyMatch(taken::contains)) {
            return;
        }
        chosen.add(gate);
        for (Cell cell : gate.cells()) {
            taken.add(cell);
            Direction.Plane.HORIZONTAL.stream().map(cell::move).forEach(taken::add);
        }
    }

    // The nearest road cell, else the nearest cell of another district or holding, within reach of the field.
    private static Optional<Cell> toward(ServerLevel level, Colony colony, District district, Set<Cell> roads,
            ResourceLocation dimension) {
        Set<Cell> floor = district.floorCells();
        int cx = (int) Math.round(floor.stream().mapToInt(Cell::x).average().orElse(0));
        int cz = (int) Math.round(floor.stream().mapToInt(Cell::z).average().orElse(0));
        Cell centre = new Cell(cx, cz);
        Predicate<Cell> near = cell -> !floor.contains(cell) && cell.distance(centre) <= REACH * 2;
        Optional<Cell> found = roads.stream().filter(near).min(Comparator.comparingInt(centre::distance)
            .thenComparing(Comparator.naturalOrder()));
        if (found.isPresent()) {
            return found;
        }
        List<Cell> settled = new ArrayList<>();
        for (District other : Districts.all(colony)) {
            if (!other.id().equals(district.id()) && other.dimension().equals(dimension)) {
                settled.addAll(other.floorCells());
            }
        }
        // Of the colony's holdings, the single sites it keeps (workplaces, beds, stores), not the zones and works
        // that come and go with the fields and their fences.
        WorldPos here = WorldPos.of(level, BlockPos.ZERO);
        for (Claim claim : colony.claims()) {
            claim.what().singleCell().filter(at -> at.realm().equals(here.realm()))
                .ifPresent(at -> settled.add(new Cell(at.cell().getX(), at.cell().getZ())));
        }
        return settled.stream().filter(near).min(Comparator.comparingInt(centre::distance)
            .thenComparing(Comparator.naturalOrder()));
    }

    /**
     * The cells still to fence, cut into lines that each turn only where the edge turns: each line is one stretch of
     * work, its ends where it meets a gate, built fence, or another line.
     */
    public static List<List<Cell>> runs(Set<Cell> cells) {
        Set<Cell> left = new TreeSet<>(cells);
        List<List<Cell>> runs = new ArrayList<>();
        while (!left.isEmpty()) {
            Cell start = left.stream().min(Comparator.comparingInt((Cell cell) -> rank(cell, left))
                .thenComparing(Comparator.naturalOrder())).orElseThrow();
            List<Cell> run = new ArrayList<>(List.of(start));
            left.remove(start);
            Direction heading = null;
            while (run.size() < MOST_RUN) {
                Cell last = run.get(run.size() - 1);
                Direction step = null;
                if (heading != null && left.contains(last.move(heading))) {
                    step = heading;
                } else {
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        if (left.contains(last.move(side))) {
                            step = side;
                            break;
                        }
                    }
                }
                if (step == null) {
                    break;
                }
                heading = step;
                run.add(last.move(step));
                left.remove(last.move(step));
            }
            runs.add(List.copyOf(run));
        }
        return runs;
    }

    // Lines start at a loose end; round a closed loop, at a corner, so the loop's two ends meet at its corner post.
    private static int rank(Cell cell, Set<Cell> left) {
        List<Direction> sides = Direction.Plane.HORIZONTAL.stream().filter(side -> left.contains(cell.move(side)))
            .toList();
        if (sides.size() != 2) {
            return sides.size() == 1 ? 0 : sides.isEmpty() ? 1 : 3;
        }
        return sides.get(0).getAxis() == sides.get(1).getAxis() ? 3 : 2;
    }

    /** Whether a fence cell already stands closed: a rail, a post, or something solid in the line's way. */
    public static boolean railed(ServerLevel level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        // A gate is not rail, and a tree's canopy hanging over the line is fenced through.
        if (state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.LEAVES)) {
            return false;
        }
        return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS) || state.is(BlockTags.LOGS)
            || state.hasBlockEntity() || state.isCollisionShapeFullBlock(level, at);
    }

    /** Whether a gate stands open between its posts. */
    public static boolean gated(ServerLevel level, List<BlockPos> cells) {
        return level.getBlockState(cells.get(1)).is(BlockTags.FENCE_GATES)
            && gatePost(level, cells.get(0)) && gatePost(level, cells.get(cells.size() - 1));
    }

    private static boolean gatePost(ServerLevel level, BlockPos at) {
        for (int height = 0; height < TALLEST; height++) {
            BlockState state = level.getBlockState(at.above(height));
            if (state.is(Blocks.LANTERN)) {
                return height >= 3;
            }
            if (!state.is(MATERIALS) || state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES)) {
                return false;
            }
        }
        return false;
    }

    /**
     * Takes the fence down from cells it no longer runs over when a field is repainted, cut, deleted or taken over:
     * an edge that moved outward leaves its old line inside the field, which is cleared for the crop. Returns the cells
     * that are now inside the field, for a Creative print to plant.
     */
    public static Set<SurfaceCell> retire(ServerLevel level, List<District> before, List<District> after) {
        ResourceLocation dimension = level.dimension().location();
        Set<SurfaceCell> inside = new HashSet<>();
        for (District old : before) {
            if (!old.dimension().equals(dimension)) {
                continue;
            }
            Set<Cell> oldRing = ring(old);
            if (oldRing.isEmpty()) {
                continue;
            }
            District next = after.stream().filter(record -> record.id().equals(old.id())).findFirst().orElse(null);
            if (next != null && next.cells().equals(old.cells())) {
                continue;
            }
            Set<Cell> floor = next == null ? Set.of() : next.floorCells();
            Set<Cell> ring = next == null ? Set.of() : ring(next);
            for (Cell cell : oldRing) {
                if (ring.contains(cell) || !level.hasChunkAt(cell.x(), cell.z())) {
                    continue;
                }
                dismantle(level, Districts.stance(level, old.cells(), cell));
                if (floor.contains(cell)) {
                    next.cells().stream().filter(surface -> surface.face() == Direction.UP
                        && surface.column().equals(cell)).forEach(inside::add);
                }
            }
        }
        return inside;
    }

    // A stack of fence work standing from the ground: taken down whole, unless it runs on up into a tree.
    private static void dismantle(ServerLevel level, BlockPos ground) {
        List<BlockPos> stack = new ArrayList<>();
        BlockPos at = ground;
        while (stack.size() <= TALLEST && level.getBlockState(at).is(MATERIALS)) {
            stack.add(at);
            at = at.above();
        }
        BlockState above = level.getBlockState(at);
        if (stack.isEmpty() || stack.size() > TALLEST || above.is(BlockTags.LEAVES) || above.is(BlockTags.LOGS)) {
            return;
        }
        for (int i = stack.size() - 1; i >= 0; i--) {
            level.setBlockAndUpdate(stack.get(i), Blocks.AIR.defaultBlockState());
        }
    }
}
