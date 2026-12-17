package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.world.api.Footing;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** A street position is a resident's standing position, not a column or a painted face. */
public record SurfaceRoads(Map<BlockPos, Street> streets) {

    private static final String LADDER = "ladder";
    public static final SurfaceRoads EMPTY = new SurfaceRoads(Map.of());

    public SurfaceRoads {
        streets = Map.copyOf(streets);
    }

    public record Street(SurfaceCell anchor, String pattern, BlockPos parent, Set<SurfaceCell> supports) {

        public Street {
            supports = Set.copyOf(supports);
            pattern = switch (pattern) {
                case "district_wall_walkway" -> "wall";
                case "district_switchback_stair" -> "stair";
                case "district_suspension_bridge" -> "ceiling";
                case "district_cliff_ladder" -> "ladder";
                case "district_cliff_transition" -> "cliff_transition";
                case "district_ceiling_transition" -> "ceiling_transition";
                default -> pattern;
            };
        }

        public Street(SurfaceCell anchor, String pattern, BlockPos parent) {
            this(anchor, pattern, parent, Set.of(anchor));
        }
    }

    private record Candidate(BlockPos at, SurfaceCell anchor, int chart, Set<BlockPos> blocks, boolean ladder) {

        Set<BlockPos> clearance() {
            return Set.of(at, at.above(), at.above(2));
        }
    }

    private record Step(Candidate candidate, int cost) {
    }

    private record RouteKey(BlockPos at, boolean ladder) {
        RouteKey(Candidate candidate) {
            this(candidate.at(), candidate.ladder());
        }
    }

    public CompoundTag save() {
        return Writer.of().children("streets", streets.entrySet().stream()
            .sorted(Map.Entry.comparingByKey()).toList(), entry -> Writer.of().blockPos("at", entry.getKey())
            .intArray("anchor", District.packSurfaces(Set.of(entry.getValue().anchor())))
            .string("pattern", entry.getValue().pattern()).blockPos("parent", entry.getValue().parent())
            .intArray("supports", District.packSurfaces(entry.getValue().supports())).tag()).tag();
    }

    public static SurfaceRoads load(Reader reader) {
        Map<BlockPos, Street> streets = new HashMap<>();
        for (Reader entry : reader.children("streets")) {
            streets.put(entry.blockPos("at").orElseThrow(), new Street(
                District.unpackSurfaces(entry, "anchor").iterator().next(), entry.string("pattern").orElseThrow(),
                entry.blockPos("parent").orElseThrow(), District.unpackSurfaces(entry, "supports")));
        }
        return new SurfaceRoads(streets);
    }

    /** World-space frontage of a mounted house, immediately outside the actual door. */
    public static BlockPos frontage(Lot lot) {
        var box = lot.box();
        Direction outward = lot.normal().getAxis().isHorizontal() ? lot.normal() : lot.facing();
        Direction across = outward.getOpposite().getClockWise();
        int x = across == Direction.WEST ? box.maxX() - box.getXSpan() / 2 : box.minX() + box.getXSpan() / 2;
        int z = across == Direction.NORTH ? box.maxZ() - box.getZSpan() / 2 : box.minZ() + box.getZSpan() / 2;
        return new BlockPos(switch (outward) {
            case EAST -> box.maxX() + 1;
            case WEST -> box.minX() - 1;
            default -> x;
        }, box.minY() + 1, switch (outward) {
            case SOUTH -> box.maxZ() + 1;
            case NORTH -> box.minZ() - 1;
            default -> z;
        });
    }

    public static BlockPos frontage(ServerLevel level, Set<SurfaceCell> surfaces, Lot lot) {
        if (lot.normal() != Direction.UP) {
            return frontage(lot);
        }
        BlockPos near = stance(level, lot.anchors(), lot.frontage());
        return surfaces.stream().filter(anchor -> anchor.face() == Direction.UP
                && anchor.column().equals(lot.frontage()))
            .min(Comparator.comparingInt(anchor -> Math.abs(anchor.block().getY() + 1 - near.getY())))
            .map(anchor -> anchor.block().above()).orElse(near);
    }

    public boolean reaches(BlockPos from, Predicate<BlockPos> usable) {
        return reachable(usable).contains(from);
    }

    public Set<BlockPos> reachable(ServerLevel level) {
        return reachable(at -> level.hasChunkAt(at) && Footing.withFeetAt(level, at)
                && !level.getBlockState(at.below()).is(Blocks.SCAFFOLDING)
                && !level.getBlockState(at).is(Blocks.SCAFFOLDING),
            (from, to) -> {
                if (from.getX() == to.getX() && from.getZ() == to.getZ()) {
                    return Footing.holdsInPlace(level, from) && Footing.holdsInPlace(level, to);
                }
                return from.getY() == to.getY()
                    || clear(level, (from.getY() < to.getY() ? from : to).above(2));
            });
    }

    public Set<BlockPos> reachable(Predicate<BlockPos> usable) {
        return reachable(usable, (from, to) -> true);
    }

    private Set<BlockPos> reachable(Predicate<BlockPos> usable,
            BiPredicate<BlockPos, BlockPos> edge) {
        Set<BlockPos> seen = new HashSet<>();
        var queue = new ArrayDeque<BlockPos>();
        streets.entrySet().stream().filter(entry -> entry.getValue().parent().equals(entry.getKey()))
            .map(Map.Entry::getKey).filter(usable).forEach(queue::add);
        while (!queue.isEmpty()) {
            BlockPos at = queue.removeFirst();
            if (!streets.containsKey(at) || !usable.test(at) || !seen.add(at)) {
                continue;
            }
            List<BlockPos> nextCells = neighbors(at);
            if (streets.get(at).pattern().equals(LADDER)) {
                for (BlockPos next : List.of(at.above(), at.below())) {
                    Street other = streets.get(next);
                    if (other != null && other.pattern().equals(LADDER)) {
                        nextCells.add(next);
                    }
                }
            }
            for (BlockPos next : nextCells) {
                if (streets.containsKey(next) && edge.test(at, next)) {
                    queue.add(next);
                }
            }
        }
        return Set.copyOf(seen);
    }

    public List<BlockPos> accesses(BlockPos at) {
        List<BlockPos> nearby = neighbors(at);
        Street street = streets.get(at);
        if (street.pattern().equals(LADDER)) {
            nearby.add(at.above());
            nearby.add(at.below());
        }
        nearby.remove(street.parent());
        nearby.add(0, street.parent());
        return nearby;
    }

    private static List<BlockPos> neighbors(BlockPos at) {
        List<BlockPos> result = new ArrayList<>(12);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            for (int dy = -1; dy <= 1; dy++) {
                result.add(at.relative(direction).offset(0, dy, 0));
            }
        }
        return result;
    }

    private static boolean clear(ServerLevel level, BlockPos at) {
        return level.hasChunkAt(at) && Footing.isPassable(level, at) && level.getFluidState(at).isEmpty();
    }

    private static Set<BlockPos> support(BlockPos at, SurfaceCell anchor) {
        Set<BlockPos> blocks = new HashSet<>();
        blocks.add(at.below());
        if (anchor.face() == Direction.UP) {
            for (BlockPos fill = at.below(); fill.getY() > anchor.block().getY(); fill = fill.below()) {
                blocks.add(fill);
            }
            return blocks;
        }
        BlockPos end = at.below();
        BlockPos cursor = anchor.block().relative(anchor.face());
        if (anchor.face() == Direction.DOWN) {
            while (cursor.getY() > end.getY()) {
                blocks.add(cursor);
                cursor = cursor.below();
            }
            Direction along = cursor.getX() == end.getX()
                ? (cursor.getZ() < end.getZ() ? Direction.SOUTH : Direction.NORTH)
                : (cursor.getX() < end.getX() ? Direction.EAST : Direction.WEST);
            while (!cursor.equals(end)) {
                blocks.add(cursor);
                cursor = cursor.relative(along);
            }
        } else {
            while (cursor.getX() != end.getX() || cursor.getZ() != end.getZ()) {
                blocks.add(cursor);
                cursor = cursor.relative(anchor.face());
            }
            blocks.add(cursor);
        }
        return Set.copyOf(blocks);
    }

    private static void offer(ServerLevel level, Map<BlockPos, List<Candidate>> candidates, Set<BlockPos> occupied,
            Set<BlockPos> walkOccupied, BlockPos at, SurfaceCell anchor, int chart) {
        if (walkOccupied.contains(at) || walkOccupied.contains(at.above()) || walkOccupied.contains(at.above(2))
                || !clear(level, at) || !clear(level, at.above())) {
            return;
        }
        Set<BlockPos> blocks = support(at, anchor);
        if (blocks.stream().anyMatch(block -> occupied.contains(block)
                || !(clear(level, block) || block.equals(at.below()) && Footing.holdsAbove(level, block)))) {
            return;
        }
        if (anchor.face() == Direction.UP && !Footing.holdsAbove(level, anchor.block())) {
            return;
        }
        candidates.computeIfAbsent(at, ignored -> new ArrayList<>())
            .add(new Candidate(at, anchor, chart, blocks, false));
    }

    private static void offerLadder(ServerLevel level, Map<BlockPos, List<Candidate>> candidates,
            Set<BlockPos> walkOccupied, SurfaceCell anchor, int chart) {
        BlockPos at = anchor.block().relative(anchor.face());
        if (!walkOccupied.contains(at) && !walkOccupied.contains(at.above()) && !walkOccupied.contains(at.above(2))
                && clear(level, at) && clear(level, at.above())
                && level.getBlockState(anchor.block()).isCollisionShapeFullBlock(level, anchor.block())) {
            candidates.computeIfAbsent(at, ignored -> new ArrayList<>())
                .add(new Candidate(at, anchor, chart, Set.of(), true));
        }
    }

    private static boolean compatible(Candidate first, Candidate second) {
        BlockPos at = first.at();
        BlockPos other = second.at();
        return !first.at().equals(second.at()) && !second.blocks().contains(at)
            && !second.blocks().contains(at.above()) && !second.blocks().contains(at.above(2))
            && !first.blocks().contains(other) && !first.blocks().contains(other.above())
            && !first.blocks().contains(other.above(2));
    }

    private static boolean compatible(Candidate candidate, Set<BlockPos> reservedBlocks, Set<BlockPos> reservedAir) {
        BlockPos at = candidate.at();
        if (reservedBlocks.contains(at) || reservedBlocks.contains(at.above())
                || reservedBlocks.contains(at.above(2))) {
            return false;
        }
        for (BlockPos block : candidate.blocks()) {
            if (reservedAir.contains(block)) {
                return false;
            }
        }
        return true;
    }

    private static boolean pathFits(Candidate next, Candidate previous, Map<Candidate, Candidate> parent) {
        for (Candidate at = previous; at != null; at = parent.get(at)) {
            if (next.at().distManhattan(at.at()) <= 15 && !compatible(next, at)) {
                return false;
            }
        }
        return true;
    }

    private static List<Candidate> route(ServerLevel level, Map<BlockPos, List<Candidate>> candidates,
            Map<BlockPos, Candidate> selected, Set<BlockPos> goals, Set<BlockPos> reservedBlocks,
            Set<BlockPos> reservedAir, boolean allowLadders) {
        Map<RouteKey, Integer> distance = new HashMap<>();
        Map<Candidate, Candidate> parent = new HashMap<>();
        var open = new PriorityQueue<>(Comparator.comparingInt(Step::cost)
            .thenComparing(step -> step.candidate().at()).thenComparing(step -> step.candidate().anchor()));
        for (Candidate source : selected.values()) {
            open.add(new Step(source, 0));
            distance.put(new RouteKey(source), 0);
        }
        while (!open.isEmpty()) {
            Step step = open.remove();
            Candidate candidate = step.candidate();
            if (step.cost() != distance.get(new RouteKey(candidate))) {
                continue;
            }
            if (goals.contains(candidate.at())) {
                List<Candidate> path = new ArrayList<>();
                for (Candidate at = candidate; at != null; at = parent.get(at)) {
                    path.add(at);
                }
                java.util.Collections.reverse(path);
                return path;
            }
            List<BlockPos> nextCells = neighbors(candidate.at());
            if (allowLadders && candidate.ladder()) {
                nextCells.add(candidate.at().above());
                nextCells.add(candidate.at().below());
            }
            for (BlockPos next : nextCells) {
                boolean slope = next.getY() != candidate.at().getY();
                boolean vertical = next.getX() == candidate.at().getX() && next.getZ() == candidate.at().getZ();
                if (selected.containsKey(next) || !candidates.containsKey(next)) {
                    continue;
                }
                if (slope && !clear(level, (next.getY() < candidate.at().getY() ? next : candidate.at()).above(2))) {
                    continue;
                }
                for (Candidate following : candidates.get(next)) {
                    if ((!allowLadders && following.ladder()) || (vertical && !following.ladder())) {
                        continue;
                    }
                    int cost = step.cost() + (vertical ? 25 : slope ? 5 : 1) + (following.ladder() ? 10 : 0);
                    RouteKey key = new RouteKey(following);
                    if (cost >= distance.getOrDefault(key, Integer.MAX_VALUE)
                            || !compatible(following, reservedBlocks, reservedAir)
                            || !pathFits(following, candidate, parent)) {
                        continue;
                    }
                    distance.put(key, cost);
                    parent.put(following, candidate);
                    open.add(new Step(following, cost));
                    // Only the cheapest feasible attachment at this stance is needed for ordinary deck paths.
                    if (!allowLadders) {
                        break;
                    }
                }
            }
        }
        return List.of();
    }

    private static Street braced(ServerLevel level, BlockPos at, Street road, Set<BlockPos> occupied,
            Set<BlockPos> air) {
        SurfaceCell anchor = road.anchor();
        if (!anchor.face().getAxis().isHorizontal() || road.pattern().isEmpty() || road.pattern().equals(LADDER)) {
            return road;
        }
        int depth = Math.abs(at.getX() - anchor.x()) + Math.abs(at.getZ() - anchor.z());
        int drop = Math.min(3, depth);
        SurfaceCell lower = new SurfaceCell(anchor.block().below(drop), anchor.face());
        if (drop == 0 || !lower.exposed(level)
                || !level.getBlockState(lower.block()).isCollisionShapeFullBlock(level, lower.block())) {
            return road;
        }
        for (int step = 1; step <= drop; step++) {
            BlockPos block = lower.block().relative(anchor.face(), step).above(step - 1);
            if (occupied.contains(block) || occupied.contains(block.above()) || air.contains(block)
                    || air.contains(block.above()) || !clear(level, block) || !clear(level, block.above())) {
                return road;
            }
        }
        return new Street(anchor, road.pattern(), road.parent(), Set.of(anchor, lower));
    }

    /** Search one graph across the charts. The selected paths join frontage components. */
    public static SurfaceRoads plan(ServerLevel level, SurfaceAtlas atlas, Set<Cell> floorRoads,
            Set<SurfaceCell> surfaces, List<Lot> lots) {
        Map<BlockPos, List<Candidate>> candidates = new HashMap<>();
        Set<BlockPos> occupied = new HashSet<>();
        Set<BlockPos> walkOccupied = new HashSet<>();
        for (Lot lot : lots) {
            var box = lot.box();
            int bottom = lot.normal() == Direction.UP ? lot.anchors().stream().mapToInt(anchor ->
                anchor.block().getY() + 1).min().orElse(box.minY()) : box.minY();
            BlockPos.betweenClosedStream(box.minX(), bottom, box.minZ(), box.maxX(), box.maxY(), box.maxZ())
                .map(BlockPos::immutable).forEach(occupied::add);
            var extent = SurfaceAtlas.extent(lot.anchors(), lot.normal());
            BlockPos.betweenClosedStream(extent.minX(), extent.minY(), extent.minZ(),
                extent.maxX(), extent.maxY(), extent.maxZ()).map(BlockPos::immutable).forEach(walkOccupied::add);
        }
        for (Cell cell : floorRoads) {
            BlockPos at = stance(level, surfaces, cell);
            offer(level, candidates, occupied, walkOccupied, at, new SurfaceCell(at.below(), Direction.UP), -1);
        }
        Map<SurfaceCell, Integer> owners = new HashMap<>();
        for (int i = 0; i < atlas.charts().size(); i++) {
            for (SurfaceCell anchor : atlas.charts().get(i).surfaces()) {
                owners.put(anchor, i);
            }
        }
        Map<Cell, SurfaceCell> floor = new HashMap<>();
        surfaces.stream().filter(anchor -> anchor.face() == Direction.UP).sorted()
            .forEach(anchor -> floor.putIfAbsent(anchor.column(), anchor));
        Map<Cell, BlockPos> floorStances = new HashMap<>();
        floor.forEach((cell, anchor) -> floorStances.put(cell, anchor.block().above()));
        Map<Cell, Integer> raised = StreetPaths.raisedHeights(floorStances);
        for (SurfaceCell anchor : surfaces.stream().sorted().toList()) {
            int chart = owners.getOrDefault(anchor, -2);
            if (anchor.face() == Direction.UP) {
                offer(level, candidates, occupied, walkOccupied, anchor.block().above(), anchor, chart);
                // A floor can meet a higher chart at a riser. Offer supported treads on the lower
                // side, with enough run to climb to the higher chart in individual walking steps.
                if (anchor.equals(floor.get(anchor.column()))) {
                    int rise = raised.get(anchor.column()) - anchor.block().getY() - 1;
                    for (int lift = 1; lift <= rise; lift++) {
                        offer(level, candidates, occupied, walkOccupied, anchor.block().above(lift + 1), anchor, chart);
                    }
                }
            } else if (anchor.face() == Direction.DOWN) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    for (int depth = 1; depth <= 3; depth++) {
                        BlockPos at = anchor.block().relative(side, depth).below(5);
                        offer(level, candidates, occupied, walkOccupied, at, anchor, chart);
                    }
                }
            } else {
                offerLadder(level, candidates, walkOccupied, anchor, chart);
                for (int depth = 1; depth <= 10; depth++) {
                    BlockPos at = anchor.block().relative(anchor.face(), depth).above(2);
                    offer(level, candidates, occupied, walkOccupied, at, anchor, chart);
                    offer(level, candidates, occupied, walkOccupied, at.below(), anchor, chart);
                }
            }
        }
        Map<BlockPos, Candidate> selected = new HashMap<>();
        Map<BlockPos, Street> roads = new HashMap<>();
        Set<BlockPos> reservedBlocks = new HashSet<>();
        Set<BlockPos> reservedAir = new HashSet<>();
        Set<BlockPos> targets = new HashSet<>();
        for (Lot lot : lots) {
            BlockPos frontage = frontage(level, surfaces, lot);
            if (candidates.containsKey(frontage)) {
                targets.add(frontage);
            }
        }
        candidates.values().forEach(options -> options.sort(Comparator.comparingInt((Candidate candidate) ->
            candidate.blocks().size()).thenComparing(Candidate::anchor)));
        while (!targets.isEmpty()) {
            if (selected.isEmpty()) {
                Candidate seed = candidates.values().stream().flatMap(List::stream)
                    .filter(candidate -> candidate.anchor().face() == Direction.UP && Footing.withFeetAt(level, candidate.at()))
                    .min(Comparator.comparingInt((Candidate candidate) -> floorRoads.contains(
                        new Cell(candidate.at().getX(), candidate.at().getZ())) ? 0 : 1)
                        .thenComparing(Candidate::at)).orElseGet(() ->
                        candidates.get(targets.stream().min(BlockPos::compareTo).orElseThrow()).getFirst());
                selected.put(seed.at(), seed);
                roads.put(seed.at(), new Street(seed.anchor(), seed.anchor().face() == Direction.UP ? ""
                    : seed.anchor().face() == Direction.DOWN ? "ceiling" : "wall", seed.at()));
                reservedBlocks.addAll(seed.blocks());
                reservedAir.addAll(seed.clearance());
            }
            targets.removeAll(selected.keySet());
            if (targets.isEmpty()) {
                break;
            }
            List<Candidate> path = route(level, candidates, selected, targets, reservedBlocks, reservedAir, false);
            if (path.isEmpty() && selected.values().stream().noneMatch(candidate ->
                    candidate.anchor().face().getAxis().isHorizontal())) {
                path = route(level, candidates, selected, targets, reservedBlocks, reservedAir, true);
            }
            if (path.isEmpty()) {
                BlockPos at = targets.stream().min(BlockPos::compareTo).orElseThrow();
                Candidate seed = candidates.get(at).stream()
                    .filter(candidate -> compatible(candidate, reservedBlocks, reservedAir)).findFirst().orElse(null);
                if (seed == null) {
                    targets.remove(at);
                    continue;
                }
                selected.put(at, seed);
                roads.put(at, new Street(seed.anchor(), seed.anchor().face() == Direction.UP
                    ? (at.equals(seed.anchor().block().above()) ? "" : "floor_stair")
                    : seed.anchor().face() == Direction.DOWN ? "ceiling" : "wall", at));
                reservedBlocks.addAll(seed.blocks());
                reservedAir.addAll(seed.clearance());
                continue;
            }
            Candidate before = path.getFirst();
            for (Candidate candidate : path.subList(1, path.size())) {
                BlockPos at = candidate.at();
                Direction face = candidate.anchor().face();
                String pattern = candidate.ladder() ? LADDER : face == Direction.UP
                    ? (at.equals(candidate.anchor().block().above()) ? "" : "floor_stair")
                    : face == Direction.DOWN ? "ceiling"
                    : at.getY() != before.at().getY() ? "stair" : "wall";
                if (!candidate.ladder() && face != Direction.UP && candidate.chart() != before.chart()) {
                    pattern = face == Direction.DOWN || before.anchor().face() == Direction.DOWN
                        ? "ceiling_transition" : "cliff_transition";
                }
                selected.put(at, candidate);
                roads.put(at, new Street(candidate.anchor(), pattern, before.at()));
                reservedBlocks.addAll(candidate.blocks());
                reservedAir.addAll(candidate.clearance());
                before = candidate;
            }
        }
        roads.replaceAll((at, road) -> braced(level, at, road, occupied, reservedAir));
        return new SurfaceRoads(roads);
    }

    // The painted floor by column, for the set stance was last asked about on this thread: planning a district
    // asks it for every cell of every lot it tries, and a scan of the whole set each time stalls the server.
    private static final ThreadLocal<Map.Entry<Set<SurfaceCell>, Map<Cell, SurfaceCell>>> FLOOR_BY_COLUMN =
        new ThreadLocal<>();

    private static Optional<SurfaceCell> floorAt(Set<SurfaceCell> surfaces, Cell cell) {
        var cached = FLOOR_BY_COLUMN.get();
        Map<Cell, SurfaceCell> index;
        if (cached != null && cached.getKey() == surfaces) {
            index = cached.getValue();
        } else {
            index = new HashMap<>();
            for (SurfaceCell surface : surfaces) {
                if (surface.face() == Direction.UP) {
                    index.merge(surface.column(), surface, (one, other) -> one.compareTo(other) <= 0 ? one : other);
                }
            }
            FLOOR_BY_COLUMN.set(Map.entry(surfaces, index));
        }
        SurfaceCell own = index.get(cell);
        // A set changed since it was indexed is read afresh.
        if (own != null && !surfaces.contains(own)) {
            FLOOR_BY_COLUMN.remove();
            return floorAt(surfaces, cell);
        }
        return Optional.ofNullable(own);
    }

    /** Keep the painted floor if it still supports weight; find nearby footing for connections and changed ground. */
    public static BlockPos stance(ServerLevel level, Set<SurfaceCell> surfaces, Cell cell) {
        var anchor = floorAt(surfaces, cell).or(() -> surfaces.stream().filter(surface -> surface.face() == Direction.UP)
            .min(java.util.Comparator.comparingInt((SurfaceCell surface) -> surface.column().distance(cell))
                .thenComparing(java.util.Comparator.naturalOrder())));
        if (anchor.isEmpty()) {
            return StreetPaths.stance(level, cell);
        }
        BlockPos at = new BlockPos(cell.x(), anchor.get().block().getY() + 1, cell.z());
        if (anchor.get().column().equals(cell) && Footing.holdsAbove(level, at.below())) {
            return at;
        }
        for (int distance = 0; distance <= SiteGround.MAX_FOUNDATION; distance++) {
            for (int offset : new int[]{-distance, distance}) {
                BlockPos candidate = at.offset(0, offset, 0);
                if (Footing.withFeetAt(level, candidate)) {
                    return candidate;
                }
            }
        }
        return at;
    }
}
