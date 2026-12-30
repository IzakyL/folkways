package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.GameBounds;
import io.github.izakyl.folkways.core.build.district.District;
import io.github.izakyl.folkways.core.build.district.DistrictKind;
import io.github.izakyl.folkways.core.build.district.DistrictGroundwork;
import io.github.izakyl.folkways.core.build.district.DistrictLayout;
import io.github.izakyl.folkways.core.build.district.DistrictKinds;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Lot;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Rect;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.build.district.FieldFence;
import io.github.izakyl.folkways.core.build.district.DistrictStrands;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.SiteGround;
import io.github.izakyl.folkways.core.build.district.SurfaceAtlas;
import io.github.izakyl.folkways.core.build.district.SurfaceCell;
import io.github.izakyl.folkways.core.build.district.SurfaceRoads;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.world.api.Footing;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class DistrictGrowth {

    private static final Logger LOGGER = LoggerFactory.getLogger(DistrictGrowth.class);
    private final Map<Attempt, Set<BlockPos>> drawing = new HashMap<>();
    private final Set<String> failed = new HashSet<>();
    private final Map<String, String> refusals = new HashMap<>();
    private final Set<String> split = new HashSet<>();
    private final boolean print;
    private final boolean maintenance;
    private final Consumer<String> report;
    private boolean active = true;

    private record Attempt(UUID district, ResourceLocation pattern, Hint hint, Direction facing) {
    }

    private record Road(Pattern pattern, BlockPos ground, boolean crossing, int grade) {
    }

    private DistrictGrowth(boolean print, boolean maintenance, Consumer<String> report) {
        this.print = print;
        this.maintenance = maintenance;
        this.report = report;
    }

    public static void generate(ServerLevel level, Colony colony, District district, boolean print,
            boolean maintenance, Consumer<String> report) {
        colony.service(BuildContent.ID, BuildPresence.class).ifPresent(presence -> {
            Set<UUID> orders = district.filed().values().stream().map(District.Filing::order)
                .collect(java.util.stream.Collectors.toSet());
            orders.removeAll(BuildPresence.outstandingDistrictOrders(colony, orders));
            Buildings.all(colony).forEach(building -> orders.remove(building.id()));
            orders.forEach(order -> Districts.unfile(colony, order));
            DistrictGrowth run = new DistrictGrowth(print, maintenance, report);
            DistrictGrowth previous = presence.generations.put(district.id(), run);
            if (previous != null) {
                previous.active = false;
            }
            run.advance(level, colony, presence, district);
        });
    }

    public static void stop(Colony colony, UUID id) {
        colony.service(BuildContent.ID, BuildPresence.class).ifPresent(presence -> {
            DistrictGrowth run = presence.generations.remove(id);
            if (run != null) {
                run.active = false;
            }
        });
    }

    public static boolean generating(Colony colony, UUID id) {
        return colony.service(BuildContent.ID, BuildPresence.class)
            .map(presence -> presence.generations.containsKey(id)).orElse(false);
    }

    private void advance(ServerLevel level, Colony colony, BuildPresence presence, District district) {
        if (!active) {
            return;
        }
        District current = Districts.all(colony).stream().filter(record -> record.id().equals(district.id()))
            .findFirst().orElse(null);
        if (current != null && current.cells().equals(district.cells()) && current.plan().equals(district.plan())) {
            var kind = DistrictKinds.find(current.kind()).orElse(null);
            if (kind != null && !DistrictGroundwork.groundwork(kind) && (kind.field() == null || FieldFence.fenced(kind))) {
                try {
                    if (kind.field() == null) {
                        grow(level, colony, presence, current, kind);
                    } else {
                        fence(level, colony, presence, current, kind);
                    }
                    return;
                } catch (RuntimeException failure) {
                    LOGGER.warn("District {} could not generate", district.id(), failure);
                    report.accept("drawing_failed");
                }
            }
        }
        presence.generations.remove(district.id(), this);
    }

    private void failed(Attempt attempt, District district, String lotKey,
            String reason) {
        LOGGER.debug("District {} {} failed: {}", district.id(), lotKey, reason);
        if (lotKey.isEmpty()) {
            drawing.getOrDefault(attempt, Set.of()).forEach(at ->
                failed.add(streetKey(column(at), attempt.pattern())));
        } else {
            failed.add(lotKey);
        }
        report.accept(reason);
    }

    private void blocked(String key, String reason) {
        if (failed.add(key)) {
            report.accept(reason);
        }
    }

    private Set<Cell> unavailable(ServerLevel level, BuildPresence presence, District district) {
        Set<Cell> result = presence.districtOrders(level);
        drawing.forEach((attempt, cells) -> {
            if (attempt.district().equals(district.id())) {
                cells.stream().map(DistrictGrowth::column).forEach(result::add);
            }
        });
        return result;
    }

    private Set<BlockPos> unavailablePositions(ServerLevel level, BuildPresence presence, District district) {
        Set<BlockPos> result = presence.districtOrderPositions(level);
        drawing.forEach((attempt, cells) -> {
            if (attempt.district().equals(district.id())) {
                result.addAll(cells);
            }
        });
        return result;
    }

    private static Cell column(BlockPos at) {
        return new Cell(at.getX(), at.getZ());
    }

    private boolean canDraw() {
        return drawing.isEmpty();
    }

    private void grow(ServerLevel level, Colony colony, BuildPresence presence, District district, DistrictKind kind) {
        if (strands(level, colony, presence, district, kind)) {
            return;
        }
        if (street(level, colony, presence, district, kind)) {
            return;
        }
        if (mountedStreet(level, colony, presence, district, kind)) {
            return;
        }
        Map<Cell, Integer> distance = distances(level, colony, district);
        var lots = district.plan().lots().stream()
            .sorted(Comparator.comparingInt((Lot lot) -> layoutOrder(kind, lot.role()))
                .thenComparingInt(lot -> distance.getOrDefault(lot.frontage(), Integer.MAX_VALUE))
                .thenComparing(Lot::entry)).toList();
        Set<Cell> unavailable = unavailable(level, presence, district);
        for (Lot lot : lots) {
            if (!canDraw()) {
                return;
            }
            if (lot.role().isEmpty() || district.filed().containsKey(lotKey(lot))
                    || failed.contains(lotKey(lot))) {
                continue;
            }
            String blocked = "";
            if (lot.normal() == Direction.UP && lot.rect().cells().anyMatch(unavailable::contains)
                    && !district.filed().containsKey(lotKey(lot) + ":terrace")) {
                blocked = "occupied";
            } else if (!suitable(level, district, lot)) {
                blocked = lot.normal() == Direction.UP && lot.rect().cells().anyMatch(cell ->
                    Districts.occupied(level, cell, Districts.stance(level, lot.anchors(), cell)))
                    ? "occupied" : "unsuitable";
            }
            // Printing needs no resident or walkable frontage; only the drawing must fit the lot.
            if (!blocked.isEmpty()) {
                blocked(lotKey(lot), blocked);
                continue;
            }
            BlockPos frontage = frontage(level, district, lot);
            Set<UUID> after = print ? Set.of() : streetOrders(colony, district, frontage);
            String style = style(district);
            var variant = DistrictLayout.role(kind, lot, lot.role(), style);
            if (variant == null) {
                blocked(lotKey(lot), "pattern_does_not_fit");
                continue;
            }
            var pattern = Patterns.find(variant.template()).orElseThrow();
            if (lot.normal() != Direction.UP) {
                var box = lot.box();
                BlockPos low = new BlockPos(box.minX(), box.minY(), box.minZ());
                BlockPos high = new BlockPos(box.maxX(), box.minY(), box.maxZ());
                List<BlockPos> ground = BlockPos.betweenClosedStream(low, high).map(BlockPos::immutable).toList();
                if (ground.stream().anyMatch(unavailablePositions(level, presence, district)::contains)) {
                    blocked(lotKey(lot), "occupied");
                    continue;
                }
                Direction facing = lot.normal().getAxis().isHorizontal() ? lot.normal().getOpposite()
                    : lot.facing().getOpposite();
                if (submit(level, colony, presence, district, pattern, new Hint.Zone(low, high), facing,
                        ground, lot.role(), () -> suitable(level, district, lot), lot.normal(), lot.anchors(), lotKey(lot),
                        frontage, after, variant.knobs(), Map.of())) {
                    return;
                }
                continue;
            }
            List<BlockPos> ground = lotGround(lot);
            Rect site = site(lot, pattern, lot.local() ? kind.mountedLots() : kind.lots());
            Grade grade = null;
            if (ground.stream().mapToInt(BlockPos::getY).max().orElseThrow()
                    - ground.stream().mapToInt(BlockPos::getY).min().orElseThrow() > SiteGround.MAX_SLOPE) {
                Grade pad = grade(lot, pattern, site, ground);
                if (!graded(level, pad) && !district.filed().containsKey(lotKey(lot) + ":terrace")) {
                    Pattern grading = DistrictLayout.pattern(kind, kind.gradingPattern());
                    BlockPos low = ground.stream().reduce(GameBounds::min).orElseThrow();
                    BlockPos high = ground.stream().reduce(GameBounds::max).orElseThrow();
                    if (grading != null && submit(level, colony, presence, district, grading,
                            new Hint.Zone(low.atY(Math.min(low.getY(), pad.level())), high.atY(pad.level())),
                            lot.facing(), ground, "terrace", () -> !graded(level, pad), Direction.UP, lot.anchors(),
                            lotKey(lot) + ":terrace", frontage, after, pad.margins(lot.rect()), Map.of())) {
                        return;
                    }
                    blocked(lotKey(lot), "pattern_does_not_fit");
                    continue;
                }
                grade = pad;
                ground = ground.stream().map(at -> pad.covers(at) ? at.atY(pad.level()) : at).toList();
            }
            List<BlockPos> under = ground.stream().filter(at -> site.x() <= at.getX() && at.getX() < site.x() + site.width()
                && site.z() <= at.getZ() && at.getZ() < site.z() + site.depth()).toList();
            BlockPos min = under.stream().reduce(GameBounds::min).orElseThrow();
            BlockPos max = under.stream().reduce(GameBounds::max).orElseThrow();
            Direction facing = lot.facing();
            for (int turn = 0; turn < pattern.footprint().orElseThrow().turns(); turn++) {
                facing = facing.getClockWise();
            }
            if (submit(level, colony, presence, district, pattern, new Hint.Zone(min, max), facing,
                    ground, lot.role(), () -> suitable(level, district, lot)
                        && style.equals(style(district)),
                    Direction.UP, lot.anchors(), lotKey(lot), frontage,
                    withTerrace(district, lot, after), variant.knobs(),
                    grade == null ? Map.of() : grade.columns())) {
                return;
            }
        }
        for (var entry : district.atlas().roads().streets().entrySet()) {
            String key = "road:" + entry.getKey().asLong();
            if (!entry.getValue().pattern().isEmpty() && !district.filed().containsKey(key)) {
                blocked(key, "unreachable");
            }
        }
        presence.generations.remove(district.id(), this);
    }

    /**
     * A field's fence: first a gate where the edge meets a road, then the lines of rail between, each line one
     * order. Only what is not standing yet is ordered, so a fence that was cut or grew is mended where it changed.
     */
    private void fence(ServerLevel level, Colony colony, BuildPresence presence, District district, DistrictKind kind) {
        Pattern rail = pattern(kind, kind.fence());
        if (rail == null) {
            presence.generations.remove(district.id(), this);
            return;
        }
        Set<Cell> ring = FieldFence.ring(district);
        Pattern gate = pattern(kind, kind.crossings().getOrDefault("street", ""));
        List<FieldFence.Gate> gates = gate == null || ring.isEmpty() ? List.of()
            : FieldFence.gates(level, colony, district);
        Set<Cell> unavailable = unavailable(level, presence, district);
        Map<Cell, BlockPos> stances = new HashMap<>();
        java.util.function.Function<Cell, BlockPos> ground = cell -> stances.computeIfAbsent(cell,
            key -> district.stance(level, key));
        Set<Cell> gateways = new HashSet<>();
        for (FieldFence.Gate opening : gates) {
            gateways.addAll(opening.cells());
            String key = "gate:" + opening.at().x() + ":" + opening.at().z();
            List<BlockPos> cells = opening.cells().stream().map(ground).toList();
            if (outstanding(colony, district, key) || failed.contains(key)
                    || opening.cells().stream().anyMatch(unavailable::contains)
                    || opening.cells().stream().anyMatch(cell -> !level.hasChunkAt(cell.x(), cell.z()))) {
                continue;
            }
            DistrictApproach.Route found = DistrictApproach.fieldGate(level, colony, district, opening);
            // Paving stops short of ground another district's work already holds: that work is laid first, and
            // a way still being built is road enough to reach.
            List<BlockPos> clear = new ArrayList<>();
            for (BlockPos at : found.path()) {
                if (unavailable.contains(column(at))) {
                    break;
                }
                clear.add(at);
            }
            DistrictApproach.Route approach = new DistrictApproach.Route(List.copyOf(clear), found.street());
            BooleanSupplier missing = () -> !FieldFence.gated(level, cells) || !approach.paved(level);
            if (!missing.getAsBoolean()) {
                continue;
            }
            if (!canDraw()) {
                return;
            }
            List<BlockPos> work = new ArrayList<>(cells);
            work.addAll(approach.path());
            if (submit(level, colony, presence, district, gate, new Hint.Path(cells), Direction.NORTH, work,
                    "fence_gate", missing, Direction.UP, Set.of(), key, approach.street(),
                    Set.of())) {
                return;
            }
        }
        Set<Cell> open = new HashSet<>();
        for (Cell cell : ring) {
            if (!gateways.contains(cell) && !unavailable.contains(cell) && level.hasChunkAt(cell.x(), cell.z())
                    && !FieldFence.railed(level, ground.apply(cell))) {
                open.add(cell);
            }
        }
        for (List<Cell> run : FieldFence.runs(open)) {
            String key = "fence:" + run.get(0).x() + ":" + run.get(0).z();
            if (outstanding(colony, district, key) || failed.contains(key)) {
                continue;
            }
            if (!canDraw()) {
                return;
            }
            List<BlockPos> cells = run.stream().map(ground).toList();
            Hint hint = cells.size() > 1 ? new Hint.Path(cells) : new Hint.Zone(cells.get(0), cells.get(0));
            if (submit(level, colony, presence, district, rail, hint, Direction.NORTH, cells, "fence",
                    () -> cells.stream().noneMatch(at -> FieldFence.railed(level, at)), Direction.UP, Set.of(), key,
                    cells.get(0), Set.of())) {
                return;
            }
        }
        presence.generations.remove(district.id(), this);
    }

    private static boolean outstanding(Colony colony, District district, String key) {
        District.Filing filing = district.filed().get(key);
        return filing != null && !BuildPresence.outstandingDistrictOrders(colony, Set.of(filing.order())).isEmpty();
    }

    private static List<BlockPos> lotGround(Lot lot) {
        return lot.anchors().stream().map(anchor -> anchor.block().above()).sorted().toList();
    }

    /**
     * Where a building stands on a lot that is too steep to build on as it lies: a level pad just larger than the
     * building's smallest footprint, at the median height of the ground under it, so the grading cuts as much as
     * it fills and blends both back into the ground around. {@code level} is the height of the first clear cell.
     */
    record Grade(Rect pad, int level) {

        boolean covers(BlockPos at) {
            return pad.x() <= at.getX() && at.getX() < pad.x() + pad.width()
                && pad.z() <= at.getZ() && at.getZ() < pad.z() + pad.depth();
        }

        Map<Cell, Integer> columns() {
            Map<Cell, Integer> result = new HashMap<>();
            pad.cells().forEach(cell -> result.put(cell, level));
            return Map.copyOf(result);
        }

        /** How far the pad stands in from each side of the lot, as the grading pattern's knobs. */
        CompoundTag margins(Rect lot) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("west", pad.x() - lot.x());
            tag.putInt("east", lot.x() + lot.width() - pad.x() - pad.width());
            tag.putInt("north", pad.z() - lot.z());
            tag.putInt("south", lot.z() + lot.depth() - pad.z() - pad.depth());
            return tag;
        }
    }

    static Grade grade(Lot lot, Pattern pattern, Rect site, List<BlockPos> ground) {
        var foot = pattern.footprint().orElseThrow();
        boolean sideways = lot.facing().getAxis() == Direction.Axis.X;
        // The smallest footprint leaves two cells about the building; the pad keeps one of them as an apron.
        int lateral = Math.max(1, foot.width().min() - 2);
        int along = Math.max(1, foot.depth().min() - 2);
        int width = Math.min(site.width(), sideways ? along : lateral);
        int depth = Math.min(site.depth(), sideways ? lateral : along);
        Rect pad = new Rect(site.x() + (site.width() - width) / 2, site.z() + (site.depth() - depth) / 2,
            width, depth);
        List<Integer> heights = ground.stream().filter(at -> pad.x() <= at.getX() && at.getX() < pad.x() + width
            && pad.z() <= at.getZ() && at.getZ() < pad.z() + depth).map(BlockPos::getY).sorted().toList();
        int level = heights.isEmpty() ? ground.get(0).getY() : heights.get((heights.size() - 1) / 2);
        return new Grade(pad, level);
    }

    private static boolean graded(ServerLevel level, Grade grade) {
        // Read at the pad itself rather than from the sky, so a floor under a roof or overhang is seen too.
        return grade.pad().cells().allMatch(cell -> {
            BlockPos at = new BlockPos(cell.x(), grade.level(), cell.z());
            return Footing.holdsAbove(level, at.below()) && level.getBlockState(at).getCollisionShape(level, at).isEmpty();
        });
    }

    /**
     * The part of a lot its building is drawn on. Where the district asks for irregularity, the building keeps to
     * a seeded share of its lot's spare room, so neighbours do not all stand at the same setback and spacing.
     */
    static Rect site(Lot lot, Pattern pattern, DistrictPlanner.Parameters parameters) {
        Rect rect = lot.rect();
        double irregularity = parameters.irregularity();
        if (irregularity <= 0 || pattern.footprint().isEmpty()) {
            return rect;
        }
        var foot = pattern.footprint().orElseThrow();
        boolean sideways = lot.facing().getAxis() == Direction.Axis.X;
        int lateral = sideways ? rect.depth() : rect.width();
        int along = sideways ? rect.width() : rect.depth();
        java.util.Random random = new java.util.Random(lot.seed() * 31 + 17);
        int narrower = (int) Math.round(Math.max(0, lateral - foot.width().min()) * irregularity * random.nextDouble());
        int shallower = (int) Math.round(Math.max(0, along - foot.depth().min()) * irregularity * random.nextDouble());
        int left = narrower == 0 ? 0 : random.nextInt(narrower + 1);
        int front = shallower == 0 ? 0 : random.nextInt(shallower + 1);
        int keptLateral = lateral - narrower;
        int keptAlong = along - shallower;
        // Left and front as seen from the street the lot faces.
        return switch (lot.facing()) {
            case NORTH -> new Rect(rect.x() + left, rect.z() + front, keptLateral, keptAlong);
            case SOUTH -> new Rect(rect.x() + narrower - left, rect.z() + shallower - front, keptLateral, keptAlong);
            case WEST -> new Rect(rect.x() + front, rect.z() + narrower - left, keptAlong, keptLateral);
            case EAST -> new Rect(rect.x() + shallower - front, rect.z() + left, keptAlong, keptLateral);
            default -> rect;
        };
    }

    public static Set<String> retained(ServerLevel level, Colony colony, District old, District district) {
        Set<String> keys = new HashSet<>();
        for (Lot lot : district.plan().lots()) {
            keys.add(lotKey(lot));
            keys.add(lotKey(lot) + ":terrace");
        }
        district.filed().forEach((key, filing) -> {
            if (filing.street().filter(at -> key.startsWith("road:")
                    ? district.atlas().roads().streets().containsKey(at)
                    : district.plan().roads().contains(column(at))).isPresent()) {
                keys.add(key);
            }
        });
        if (FieldFence.fenced(DistrictKinds.find(district.kind()).orElse(null))) {
            Map<String, List<Cell>> before = fencePieces(level, colony, old);
            Map<String, List<Cell>> after = fencePieces(level, colony, district);
            old.filed().keySet().stream().filter(key -> before.containsKey(key)
                && before.get(key).equals(after.get(key))).forEach(keys::add);
        }
        return keys;
    }

    private static Map<String, List<Cell>> fencePieces(ServerLevel level, Colony colony, District district) {
        Map<String, List<Cell>> pieces = new HashMap<>();
        Set<Cell> ring = new HashSet<>(FieldFence.ring(district));
        for (FieldFence.Gate gate : FieldFence.gates(level, colony, district)) {
            pieces.put("gate:" + gate.at().x() + ":" + gate.at().z(), gate.cells());
            ring.removeAll(gate.cells());
        }
        for (List<Cell> run : FieldFence.runs(ring)) {
            Cell first = run.get(0);
            pieces.put("fence:" + first.x() + ":" + first.z(), run);
        }
        return pieces;
    }

    public static String lotKey(Lot lot) {
        return lot.normal().getName() + ":" + lot.seed() + ":" + lot.anchors().stream().min(SurfaceCell::compareTo)
            .orElseThrow().block().asLong();
    }

    private static boolean suitable(ServerLevel level, District district, Lot lot) {
        if (lot.normal() == Direction.UP) {
            return Districts.suitable(level, lot.rect(), lot.anchors());
        }
        var box = lot.box();
        return BlockPos.betweenClosedStream(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())
            .allMatch(at -> level.hasChunkAt(at) && SiteGround.replaceable(level, at, false));
    }

    private static BlockPos frontage(ServerLevel level, District district, Lot lot) {
        if (!district.atlas().roads().streets().isEmpty()) {
            return SurfaceRoads.frontage(level, district.cells(), lot);
        }
        return district.filed().values().stream().flatMap(filing -> filing.street().stream())
            .filter(at -> column(at).equals(lot.frontage())).findFirst()
            .orElseGet(() -> district.stance(level, lot.frontage()));
    }

    private List<BlockPos> approachStarts(ServerLevel level, Colony colony, District district, Lot lot,
            BlockPos frontage) {
        Set<Cell> roads = Districts.roads(colony, level);
        Map<Cell, BlockPos> filed = new HashMap<>();
        for (District other : Districts.all(colony)) {
            if (other.dimension().equals(district.dimension())) {
                other.filed().values().stream().flatMap(filing -> filing.street().stream()).sorted()
                    .forEach(at -> filed.putIfAbsent(column(at), at));
            }
        }
        Set<Cell> area = lot.rect().cells().collect(java.util.stream.Collectors.toSet());
        List<BlockPos> starts = area.stream().map(cell -> cell.move(lot.facing()))
            .filter(cell -> !area.contains(cell) && roads.contains(cell))
            .sorted(Comparator.comparingInt((Cell cell) -> cell.distance(lot.frontage())).thenComparing(Cell::compareTo))
            .map(cell -> filed.getOrDefault(cell, cell.equals(lot.frontage()) ? frontage
                : district.stance(level, cell)))
            .filter(at -> !print || level.getFluidState(at).isEmpty()
                && (Footing.withFeetAt(level, at) || DistrictReach.onHalfStep(level, at))).toList();
        return starts;
    }

    private static Set<UUID> streetOrders(Colony colony, District district, BlockPos at) {
        return Districts.all(colony).stream().filter(other -> other.dimension().equals(district.dimension()))
            .flatMap(other -> other.filed().values().stream())
            .filter(filing -> filing.street().filter(at::equals).isPresent())
            .map(District.Filing::order).collect(java.util.stream.Collectors.toSet());
    }

    private static Set<UUID> withTerrace(District district, Lot lot, Set<UUID> after) {
        Set<UUID> result = new HashSet<>(after);
        var terrace = district.filed().get(lotKey(lot) + ":terrace");
        if (terrace != null) {
            result.add(terrace.order());
        }
        return result;
    }

    public static String lotState(ServerLevel level, Colony colony, District district, Lot lot) {
        District current = Districts.all(colony).stream().filter(other -> other.id().equals(district.id()))
            .findFirst().orElse(district);
        var presence = colony.service(BuildContent.ID, BuildPresence.class).orElse(null);
        var filed = current.filed().get(lotKey(lot));
        if (filed != null && presence != null && presence.openOrder(filed.order())) {
            if (!Districts.mayStart(level, colony, current, lot, Set.of())) {
                return "unreachable";
            }
            return presence.waitingForDependency(filed.order()) ? "waiting_street" : "filed";
        }
        if (lot.role().isEmpty()) {
            return "no_role";
        }
        if (lot.anchors().stream().anyMatch(anchor -> !level.hasChunkAt(anchor.block()))) {
            return "unsuitable";
        }
        int terrace = filed != null && current.filed().containsKey(lotKey(lot) + ":terrace")
            ? lot.anchors().stream().mapToInt(anchor -> anchor.block().getY() + 1).max().orElseThrow()
            : Integer.MIN_VALUE;
        boolean occupied = lot.normal() == Direction.UP ? lot.rect().cells().anyMatch(cell -> {
            BlockPos at = Districts.stance(level, lot.anchors(), cell);
            return Districts.occupied(level, cell, at.atY(Math.max(at.getY(), terrace)));
        })
            : !suitable(level, current, lot);
        if (occupied) {
            return filed == null ? "occupied" : "built";
        }
        return "not_filed";
    }

    private static int layoutOrder(DistrictKind kind, String role) {
        for (int i = 0; i < kind.layout().size(); i++) {
            var entry = kind.layout().get(i);
            if (entry.role().equals(role) || entry.weights().containsKey(role)) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }

    private boolean mountedStreet(ServerLevel level, Colony colony, BuildPresence presence, District district,
            DistrictKind kind) {
        SurfaceRoads network = district.atlas().roads();
        Set<BlockPos> reached = network.reachable(level);
        Set<BlockPos> unavailable = unavailablePositions(level, presence, district);
        for (var entry : network.streets().entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            BlockPos at = entry.getKey();
            var road = entry.getValue();
            String key = "road:" + at.asLong();
            if (road.pattern().isEmpty() || district.filed().containsKey(key) || failed.contains(key) || !canDraw()
                    || (print && unavailable.contains(at))) {
                continue;
            }
            BlockPos access = network.accesses(at).stream().filter(candidate -> !candidate.equals(at))
                .filter(candidate -> print ? !unavailable.contains(candidate) && reached.contains(candidate)
                    : DistrictReach.walkable(level, colony, candidate)).findFirst().orElse(null);
            if (access == null && !print) {
                access = network.accesses(at).stream().filter(candidate -> !candidate.equals(at))
                    .filter(candidate -> district.filed().containsKey("road:" + candidate.asLong())
                        || network.streets().containsKey(candidate)
                            && network.streets().get(candidate).pattern().isEmpty())
                    .findFirst().orElse(null);
            }
            if (access == null) {
                if (!road.parent().equals(at) && (print || !failed.contains("road:" + road.parent().asLong()))) {
                    continue;
                }
                access = road.parent();
            }
            BlockPos start = access;
            Pattern pattern = pattern(kind, kind.mountedStreet(road.pattern()));
            if (pattern != null && submit(level, colony, presence, district, pattern, new Hint.Zone(at, at),
                    Direction.SOUTH, List.of(at, start), "surface_street",
                    () -> !print || start.equals(at) || network.reachable(level).contains(start),
                    road.anchor().face(), road.supports(), key, start,
                    print ? Set.of() : streetOrders(colony, district, start))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A right of way whose pattern is drawn along a path grows a strand at a time: the band painted is read as centre
     * lines, each cut into pieces that the pattern draws whole, and a stretch over water or a gap goes to the kind's
     * bridge pattern. Each painted cell is filed as a street at the height the drawing leaves to stand on.
     */
    private boolean strands(ServerLevel level, Colony colony, BuildPresence presence, District district,
            DistrictKind kind) {
        // A district on walls and ceilings keeps its streets to the mounted network.
        if (!DistrictPaths.drawsPaths(kind) || !district.atlas().roads().streets().isEmpty()) {
            return false;
        }
        Pattern main = pattern(kind, DistrictPaths.way(kind));
        Pattern bridge = kind.bridge().isEmpty() ? null : pattern(kind, kind.bridge());
        if (main == null) {
            return false;
        }
        Set<Cell> unavailable = unavailable(level, presence, district);
        Map<Cell, Integer> distances = distances(level, colony, district);
        List<DistrictPaths.Piece> pieces = new ArrayList<>();
        for (var strand : strandsOf(colony, district, kind)) {
            pieces.addAll(DistrictPaths.pieces(level, colony, district, kind, main, bridge, strand, split::contains));
        }
        pieces.sort(Comparator.comparingInt((DistrictPaths.Piece piece) -> piece.owned().stream()
            .mapToInt(cell -> distances.getOrDefault(cell, Integer.MAX_VALUE)).min().orElse(Integer.MAX_VALUE))
            .thenComparing(DistrictPaths.Piece::key));
        Map<Cell, String> shares = DistrictPaths.shares(pieces);
        Set<Cell> crossed = kind.network() ? Set.of() : DistrictPaths.gates(colony, district, kind);
        // The houses beside a way are not its ground: a drawing reads each lot as the level ground it was laid on.
        Map<Cell, Integer> lots = new HashMap<>();
        for (District other : Districts.all(colony)) {
            if (other.dimension().equals(district.dimension())) {
                for (Lot lot : other.plan().lots()) {
                    if (lot.normal() == Direction.UP) {
                        lot.anchors().forEach(anchor -> lots.put(anchor.column(), anchor.block().getY() + 1));
                    }
                }
            }
        }
        lots.keySet().removeAll(DistrictPaths.band(colony, district, kind));
        for (var original : pieces) {
            var piece = DistrictPaths.recover(level, district, original, bridge, refusals.get(original.key()));
            if (!canDraw()) {
                return true;
            }
            if (piece.owned().stream().allMatch(cell -> district.filed().containsKey(streetKey(cell, main.id())))) {
                continue;
            }
            if (piece.pattern() == null || failed.contains(piece.key())) {
                LOGGER.debug("District {} piece {} skipped: no pattern or earlier refusal", district.id(), piece.key());
                continue;
            }
            var occupied = piece.owned().stream().filter(cell -> unavailable.contains(cell) && !crossed.contains(cell))
                .findFirst();
            if (occupied.isPresent()) {
                LOGGER.debug("District {} piece {} skipped: pending order at {}", district.id(), piece.key(),
                    occupied.get());
                continue;
            }
            Set<UUID> after = new HashSet<>();
            if (!print) {
                for (Cell cell : piece.owned()) {
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        Cell next = cell.move(side);
                        var filing = district.filed().get(streetKey(next, main.id()));
                        if (!piece.owned().contains(next) && filing != null) {
                            after.add(filing.order());
                        }
                    }
                }
            }
            CompoundTag given = new CompoundTag();
            int width = kind.layer() == DistrictKind.Layer.BASE
                ? Math.min(piece.width(), kind.lots().streetWidth()) : piece.width();
            piece.pattern().knobs().settings().stream()
                .filter(knob -> knob instanceof Schema.Setting.Count && knob.key().equals(kind.breadth()))
                .map(Schema.Setting.Count.class::cast).findFirst().ifPresent(count ->
                    given.putInt(count.key(), Math.max(count.min(), Math.min(count.max(), width))));
            for (String key : kind.fixed().getAllKeys()) {
                boolean items = piece.pattern().knobs().settings().stream().anyMatch(knob ->
                    knob instanceof Schema.Setting.Items && knob.key().equals(key));
                // A fixed material is written as its item id.
                given.put(key, items ? ItemSpec.of(PlatformIds.parse(kind.fixed().getString(key))).save()
                    : kind.fixed().get(key).copy());
            }
            if (!piece.pattern().id().equals(main.id())) {
                // A bridge is paved with what the way is: its knobs read the way's own.
                kind.bridgeKnobs().forEach((knob, from) -> {
                    if (district.knobs().contains(from)) {
                        given.put(knob, district.knobs().get(from).copy());
                    } else if (kind.fixed().contains(from)) {
                        given.put(knob, ItemSpec.of(PlatformIds.parse(kind.fixed().getString(from))).save());
                    }
                });
            }
            piece.knobs().getAllKeys().forEach(key -> given.put(key, piece.knobs().get(key).copy()));
            clips.put(piece.key(), DistrictPaths.keepOut(colony, district, kind, piece, shares));
            Set<SurfaceCell> crossings = piece.crossings().stream().map(cell -> new SurfaceCell(
                district.stance(level, cell).below(), Direction.UP))
                .collect(java.util.stream.Collectors.toSet());
            if (submit(level, colony, presence, district, piece.pattern(), new Hint.Path(piece.points()),
                    Direction.NORTH, piece.ground(), "strand", () -> true, Direction.UP, crossings, piece.key(),
                    piece.ground().get(0), after, given, lots)) {
                return true;
            }
        }
        return false;
    }

    private final Map<String, Set<Cell>> clips = new HashMap<>();
    private Set<Cell> strandsBand = Set.of();
    private List<DistrictStrands.Strand> strandsCache = List.of();

    private List<DistrictStrands.Strand> strandsOf(Colony colony,
            District district, DistrictKind kind) {
        Set<Cell> band = DistrictPaths.band(colony, district, kind);
        if (!band.equals(strandsBand)) {
            strandsCache = DistrictStrands.of(band);
            Pattern main = pattern(kind, DistrictPaths.way(kind));
            if (main != null) {
                strandsCache = DistrictPaths.mergeShortStrands(strandsCache, main);
            }
            strandsBand = band;
        }
        return strandsCache;
    }

    private boolean street(ServerLevel level, Colony colony, BuildPresence presence, District district,
            DistrictKind kind) {
        Set<Cell> roads = district.plan().roads();
        if (!district.atlas().roads().streets().isEmpty()) {
            // For a mounted district, only the physical floor layer can grow a ground road.
            // A projected chart connection in empty air has no pavement or access to construct.
            Set<Cell> floorRoads = district.atlas().roads().streets().entrySet().stream()
                .filter(entry -> entry.getValue().anchor().face() == Direction.UP
                    && entry.getValue().pattern().isEmpty())
                .map(entry -> new Cell(entry.getKey().getX(), entry.getKey().getZ()))
                .collect(java.util.stream.Collectors.toSet());
            roads = roads.stream().filter(floorRoads::contains).collect(java.util.stream.Collectors.toSet());
        }
        Map<Cell, SurfaceCell> floor = new HashMap<>();
        district.cells().stream().filter(anchor -> anchor.face() == Direction.UP).sorted()
            .forEach(anchor -> floor.putIfAbsent(anchor.column(), anchor));
        Map<Cell, BlockPos> grades = kind.network() && district.atlas().roads().streets().isEmpty()
            ? DistrictReach.grade(level, colony, district, roads) : Map.of();
        Map<Cell, Road> candidates = new HashMap<>();
        Set<Cell> unavailable = unavailable(level, presence, district);
        Set<Cell> drawnAlong = DistrictPaths.drawsPaths(kind) && district.atlas().roads().streets().isEmpty()
            ? DistrictPaths.band(district, kind) : Set.of();
        for (Cell cell : roads) {
            if (unavailable.contains(cell) || drawnAlong.contains(cell)) {
                continue;
            }
            road(level, district, kind, floor, grades, cell).ifPresent(road -> candidates.put(cell, road));
        }
        Map<Cell, Integer> distances = distances(level, colony, district);
        // A barrier is not part of the road network; its non-crossing stretches have only a geometric distance.
        var ordered = candidates.keySet().stream().sorted(Comparator
            .comparingInt((Cell cell) -> distances.getOrDefault(cell, Integer.MAX_VALUE))
            .thenComparing(cell -> cell)).toList();
        for (Cell first : ordered) {
            if (!canDraw()) {
                return true;
            }
            if (!candidates.containsKey(first)) {
                continue;
            }
            Road road = candidates.get(first);

            List<Cell> segment = new ArrayList<>();
            segment.add(first);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Cell next = first.move(direction);
                while (segment.size() < 24) {
                    Road following = candidates.get(next);
                    if (following == null || !following.pattern().id().equals(road.pattern().id())
                            || following.crossing() != road.crossing()
                            || following.grade() != road.grade()
                            || (road.grade() != 0 && following.ground().getY() != road.ground().getY())
                            || (road.crossing() && following.ground().getY() != road.ground().getY())) {
                        break;
                    }
                    segment.add(next);
                    next = next.move(direction);
                }
                if (segment.size() > 1) {
                    break;
                }
            }
            List<BlockPos> ground = segment.stream().map(cell -> candidates.get(cell).ground()).toList();
            BlockPos min = ground.stream().reduce(GameBounds::min).orElseThrow();
            BlockPos max = ground.stream().reduce(GameBounds::max).orElseThrow();
            Hint hint = new Hint.Zone(min, max);
            if (!road.pattern().accepts(hint) && ground.size() > 1) {
                hint = new Hint.Path(ground);
            }
            Map<Cell, Road> expected = new HashMap<>();
            segment.forEach(cell -> expected.put(cell, candidates.get(cell)));
            BlockPos start = road.ground().above(-road.grade());
            Set<UUID> after = new HashSet<>();
            if (!print && !DistrictReach.walkable(level, colony, start)) {
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    Cell neighbor = first.move(direction);
                    BlockPos adjacent = grades.getOrDefault(neighbor,
                        district.stance(level, neighbor));
                    Set<UUID> earlier = streetOrders(colony, district, adjacent);
                    if (!earlier.isEmpty()) {
                        start = adjacent;
                        after.addAll(earlier);
                        break;
                    }
                }
            }
            if (submit(level, colony, presence, district, road.pattern(), hint, Direction.NORTH, ground, "street",
                    () -> segment.stream().allMatch(cell ->
                        road(level, district, kind, floor, grades, cell).equals(Optional.of(expected.get(cell)))),
                    Direction.UP, road.grade() != 0 ? ground.stream()
                        .map(at -> new SurfaceCell(at.below(road.grade() + 1), Direction.UP))
                        .collect(java.util.stream.Collectors.toSet()) : Set.of(), "", start, after)) {
                return true;
            }
        }
        return false;
    }

    private Optional<Road> road(ServerLevel level, District district, DistrictKind kind,
            Map<Cell, SurfaceCell> floor, Map<Cell, BlockPos> grades, Cell cell) {
        String own = kind.layer() == DistrictKind.Layer.RIGHT_OF_WAY ? kind.pattern() : kind.streetPattern();
        // A crossing the other right of way draws as part of itself leaves this side its ordinary road.
        boolean crossing = district.plan().crossings().containsKey(cell)
            && !district.plan().crossings().get(cell).equals(DistrictKind.SELF);
        String written = crossing ? district.plan().crossings().get(cell) : own;
        var pattern = pattern(kind, written);
        // A street drawn along paths still grows cell by cell on a mounted floor, with the kind's floor street.
        if (pattern != null && !pattern.accepts(new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO))) {
            pattern = pattern(kind, kind.mountedStreet("floor_stair"));
        }
        if (pattern == null || !level.hasChunkAt(cell.x(), cell.z())) {
            return Optional.empty();
        }
        if (district.filed().containsKey(streetKey(cell, pattern.id()))
                || failed.contains(streetKey(cell, pattern.id()))) {
            return Optional.empty();
        }
        SurfaceCell anchor = floor.get(cell);
        BlockPos ground = Districts.stance(level, anchor == null ? district.cells() : Set.of(anchor), cell);
        if (!Districts.occupied(level, cell, ground)) {
            BlockPos graded = crossing || !pattern.id().getPath().equals("district_road")
                ? ground : grades.getOrDefault(cell, ground);
            int grade = graded.getY() - ground.getY();
            if (grade != 0 && (!SiteGround.foundationFits(level, graded.below(), Set.of(), false)
                    || BlockPos.betweenClosedStream(graded, ground.above(Math.max(grade, 0) + 2))
                        .anyMatch(at -> !SiteGround.replaceable(level, at, false)))) {
                return Optional.empty();
            }
            return Optional.of(new Road(pattern, graded, crossing, grade));
        }
        if (!crossing) {
            return Optional.empty();
        }
        Optional<BlockPos> previous = district.filed().values().stream().flatMap(filing -> filing.street().stream())
            .filter(at -> column(at).equals(cell)).findFirst();
        // A declared crossing may replace an earlier district-built barrier.
        if (previous.isPresent() || (kind.network() && Footing.withFeetAt(level, ground))) {
            return Optional.of(new Road(pattern, previous.orElse(ground), true, 0));
        }
        return Optional.empty();
    }

    private static String streetKey(Cell cell, ResourceLocation pattern) {
        return "street:" + cell.x() + ":" + cell.z() + ":" + pattern;
    }

    private Map<Cell, Integer> distances(ServerLevel level, Colony colony, District district) {
        Set<Cell> roads = district.plan().roads();
        var distance = new HashMap<Cell, Integer>();
        var queue = new ArrayDeque<Cell>();
        for (Cell road : print ? roads : DistrictReach.walkableRoads(level, colony, roads)) {
            distance.put(road, 0);
            queue.add(road);
        }
        while (!queue.isEmpty()) {
            Cell cell = queue.remove();
            int further = distance.get(cell) + 1;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Cell next = cell.move(direction);
                if (roads.contains(next) && distance.putIfAbsent(next, further) == null) {
                    queue.add(next);
                }
            }
        }
        return distance;
    }

    private static String style(District district) {
        String style = district.knobs().getString("style");
        ResourceLocation id = ResourceLocation.tryParse(style);
        return id == null ? style : id.getPath();
    }

    private static Pattern pattern(DistrictKind kind, String written) {
        if (written.isEmpty()) {
            return null;
        }
        var id = written.contains(":") ? ResourceLocation.tryParse(written)
            : PlatformIds.of(kind.patternNamespace(), written);
        return id == null ? null : Patterns.find(id).orElse(null);
    }

    private static Chosen settings(CompoundTag knobs, Pattern pattern, CompoundTag given) {
        CompoundTag settings = Chosen.defaults(pattern.knobs()).save();
        for (var knob : pattern.knobs().settings()) {
            if (knobs.contains(knob.key())) {
                settings.put(knob.key(), knobs.get(knob.key()).copy());
            } else if (knob instanceof Schema.Setting.Items items && !items.byDefault().isEmpty()
                    && items.byDefault().stream().allMatch(filter -> filter.kind() == ItemFilter.Kind.ITEM
                        && !BuiltInRegistries.ITEM.containsKey(filter.id()))) {
                // Optional integrations may provide the preferred material; choose an installed offered item
                // rather than filing an order with a material that this server cannot supply.
                pattern.face().offered(knob.key()).stream().map(option -> ResourceLocation.tryParse(option.key()))
                    .filter(id -> id != null && BuiltInRegistries.ITEM.containsKey(id)).findFirst()
                    .ifPresent(id -> settings.put(knob.key(), ItemSpec.of(id).save()));
            }
        }
        for (String key : given.getAllKeys()) {
            // Scalar variant ranges cannot override a material selector.
            if (pattern.knobs().find(key).orElse(null) instanceof Schema.Setting.Items
                    && !(given.get(key) instanceof CompoundTag)) {
                continue;
            }
            settings.put(key, given.get(key).copy());
        }
        return Chosen.normalize(pattern.knobs(), settings);
    }

    private boolean submit(ServerLevel level, Colony colony, BuildPresence presence, District district, Pattern pattern,
            Hint hint, Direction facing, List<BlockPos> ground, String role, BooleanSupplier vacant,
            Direction normal, Set<SurfaceCell> anchors, String lotKey, BlockPos start, Set<UUID> after) {
        return submit(level, colony, presence, district, pattern, hint, facing, ground, role, vacant, normal, anchors,
            lotKey, start, after, new CompoundTag(), Map.of());
    }

    private boolean submit(ServerLevel level, Colony colony, BuildPresence presence, District district, Pattern pattern,
            Hint hint, Direction facing, List<BlockPos> ground, String role, BooleanSupplier vacant,
            Direction normal, Set<SurfaceCell> anchors, String lotKey, BlockPos start, Set<UUID> after,
            CompoundTag given, Map<Cell, Integer> graded) {
        Attempt attempt = new Attempt(district.id(), pattern.id(), hint, facing);
        if (failed.contains(lotKey)) {
            return false;
        }
        drawing.put(attempt, role.equals("surface_street") ? Set.of(ground.get(0)) : Set.copyOf(ground));
        if (!pattern.accepts(hint)) {
            failed(attempt, district, lotKey, "pattern_does_not_fit");
            drawing.remove(attempt);
            return false;
        }
        try {
            Chosen chosen = settings(district.knobs(), pattern, given);
            Rounds.logged(Rounds.drawDistrict(level, pattern, hint, chosen, facing, ground, normal, anchors, graded,
                district.terrain()).thenCompose(result -> {
                // A strand's pieces never share cells; where one crosses another district's way, both are meant.
                boolean overlaps = !role.equals("strand")
                    && (!role.equals("surface_street") && normal == Direction.UP ? drawing.get(attempt).stream().map(DistrictGrowth::column)
                        .anyMatch(presence.districtOrders(level)::contains)
                    : drawing.get(attempt).stream().anyMatch(presence.districtOrderPositions(level)::contains));
                boolean followsTerrace = !role.equals("terrace")
                    && district.filed().containsKey(lotKey + ":terrace");
                if (Districts.all(colony).stream().noneMatch(current -> current.id().equals(district.id())
                        && active && current.cells().equals(district.cells()) && current.plan().equals(district.plan()))) {
                    return CompletableFuture.completedFuture(null);
                }
                if (!vacant.getAsBoolean() || (overlaps && !followsTerrace)) {
                    failed(attempt, district, lotKey, "occupied");
                    return CompletableFuture.completedFuture(null);
                }
                if (!(result instanceof Rounds.Once.Drafted drafted)) {
                    var refusal = (Rounds.Once.Refused) result;
                    LOGGER.debug("District {} pattern {} piece {} at {} refused {}: {}",
                        district.id(), pattern.id(), lotKey, hint.anchor(), refusal.key(), refusal.why());
                    if (role.equals("strand") && !refusals.containsKey(lotKey)) {
                        refusals.put(lotKey, refusal.key());
                    } else if (role.equals("strand") && !split.contains(lotKey)) {
                        split.add(lotKey);
                    } else {
                        LOGGER.warn("District {} pattern {} piece {} at {} refused {}: {}",
                            district.id(), pattern.id(), lotKey, hint.anchor(), refusal.key(), refusal.why());
                        failed(attempt, district, lotKey, "drawing_failed");
                    }
                    return CompletableFuture.completedFuture(null);
                }
                if (!drafted.blueprint().missing().isEmpty()) {
                    failed(attempt, district, lotKey, "missing_blocks");
                    return CompletableFuture.completedFuture(null);
                }
                Set<Cell> area = new HashSet<>();
                ground.forEach(at -> area.add(new Cell(at.getX(), at.getZ())));
                // A path drawing banks, kerbs and lights its way a little past its own cells; what would fall on
                // another piece's cells or on a lot is left out of it rather than refusing the whole drawing.
                DistrictKind drawn = DistrictKinds.find(district.kind()).orElseThrow();
                Rounds.Once.Drafted clipped = role.equals("strand")
                    ? DistrictPaths.clip(level, drafted, DistrictPaths.band(colony, district, drawn),
                        DistrictPaths.reach(colony, district, drawn), clips.getOrDefault(lotKey, Set.of()),
                        ground.stream().mapToInt(BlockPos::getY).min().orElse(Integer.MIN_VALUE), district)
                    : drafted;
                Lot accessLot = normal == Direction.UP && pattern.footprint().isPresent()
                    && !drawn.streetPattern().isEmpty() ? district.plan().lots().stream()
                        .filter(candidate -> lotKey(candidate).equals(lotKey)).findFirst().orElse(null) : null;
                Optional<Rounds.Once.Drafted> approached = role.equals("fence_gate")
                    ? DistrictApproach.addFieldGate(level, clipped, ground.subList(3, ground.size()), start)
                    : accessLot == null ? Optional.of(clipped) : DistrictApproach.add(level, clipped, accessLot, ground,
                        approachStarts(level, colony, district, accessLot, start), drawn);
                if (approached.isEmpty()) {
                    failed(attempt, district, lotKey, "unreachable");
                    return CompletableFuture.completedFuture(null);
                }
                Rounds.Once.Drafted draft = approached.get();
                if (role.equals("strand") && drafted.blueprint().blocks().size() != draft.blueprint().blocks().size()) {
                    LOGGER.debug("District {} piece {} clipped to its building area: {} of {} blocks kept for {}",
                        district.id(), lotKey, draft.blueprint().blocks().size(), drafted.blueprint().blocks().size(), hint);
                }
                BoundingBox mountExtent = normal == Direction.UP ? null : role.equals("surface_street")
                    ? BoundingBox.encapsulatingPositions(Stream.concat(
                        Stream.of(ground.get(0).below()), anchors.stream().map(SurfaceCell::block))
                        .toList()).orElseThrow() : SurfaceAtlas.extent(anchors, normal);
                if (!role.equals("strand") && draft.blueprint().blocks().stream()
                        .map(block -> block.offset().offset(draft.corner())).anyMatch(at -> mountExtent == null
                            ? !area.contains(new Cell(at.getX(), at.getZ()))
                            : !mountExtent.isInside(at))) {
                    failed(attempt, district, lotKey, "outside_lot");
                    return CompletableFuture.completedFuture(null);
                }
                var marks = new HashMap<>(draft.marks().cells());
                List<BlockPos> markedGround = role.equals("surface_street") ? List.of(ground.get(0)) : ground;
                marks.put("district:ground", markedGround.stream().map(at -> at.subtract(draft.corner())).toList());
                BlockPos accessStart = marks.getOrDefault("district:approach_street",
                    List.of(start.subtract(draft.corner()))).get(0);
                marks.put("district:start", List.of(accessStart));
                if (role.equals("surface_street")) {
                    BlockPos access = ground.get(ground.size() - 1);
                    marks.put("district:access", List.of(access.subtract(draft.corner())));
                } else if (normal != Direction.UP) {
                    district.plan().lots().stream().filter(lot -> lotKey(lot).equals(lotKey)).findFirst()
                        .ifPresent(lot -> marks.put("district:access", List.of(
                            SurfaceRoads.frontage(lot).subtract(draft.corner()))));
                }
                CompoundTag saved = chosen.save();
                saved.putBoolean("autoDamageControl", maintenance);
                saved.putString("district:id", district.id().toString());
                saved.putString("district:role", role);
                saved.putString("district:lot", lotKey);
                if (print) {
                    return Commissions.raised(level, presence, draft.blueprint(), draft.corner(),
                        "pattern:" + pattern.id(), saved, facing, new Marks(marks), Optional.empty(), "",
                        () -> BuildPresence.districtPaused(colony, district.id()),
                        () -> active && Districts.all(colony).stream().anyMatch(current ->
                            current.id().equals(district.id()) && current.cells().equals(district.cells())
                                && current.plan().equals(district.plan()) && current.knobs().equals(district.knobs())))
                        .thenAccept(raised -> {
                            if (!raised.filed() && active) {
                                failed(attempt, district, lotKey, "raise_failed");
                            } else if (raised.filed() && active) {
                                Buildings.all(colony).stream()
                                    .filter(building -> building.anchor().cell().equals(draft.corner())
                                        && building.settings().getString("district:id").equals(district.id().toString())
                                        && building.settings().getString("district:lot").equals(lotKey))
                                    .reduce((first, last) -> last)
                                    .ifPresent(building -> remember(level, colony, district, pattern, role, lotKey,
                                        ground, draft, building.id()));
                            }
                        });
                }
                Set<UUID> dependencies = new HashSet<>(after);
                if (marks.containsKey("district:approach_street")) {
                    dependencies.addAll(streetOrders(colony, district, draft.corner().offset(accessStart)));
                }
                var order = presence.grow(level, district.id(), draft, pattern.id(), hint, saved, facing,
                    new Marks(marks), dependencies);
                if (order.isPresent()) {
                    remember(level, colony, district, pattern, role, lotKey, ground, draft, order.get().id());
                } else {
                    failed(attempt, district, lotKey, "raise_failed");
                }
                return CompletableFuture.completedFuture(null);
            }).whenComplete((ignored, failure) -> {
                if (failure != null) {
                    LOGGER.warn("District {} pattern {} piece {} hint {} failed", district.id(), pattern.id(),
                        lotKey, hint, failure);
                    failed(attempt, district, lotKey, "drawing_failed");
                }
                drawing.remove(attempt);
                level.getServer().execute(() -> advance(level, colony, presence, district));
            }));
        } catch (RuntimeException failure) {
            LOGGER.warn("District {} pattern {} piece {} hint {} failed", district.id(), pattern.id(),
                lotKey, hint, failure);
            failed(attempt, district, lotKey, "drawing_failed");
            drawing.remove(attempt);
            return false;
        }
        return true;
    }

    private static void remember(ServerLevel level, Colony colony, District district, Pattern pattern, String role,
            String lotKey, List<BlockPos> ground, Rounds.Once.Drafted draft, UUID order) {
        Map<String, District.Filing> additions = new HashMap<>();
        if (role.equals("strand")) {
            // Every cell of the piece is filed under the kind's own pattern, bridge or not, where the drawing
            // leaves it to stand.
            DistrictKind kind = DistrictKinds.find(district.kind()).orElseThrow();
            ResourceLocation filed = pattern(kind, DistrictPaths.way(kind)).id();
            for (BlockPos at : DistrictPaths.standing(level, draft, ground)) {
                additions.put(streetKey(column(at), filed), new District.Filing(order, Optional.of(at)));
            }
        } else if (role.equals("street")) {
            for (BlockPos at : ground) {
                additions.put(streetKey(column(at), pattern.id()), new District.Filing(order, Optional.of(at)));
            }
        } else if (role.equals("surface_street")) {
            additions.put(lotKey, new District.Filing(order, Optional.of(ground.get(0))));
        } else {
            additions.put(lotKey, new District.Filing(order, Optional.empty()));
        }
        Districts.filed(colony, district.id(), additions);
    }

}
