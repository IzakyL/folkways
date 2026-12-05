package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.FolkwaysConfig;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.build.AutomaticMaintenance;
import io.github.izakyl.folkways.core.build.BuildPresence;
import io.github.izakyl.folkways.core.build.DistrictDemolition;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.build.district.DistrictKind.Layer;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.DistrictPlan.Rect;
import io.github.izakyl.folkways.core.build.draft.Chosen;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.front.engine.Enrollments;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class Districts {

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_core", "districts");
    private static final int FORMAT = 1;
    private static final int LOT_CLEARANCE = 4;
    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();

    private record Column(ResourceLocation dimension, int x, int z) {
    }

    private record DistrictHeight(District district, int y) {
    }

    private record Cached(long revision, List<District> districts, Map<Column, List<DistrictHeight>> columns) {
        Cached(long revision, List<District> districts) {
            this(revision, districts, new HashMap<>());
            for (District district : districts) {
                for (var cell : district.cells()) {
                    BlockPos block = cell.block();
                    columns.computeIfAbsent(new Column(district.dimension(), block.getX(), block.getZ()),
                        ignored -> new ArrayList<>()).add(new DistrictHeight(district, block.getY()));
                }
            }
        }
    }

    private Districts() {
    }

    public record Paint(boolean applied, List<Cell> conflicts, String reason, List<District> districts) {
        public Paint(boolean applied, List<Cell> conflicts, String reason) {
            this(applied, conflicts, reason, List.of());
        }

    }

    public static long revision(Colony colony) {
        return colony.keptRevision(ID);
    }

    public static List<District> all(Colony colony) {
        long revision = colony.keptRevision(ID);
        Cached cached = CACHE.get(colony);
        if (cached != null && cached.revision() == revision) {
            return cached.districts();
        }
        var reader = Reader.of(colony.kept(ID));
        if (reader.integer("version").isPresent() && reader.integer("version").orElseThrow() != FORMAT) {
            throw new IllegalStateException("Unsupported district record format");
        }
        List<District> districts = reader.children("districts").stream().map(District::load).toList();
        CACHE.put(colony, new Cached(revision, districts));
        return districts;
    }

    public static Optional<ColonyTopics.Place> topicPlace(ServerLevel level, Colony colony, WorldPos at) {
        if (!at.in(level.dimension())) return Optional.empty();
        all(colony);
        return CACHE.get(colony).columns().getOrDefault(
            new Column(level.dimension().location(), at.cell().getX(), at.cell().getZ()), List.of()).stream()
            .filter(cell -> Math.abs(cell.y() - at.cell().getY()) <= 3)
            .map(DistrictHeight::district).findFirst().map(district -> new ColonyTopics.Place(district.id(), Component.translatableWithFallback(
                "folkways.district.kind." + district.kind().getNamespace() + "." + district.kind().getPath().replace('/', '.'),
                district.kind().getPath())));
    }

    private static void save(Colony colony, List<District> districts) {
        colony.keep(ID, Writer.of().integer("version", FORMAT).children("districts", districts, District::save).tag());
        CACHE.put(colony, new Cached(colony.keptRevision(ID), List.copyOf(districts)));
    }

    public static void filed(Colony colony, UUID id, Map<String, District.Filing> additions) {
        List<District> records = new ArrayList<>(all(colony));
        records.replaceAll(record -> record.id().equals(id) ? record.filing(additions) : record);
        save(colony, records);
    }

    public static void unfile(Colony colony, UUID order) {
        List<District> records = all(colony);
        if (records.stream().anyMatch(record -> record.filed().values().stream()
                .anyMatch(filing -> filing.order().equals(order)))) {
            save(colony, records.stream().map(record -> record.withoutOrder(order)).toList());
        }
    }

    public static void delete(Colony colony, UUID id) {
        List<District> records = new ArrayList<>(all(colony));
        records.stream().filter(record -> record.id().equals(id)).findFirst().ifPresent(record ->
            removeDistrict(colony, record));
        records.stream().filter(record -> record.id().equals(id)).findFirst().ifPresent(record -> {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, record.dimension()));
                if (level != null) {
                    FieldFence.retire(level, List.of(record), List.of());
                }
            }
        });
        records.removeIf(record -> record.id().equals(id));
        save(colony, records);
    }

    private static void removeDistrict(Colony colony, District district) {
        DistrictGrowth.stop(colony, district.id());
        BuildPresence.pauseDistrict(colony, district.id(), false);
        BuildPresence.clearDeferredGrowth(colony, district.id());
        AutomaticMaintenance.dropDistrict(colony, district.id());
        BuildPresence.cancelDistrictOrders(colony, district.filed().values().stream()
            .map(District.Filing::order).collect(java.util.stream.Collectors.toSet()));
        removeField(colony, district);
        DistrictGroundwork.eraseZones(colony, district.id());
    }

    public static Set<Cell> polyline(List<Cell> points, int width) {
        if (width < 1 || width > 64) {
            throw new IllegalArgumentException("Invalid road width");
        }
        int limit = FolkwaysConfig.maxBuildCells();
        Set<Cell> result = new HashSet<>();
        for (int i = 0; i < points.size(); i++) {
            Cell from = points.get(Math.max(i - 1, 0));
            Cell to = points.get(i);
            long span = Math.max(Math.abs((long) to.x() - from.x()), Math.abs((long) to.z() - from.z()));
            if (span >= limit) {
                throw new IllegalArgumentException("Polyline exceeds the build cell limit");
            }
            int length = (int) span;
            Cell previous = from;
            for (int step = 0; step <= length; step++) {
                int x = length == 0 ? from.x()
                    : from.x() + (int) Math.round((to.x() - from.x()) * (double) step / length);
                int z = length == 0 ? from.z()
                    : from.z() + (int) Math.round((to.z() - from.z()) * (double) step / length);
                if (x != previous.x() && z != previous.z()) {
                    brush(result, new Cell(x, previous.z()), width);
                }
                previous = new Cell(x, z);
                brush(result, previous, width);
                if (result.size() > limit) {
                    throw new IllegalArgumentException("Polyline exceeds the build cell limit");
                }
            }
        }
        return Set.copyOf(result);
    }

    private static void brush(Set<Cell> result, Cell center, int width) {
        for (int dx = -width / 2; dx < width - width / 2; dx++) {
            for (int dz = -width / 2; dz < width - width / 2; dz++) {
                result.add(new Cell(center.x() + dx, center.z() + dz));
            }
        }
    }

    public static Paint paint(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<Cell> brush, boolean erase, boolean confirm) {
        return paint(level, colony, id, kind, knobs, seed, brush, erase, confirm, false, "");
    }

    public static Paint paint(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<Cell> brush, boolean erase, boolean confirm, boolean preview, String realize) {
        return paint(level, colony, id, kind, knobs, seed, brush, erase, confirm, preview, realize, true, reason -> {});
    }

    /**
     * What a paint does with ground another district already holds.
     */
    public enum Overlap {
        /** A district stops at the districts already there. */
        BLOCKED,
        /** A district takes the ground of the districts already there. */
        OVERRIDE,
        /** Internal planning callers can request the original right-of-way crossing rules. */
        BY_LAYER;

        public static Overlap parse(String written) {
            return switch (written) {
                case "blocked" -> BLOCKED;
                case "override" -> OVERRIDE;
                case "" -> BLOCKED;
                default -> throw new IllegalArgumentException(written);
            };
        }
    }

    public static Paint paint(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<Cell> brush, boolean erase, boolean confirm, boolean preview, String realize,
            boolean maintenance, Consumer<String> report) {
        return paint(level, colony, id, kind, knobs, seed, brush, erase, confirm, preview, realize, maintenance,
            Overlap.BY_LAYER, report);
    }

    public static Paint paint(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<Cell> brush, boolean erase, boolean confirm, boolean preview, String realize,
            boolean maintenance, Overlap overlap, Consumer<String> report) {
        return paintSurfaces(level, colony, id, kind, knobs, seed, brush.stream()
            .map(cell -> all(colony).stream().filter(record -> record.dimension().equals(level.dimension().location()))
                .flatMap(record -> record.cells().stream())
                .filter(surface -> surface.face() == Direction.UP && surface.column().equals(cell))
                .findFirst().orElseGet(() -> surface(level, cell))).collect(java.util.stream.Collectors.toSet()),
            erase, confirm, preview, realize, maintenance, overlap, report);
    }

    public static Paint paintSurfaces(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<SurfaceCell> brush, boolean erase, boolean confirm, boolean preview,
            String realize) {
        return paintSurfaces(level, colony, id, kind, knobs, seed, brush, erase, confirm, preview, realize,
            true, reason -> {});
    }

    public static Paint paintSurfaces(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<SurfaceCell> brush, boolean erase, boolean confirm, boolean preview, String realize,
            boolean maintenance, Consumer<String> report) {
        return paintSurfaces(level, colony, id, kind, knobs, seed, brush, erase, confirm, preview, realize,
            maintenance, Overlap.BY_LAYER, report);
    }

    public static Paint paintSurfaces(ServerLevel level, Colony colony, UUID id, DistrictKind kind, CompoundTag knobs,
            long seed, Set<SurfaceCell> paintedBrush, boolean erase, boolean confirm, boolean preview, String realize,
            boolean maintenance, Overlap overlapping, Consumer<String> report) {
        List<District> records = new ArrayList<>(all(colony));
        District before = records.stream().filter(record -> record.id().equals(id)).findFirst().orElse(null);
        ResourceLocation dimension = level.dimension().location();
        if (before != null && (!before.kind().equals(kind.id()) || !before.dimension().equals(dimension))) {
            return new Paint(false, List.of(), "district_kind_or_dimension_mismatch");
        }
        if (kind.field() != null && !erase && before == null) {
            CompoundTag chosen = DistrictSettings.normalize(kind, knobs);
            var same = records.stream().filter(record -> record.dimension().equals(dimension)
                && record.kind().equals(kind.id()) && record.knobs().equals(chosen)
                && touches(paintedBrush, record.cells())).findFirst();
            if (same.isPresent()) {
                return paintSurfaces(level, colony, same.get().id(), kind, knobs, seed, paintedBrush, false, confirm,
                    preview, realize, maintenance, overlapping, report);
            }
        }
        var projection = kind.layer() == Layer.RIGHT_OF_WAY && !erase
            ? DistrictDemolition.plan(level, colony, paintedBrush) : DistrictDemolition.EMPTY;
        Set<SurfaceCell> demolitionBrush = new HashSet<>(paintedBrush);
        if (overlapping == Overlap.BLOCKED) {
            for (District other : records) {
                if (!other.id().equals(id) && other.dimension().equals(dimension)) {
                    demolitionBrush.removeIf(cell -> other.cells().contains(projection.project(cell)));
                }
            }
        }
        var demolition = projection == DistrictDemolition.EMPTY || demolitionBrush.equals(paintedBrush)
            ? projection : DistrictDemolition.plan(level, colony, demolitionBrush);
        Set<SurfaceCell> brush = projection.project(paintedBrush);
        Set<SurfaceCell> cells = new HashSet<>(before == null ? Set.of() : before.cells());
        if (erase) {
            cells.removeAll(brush);
        } else {
            cells.addAll(brush);
        }
        if (kind.field() != null || DistrictGroundwork.groundwork(kind)) {
            cells.removeIf(cell -> !cell.floor());
        }
        if (before != null && cells.equals(before.cells())) {
            CompoundTag chosen = DistrictSettings.update(kind, before.knobs(), knobs);
            District revised = before;
            if (!chosen.equals(before.knobs()) || before.print() != realize.equals("print")
                    || before.maintenance() != maintenance) {
                revised = planned(level, id, kind, chosen, before.seed(), cells, before.plan(),
                    records, Set.of(), DistrictDemolition.EMPTY);
                if (!preview) {
                    DistrictGrowth.stop(colony, id);
                    Map<String, District.Filing> kept = new HashMap<>(revised.filed());
                    Set<UUID> pending = BuildPresence.unstarted(colony, kept.values().stream()
                        .map(District.Filing::order).collect(java.util.stream.Collectors.toSet()));
                    kept.values().removeIf(filing -> pending.contains(filing.order()));
                    BuildPresence.cancelUnstarted(colony, pending);
                    if (DistrictGroundwork.groundwork(kind)) {
                        DistrictGroundwork.eraseZones(colony, id);
                    }
                    revised = new District(revised.id(), revised.kind(), revised.dimension(), revised.knobs(),
                        revised.seed(), revised.cells(), revised.plan(), revised.planVersion(), revised.atlas(),
                        revised.terrain(), kept, realize.equals("print"), maintenance);
                    records.set(records.indexOf(before), revised);
                    save(colony, records);
                    syncField(level, colony, revised);
                    if (DistrictGroundwork.groundwork(kind)) {
                        if (realize.equals("print")) {
                            DistrictGroundwork.print(level, colony, revised, report);
                        }
                    } else if (!realize.equals("print") || !FieldFence.fenced(kind)) {
                        DistrictGrowth.generate(level, colony, revised, realize.equals("print"), maintenance, report);
                    }
                }
            }
            if (!preview && !erase && realize.equals("print")) {
                completeField(level, colony, revised, brush);
                if (FieldFence.fenced(kind)) {
                    DistrictGrowth.generate(level, colony, revised, true, maintenance, report);
                }
            }
            return new Paint(!preview, List.of(), "", List.of(revised));
        }
        if (cells.size() > FolkwaysConfig.maxBuildCells()) {
            return new Paint(false, List.of(), "district_too_large");
        }
        if (!erase && brush.stream().anyMatch(cell -> !level.getWorldBorder().isWithinBounds(
                new BlockPos(cell.x(), level.getMinBuildHeight(), cell.z()))
                || !level.hasChunkAt(cell.x(), cell.z()) || level.isOutsideBuildHeight(cell.block()))) {
            return new Paint(false, List.of(), "district_outside_loaded_world");
        }
        Set<Cell> conflicts = new TreeSet<>(demolition.conflicts());
        Map<Cell, String> crossings = new HashMap<>();
        // Whether any of what was painted was held back by a district already there.
        boolean held = false;
        for (District other : records) {
            if (other.id().equals(id) || !other.dimension().equals(dimension)) {
                continue;
            }
            var otherKind = DistrictKinds.find(other.kind()).orElse(null);
            if (otherKind == null) {
                return new Paint(false, List.of(), "unknown_existing_district_kind");
            }
            Set<SurfaceCell> overlap = intersection(cells, other.cells());
            if (overlapping == Overlap.BLOCKED) {
                held |= cells.removeAll(overlap);
                continue;
            }
            if (overlapping == Overlap.OVERRIDE) {
                overlap.stream().filter(cell -> !other.plan().streets().contains(cell.column()))
                    .filter(cell -> occupied(level, cell.column(), stance(level, other.cells(), cell.column())))
                    .map(SurfaceCell::column).forEach(conflicts::add);
                continue;
            }
            if (kind.layer() == Layer.BASE && otherKind.layer() == Layer.BASE && !overlap.isEmpty()) {
                return new Paint(false, overlap.stream().map(SurfaceCell::column).sorted().toList(), "base_overlap");
            }
            if (otherKind.layer() == Layer.BASE) {
                Set<Cell> otherRoads = other.plan().roads();
                // A street already paved is stood on where its filing says, lamp or kerb notwithstanding.
                Map<Cell, Integer> paved = new HashMap<>();
                other.filed().values().forEach(filing -> filing.street().ifPresent(at ->
                    paved.put(new Cell(at.getX(), at.getZ()), at.getY())));
                Set<SurfaceCell> sharedRoad = cells.stream().filter(cell -> cell.face() == Direction.UP
                    && otherRoads.contains(cell.column())
                    && (stance(level, other.cells(), cell.column()).getY() == cell.block().getY() + 1
                        || paved.containsKey(cell.column())
                            && Math.abs(paved.get(cell.column()) - cell.block().getY() - 1) <= 1))
                    .collect(java.util.stream.Collectors.toSet());
                if (kind.layer() == Layer.RIGHT_OF_WAY && !sharedRoad.isEmpty()) {
                    String crossing = kind.crossings().get("street");
                    if (!kind.network() && crossing == null) {
                        return new Paint(false, sharedRoad.stream().map(SurfaceCell::column).sorted().toList(),
                            "undeclared_crossing");
                    }
                    if (crossing != null) {
                        var patterns = new HashMap<>(other.plan().crossings());
                        sharedRoad.forEach(cell -> patterns.put(cell.column(), crossing));
                        records.set(records.indexOf(other), withPlan(other, new DistrictPlan(other.plan().streets(),
                            other.plan().lots(), other.plan().connections(), patterns)));
                    }
                }
                // The base district keeps its own streets; a right of way on them meets them at a crossing.
                held |= cells.removeAll(sharedRoad);
                overlap.removeAll(sharedRoad);
            }
            if (overlap.isEmpty()) {
                continue;
            }
            if (kind.layer() != Layer.RIGHT_OF_WAY) {
                cells.removeAll(overlap);
                held = true;
            } else if (otherKind.layer() == Layer.RIGHT_OF_WAY) {
                String crossing = otherKind.crossings().get(kind.id().toString());
                if (crossing == null) {
                    crossing = kind.crossings().get(otherKind.id().toString());
                }
                if (!kind.id().equals(otherKind.id()) && !(kind.network() && otherKind.network())
                        && crossing == null) {
                    return new Paint(false, overlap.stream().map(SurfaceCell::column).sorted().toList(),
                        "undeclared_crossing");
                }
                if (crossing != null) {
                    for (SurfaceCell cell : overlap) {
                        crossings.put(cell.column(), crossing);
                    }
                }
                // The existing right of way owns the shared intersection and its crossing pattern.
                if (!crossings.isEmpty()) {
                    var patterns = new HashMap<>(other.plan().crossings());
                    patterns.putAll(crossings);
                    records.set(records.indexOf(other), withPlan(other, new DistrictPlan(other.plan().streets(),
                        other.plan().lots(), other.plan().connections(), patterns)));
                    crossings.clear();
                }
                cells.removeAll(overlap);
            } else if (otherKind.layer() != Layer.BASE) {
                held |= cells.removeAll(overlap);
            }
            // A right of way over a base district confirms what stands on its band below, as anywhere else.
        }
        // Mounted districts deliberately occupy walls and ceilings; only ordinary ground needs grading.
        if (!erase && kind.layer() == Layer.BASE && !kind.roles().isEmpty()
                && (cells.stream().allMatch(SurfaceCell::floor) || SurfaceAtlas.groundFloor(cells).isPresent())) {
            Set<Cell> fresh = columns(cells);
            if (before != null) {
                fresh.removeAll(before.floorCells());
            }
            var flaws = DistrictGroundwork.flaws(level, fresh, DistrictGroundwork.held(colony, level));
            if (!flaws.isEmpty()) {
                return new Paint(false, List.copyOf(flaws.keySet()), "ground_not_ready");
            }
        }
        // A right of way takes down whatever stands on its own ground, district or not: those are what the
        // painter confirms. Beside its band it builds around what stands there.
        if (kind.layer() == Layer.RIGHT_OF_WAY && !erase) {
            Set<Cell> ways = roads(records, dimension);
            for (SurfaceCell cell : cells) {
                if (cell.face() == Direction.UP && (before == null || !before.cells().contains(cell))
                        && !ways.contains(cell.column()) && level.hasChunkAt(cell.x(), cell.z())
                        && builtOn(level, cell.block().above())) {
                    conflicts.add(cell.column());
                }
            }
        }
        if (held && cells.equals(before == null ? Set.of() : before.cells())) {
            return new Paint(false, List.of(), "blocked_by_districts");
        }
        // What is painted takes its ground from the base districts it reaches into: a right of way always,
        // a base district only when it is set to override them.
        boolean cutting = overlapping == Overlap.OVERRIDE
            || overlapping == Overlap.BY_LAYER && kind.layer() == Layer.RIGHT_OF_WAY;
        if (cutting && !erase) {
            for (int i = 0; i < records.size(); i++) {
                District other = records.get(i);
                if (other.id().equals(id) || !other.dimension().equals(dimension)
                        || overlapping == Overlap.BY_LAYER
                            && DistrictKinds.find(other.kind()).map(DistrictKind::layer).orElse(null) != Layer.BASE) {
                    continue;
                }
                Set<SurfaceCell> cut = new HashSet<>(other.cells());
                if (cut.removeAll(cells)) {
                    DistrictKind otherKind = DistrictKinds.find(other.kind()).orElseThrow();
                    if (cut.isEmpty()) {
                        records.remove(i--);
                    } else {
                        records.set(i, planned(level, other.id(), otherKind, other.knobs(), other.seed(), cut,
                            other.plan(), records, kind.network() ? columns(cells) : Set.of(), demolition));
                    }
                }
            }
        }
        if (!cells.isEmpty()) {
            CompoundTag chosen = before == null ? DistrictSettings.normalize(kind, knobs)
                : DistrictSettings.update(kind, before.knobs(), knobs);
            District revised = planned(level, id, kind, chosen,
                before == null ? seed : before.seed(), cells, before == null ? DistrictPlan.EMPTY : before.plan(),
                records, Set.of(), DistrictDemolition.EMPTY);
            records.removeIf(record -> record.id().equals(id));
            records.add(revised.realization(realize.equals("print"), maintenance));
        } else {
            records.removeIf(record -> record.id().equals(id));
        }
        // Resolve connection cuts without demanding that separate districts meet.
        while (resolveConnectionCut(level, records, conflicts, demolition, overlapping == Overlap.BY_LAYER)) {
            // Each cut removes cells or transfers ownership of a connection.
        }
        List<District> original = all(colony);
        List<District> changed = records.stream().filter(record -> record.id().equals(id)
            || !original.contains(record)).toList();
        if (!conflicts.isEmpty() && !confirm) {
            return new Paint(false, List.copyOf(conflicts), "confirm_required", changed);
        }
        if (!preview) {
            if (!demolition.apply(level, colony, realize.equals("print"), id)) {
                return new Paint(false, List.copyOf(conflicts), "drawing_failed");
            }
            for (District old : original) {
                District next = records.stream().filter(record -> record.id().equals(old.id())).findFirst().orElse(null);
                if (next == null || !next.cells().equals(old.cells()) || !next.plan().equals(old.plan())
                        || !next.knobs().equals(old.knobs())) {
                    DistrictGrowth.stop(colony, old.id());
                    if (next == null) {
                        removeDistrict(colony, old);
                    } else if (DistrictKinds.find(old.kind()).filter(DistrictGroundwork::groundwork).isPresent()) {
                        DistrictGroundwork.eraseZones(colony, old.id());
                    }
                    Set<String> retained = next == null ? Set.of() : DistrictGrowth.retained(level, colony, old, next);
                    Map<String, District.Filing> kept = new HashMap<>(old.filed());
                    kept.keySet().retainAll(retained);
                    if (next != null && !next.plan().crossings().equals(old.plan().crossings())) {
                        // A change of crossing invalidates the drawing that owns that cell, not the whole way.
                        Set<Cell> crossed = new HashSet<>(next.plan().crossings().keySet());
                        crossed.addAll(old.plan().crossings().keySet());
                        crossed.removeIf(cell -> java.util.Objects.equals(next.plan().crossings().get(cell),
                            old.plan().crossings().get(cell)));
                        Set<UUID> redraw = kept.values().stream().filter(filing -> filing.street()
                            .map(at -> crossed.contains(new Cell(at.getX(), at.getZ()))).orElse(false))
                            .map(District.Filing::order).collect(java.util.stream.Collectors.toSet());
                        kept.values().removeIf(filing -> redraw.contains(filing.order()));
                    }
                    if (next != null && !next.knobs().equals(old.knobs())) {
                        Set<UUID> pending = BuildPresence.unstarted(colony, kept.values().stream()
                            .map(District.Filing::order).collect(java.util.stream.Collectors.toSet()));
                        kept.values().removeIf(filing -> pending.contains(filing.order()));
                    }
                    Set<UUID> removed = old.filed().entrySet().stream().filter(entry -> !kept.containsKey(entry.getKey()))
                        .map(entry -> entry.getValue().order()).collect(java.util.stream.Collectors.toSet());
                    Set<UUID> pending = BuildPresence.outstandingDistrictOrders(colony, removed);
                    kept.values().removeIf(filing -> pending.contains(filing.order()));
                    BuildPresence.cancelDistrictOrders(colony, pending);
                    if (next != null) {
                        records.set(records.indexOf(next), new District(next.id(), next.kind(), next.dimension(),
                            next.knobs(), next.seed(), next.cells(), next.plan(), next.planVersion(), next.atlas(),
                            next.terrain(), kept, next.print(), next.maintenance()));
                    }
                }
            }
            Set<SurfaceCell> unfenced = FieldFence.retire(level, original, records);
            save(colony, records);
            List<District> revised = new ArrayList<>();
            List<District> prepared = new ArrayList<>();
            for (District next : records) {
                District old = original.stream().filter(record -> record.id().equals(next.id())).findFirst().orElse(null);
                if (old == null || !next.cells().equals(old.cells()) || !next.knobs().equals(old.knobs())
                        || !next.plan().equals(old.plan())) {
                    if (DistrictKinds.find(next.kind()).filter(DistrictGroundwork::groundwork).isPresent()) {
                        if (next.print()) {
                            prepared.add(next);
                        }
                        continue;
                    }
                    syncField(level, colony, next);
                    if (next.print()
                            || !BuildPresence.deferForDemolition(colony, level, next.id(), next.maintenance())) {
                        DistrictGrowth.generate(level, colony, next, next.print(), next.maintenance(), report);
                    }
                    revised.add(next);
                }
            }
            // A field's gates face the roads beside it, so a road laid or moved past a field opens its fence.
            for (District field : records) {
                if (!revised.contains(field) && field.dimension().equals(dimension)
                        && FieldFence.fenced(DistrictKinds.find(field.kind()).orElse(null))
                        && revised.stream().anyMatch(other -> near(field, other))) {
                    syncField(level, colony, field);
                    DistrictGrowth.generate(level, colony, field, field.print(), field.maintenance(), report);
                }
            }
            if (!erase && realize.equals("print")) {
                Set<SurfaceCell> planted = new HashSet<>(brush);
                planted.addAll(unfenced);
                records.stream().filter(next -> next.id().equals(id)).findFirst()
                    .ifPresent(next -> completeField(level, colony, next, planted));
            }
            prepared.forEach(next -> DistrictGroundwork.print(level, colony, next, report));
        }
        return new Paint(!preview, List.copyOf(conflicts), "", changed);
    }

    // One cut at a time; base cells only disappear during this transaction, and no blocks are changed.
    private static boolean resolveConnectionCut(ServerLevel level, List<District> records,
            Set<Cell> conflicts, DistrictDemolition demolition, boolean cutting) {
        ResourceLocation dimension = level.dimension().location();
        for (int sourceIndex = 0; sourceIndex < records.size(); sourceIndex++) {
            District source = records.get(sourceIndex);
            if (!source.dimension().equals(dimension) || source.plan().connections().isEmpty()) {
                continue;
            }
            for (int targetIndex = 0; targetIndex < records.size(); targetIndex++) {
                District target = records.get(targetIndex);
                if (sourceIndex == targetIndex || !target.dimension().equals(dimension)) {
                    continue;
                }
                DistrictKind kind = DistrictKinds.find(target.kind()).orElseThrow();
                Set<Cell> overlap = intersection(source.plan().connections(), target.floorCells());
                overlap.removeIf(cell -> !stance(level, source.cells(), cell).equals(stance(level, target.cells(), cell)));
                if (overlap.isEmpty()) {
                    continue;
                }
                if (kind.layer() == Layer.BASE && cutting) {
                    // Already-owned streets merge instead of cutting their district a second time.
                    Set<Cell> sharedStreet = intersection(overlap, target.plan().streets());
                    if (!sharedStreet.isEmpty()) {
                        Set<Cell> connections = new HashSet<>(source.plan().connections());
                        connections.removeAll(sharedStreet);
                        records.set(sourceIndex, withPlan(source, new DistrictPlan(source.plan().streets(),
                            source.plan().lots(), connections, source.plan().crossings())));
                        return true;
                    }
                    overlap.stream().filter(cell -> occupied(level, cell, stance(level, target.cells(), cell)))
                        .forEach(conflicts::add);
                    Set<SurfaceCell> reduced = new HashSet<>(target.cells());
                    reduced.removeIf(cell -> cell.face() == Direction.UP && overlap.contains(cell.column()));
                    if (reduced.isEmpty()) {
                        records.remove(targetIndex);
                    } else {
                        records.set(targetIndex, planned(level, target.id(), kind, target.knobs(), target.seed(),
                            reduced, target.plan(), records, source.plan().connections(), demolition));
                    }
                    return true;
                }
                String crossing = kind.crossings().get("street");
                if (!kind.network() && crossing != null) {
                    Map<Cell, String> patterns = new HashMap<>(target.plan().crossings());
                    overlap.forEach(cell -> patterns.put(cell, crossing));
                    records.set(targetIndex, withPlan(target, new DistrictPlan(target.plan().streets(),
                        target.plan().lots(), target.plan().connections(), patterns)));
                }
                Set<Cell> connections = new HashSet<>(source.plan().connections());
                connections.removeAll(overlap);
                records.set(sourceIndex, withPlan(source, new DistrictPlan(source.plan().streets(),
                    source.plan().lots(), connections, source.plan().crossings())));
                return true;
            }
        }
        return false;
    }

    private static District withPlan(District district, DistrictPlan plan) {
        return new District(district.id(), district.kind(), district.dimension(), district.knobs(), district.seed(),
            district.cells(), plan, district.planVersion(), district.atlas(), district.terrain(), district.filed(), district.print(), district.maintenance());
    }

    private static <T> Set<T> intersection(Set<T> first, Set<T> second) {
        Set<T> shared = new HashSet<>(first);
        shared.retainAll(second);
        return shared;
    }

    public static boolean mayStart(ServerLevel level, Colony colony, District district,
            DistrictPlan.Lot lot, Set<Cell> queuedBefore) {
        if (!district.atlas().roads().streets().isEmpty()) {
            BlockPos frontage = SurfaceRoads.frontage(level, district.cells(), lot);
            if (lot.normal() == Direction.UP) {
                BlockPos entry = stance(level, lot.anchors(), lot.entry());
                if (!Footing.withFeetAt(level, entry) || Math.abs(entry.getY() - frontage.getY()) > 1) {
                    return false;
                }
            }
            return DistrictReach.walkable(level, colony, frontage);
        }
        return lot.normal() == Direction.UP && DistrictReach.mayStart(level, colony, stance(level, district.cells(), lot.entry()),
            lot.frontage());
    }

    public static Set<Cell> roads(Colony colony, ServerLevel level) {
        return roads(all(colony), level.dimension().location());
    }

    private static Set<Cell> roads(List<District> records, ResourceLocation dimension) {
        Set<Cell> result = new HashSet<>();
        for (District district : records) {
            if (district.dimension().equals(dimension)) {
                DistrictKind kind = DistrictKinds.find(district.kind()).orElse(null);
                if (kind != null && kind.layer() == Layer.RIGHT_OF_WAY && !kind.network()) {
                    result.addAll(district.plan().crossings().keySet());
                } else {
                    result.addAll(district.plan().roads());
                }
            }
        }
        return result;
    }

    private static District planned(ServerLevel level, UUID id, DistrictKind kind, CompoundTag knobs, long seed,
            Set<SurfaceCell> painted, DistrictPlan previous, List<District> records, Set<Cell> proposedRoad,
            DistrictDemolition demolition) {
        // Ordinary ground painted with the brush is planned as the floor it is, not the step sides it took along.
        Set<SurfaceCell> ground = kind.layer() == Layer.BASE ? SurfaceAtlas.groundFloor(painted).orElse(null) : null;
        Set<SurfaceCell> surfaces = kind.field() != null || DistrictGroundwork.groundwork(kind) ? painted.stream()
            .filter(cell -> cell.face() == Direction.UP).collect(java.util.stream.Collectors.toSet())
            : ground != null ? ground : painted;
        ResourceLocation dimension = level.dimension().location();
        List<District> others = records.stream().filter(record ->
            !record.id().equals(id) && record.dimension().equals(dimension)).toList();
        District old = records.stream().filter(record -> record.id().equals(id)).findFirst().orElse(null);
        Map<Cell, District.Terrain> terrain = new HashMap<>();
        if (old != null) {
            terrain.putAll(old.terrain());
        }
        // Survey the drawing's verge as well as the paint, before any of its pieces stand there.
        for (Cell cell : columns(surfaces)) {
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    Cell at = new Cell(cell.x() + dx, cell.z() + dz);
                    if (!terrain.containsKey(at) && level.hasChunkAt(at.x(), at.z())) {
                        District.Terrain shared = null;
                        for (District other : others) {
                            if (other.terrain().containsKey(at)) {
                                shared = other.terrain().get(at);
                                break;
                            }
                        }
                        terrain.put(at, shared == null ? District.survey(level, at) : shared);
                    }
                }
            }
        }
        SurfaceAtlas atlas = ground != null ? SurfaceAtlas.build(level, surfaces, true) : SurfaceAtlas.build(level, surfaces);
        List<SurfaceAtlas.Chart> plannedCharts = new ArrayList<>(atlas.charts());
        var primary = atlas.charts().stream().filter(chart -> chart.normal() == Direction.UP)
            .max(java.util.Comparator.comparingInt(chart -> chart.cells().size())).orElse(null);
        boolean floorOnly = ground != null || SurfaceAtlas.gentleFloor(surfaces);
        Set<Cell> cells = floorOnly || kind.layer() != Layer.BASE ? columns(surfaces)
            : primary == null ? Set.of() : primary.cells().keySet();
        Set<Cell> external = roads(others, dimension);
        external.addAll(proposedRoad);
        DistrictPlan plan;
        SurfaceRoads surfaceRoads = SurfaceRoads.EMPTY;
        if (kind.field() != null) {
            plan = DistrictPlan.EMPTY;
        } else if (kind.layer() == Layer.BASE) {
            Map<Cell, SurfaceCell> floor = new HashMap<>();
            if (floorOnly) {
                surfaces.stream().sorted().forEach(cell -> floor.putIfAbsent(cell.column(), cell));
            } else if (primary != null) {
                floor.putAll(primary.cells());
            }
            Set<SurfaceCell> floorSurfaces = Set.copyOf(floor.values());
            boolean compactFloor = !floorOnly && !SurfaceAtlas.coplanar(floorSurfaces)
                && kind.mountedRoles().values().stream()
                .map(written -> DistrictLayout.pattern(kind, written))
                .anyMatch(pattern -> pattern != null && pattern.mounts().contains("floor"));
            Set<Cell> reserved = new HashSet<>(previous.streets());
            reserved.retainAll(cells);
            DistrictPlan anchored = new DistrictPlan(reserved, previous.lots().stream()
                .filter(lot -> lot.normal() == Direction.UP && lot.local() == compactFloor).toList(),
                previous.connections(), previous.crossings());
            Set<Cell> externalFrontage = new HashSet<>(external);
            boolean externalStep = false;
            if (floorOnly) {
                for (Cell road : external) {
                    var neighbors = Direction.Plane.HORIZONTAL.stream().map(road::move).filter(cells::contains).toList();
                    if (!neighbors.isEmpty() && neighbors.stream().noneMatch(neighbor ->
                            Math.abs(stance(level, floorSurfaces, neighbor).getY()
                                - stance(level, floorSurfaces, road).getY()) <= 1)) {
                        // A two-block riser is not a usable lot frontage until a connecting street is graded.
                        externalFrontage.remove(road);
                        externalStep = true;
                    }
                }
            }
            var suitable = groundSuitability(level, floorSurfaces);
            var floorParameters = compactFloor ? kind.mountedLots() : DistrictLayout.parameters(kind, knobs);
            Set<Cell> land = new HashSet<>(cells);
            if (floorOnly && floorParameters.irregularity() > 0) {
                // A town grows along its shores rather than continuing its street grid out underwater.
                // Keep already planned parcels and ways; clearing can make newly exposed ground usable later.
                Set<Cell> kept = new HashSet<>(previous.roads());
                previous.lots().forEach(lot -> lot.rect().cells().forEach(kept::add));
                // The street pattern surveys its whole width, not just its centre line. Leave a dry verge
                // between newly planned street centres and the water.
                int verge = floorParameters.streetWidth() / 2;
                land.removeIf(cell -> !kept.contains(cell) && java.util.stream.IntStream.rangeClosed(-verge, verge)
                    .anyMatch(dx -> java.util.stream.IntStream.rangeClosed(-verge, verge).anyMatch(dz -> {
                        District.Terrain at = terrain.get(new Cell(cell.x() + dx, cell.z() + dz));
                        return at != null && at.wet();
                    })));
            }
            Set<DistrictPlan.Lot> pinned = pinned(level, records.stream().filter(record -> record.id().equals(id))
                .findFirst().orElse(null), cells, demolition);
            plan = DistrictPlanner.plan(land, anchored, floorParameters, seed, List.of(), rect -> {
                    return (floorOnly || SurfaceAtlas.curvatureFits(level, rect.cells().map(floor::get)
                        .collect(java.util.stream.Collectors.toSet()))) && suitable.test(rect);
                }, externalFrontage, pinned);
            List<DistrictPlan.Lot> mounted = plan.lots().stream().map(lot -> {
                if (pinned.contains(lot)) {
                    return lot;
                }
                Set<SurfaceCell> anchors = lot.rect().cells().map(floor::get)
                    .collect(java.util.stream.Collectors.toSet());
                return compactFloor ? lot.inChart(Direction.UP, anchors) : lot.mounted(Direction.UP, anchors);
            }).toList();
            plan = new DistrictPlan(plan.streets(), mounted, plan.connections(), plan.crossings());
            Set<Cell> streets = new HashSet<>(plan.streets());
            Set<Cell> lots = new HashSet<>();
            plan.lots().forEach(lot -> lot.rect().cells().forEach(lots::add));
            Set<Cell> otherDistricts = new HashSet<>();
            Set<Cell> forbidden = new HashSet<>();
            for (District other : others) {
                DistrictKind otherKind = DistrictKinds.find(other.kind()).orElseThrow();
                if (otherKind.layer() == Layer.BASE) {
                    otherDistricts.addAll(other.floorCells());
                } else if (otherKind.layer() == Layer.RIGHT_OF_WAY && !otherKind.network()
                        && !otherKind.crossings().containsKey("street")) {
                    forbidden.addAll(other.floorCells());
                }
            }
            // Keep already planned connections unless another road owns the cell. Reuse the colony network rather
            // than duplicating streets, and route around other districts' lots and occupied ground.
            Set<Cell> connections = new HashSet<>(plan.connections());
            connections.removeAll(external);
            connections.removeAll(lots);
            connections.retainAll(cells);
            Set<Cell> available = new HashSet<>(connections);
            Set<Cell> exits = new HashSet<>(streets);
            plan.lots().forEach(lot -> exits.add(lot.frontage()));
            // On a sloping floor, include the boundary of the existing road network as a routing target.
            // A street that already fronts that network needs no additional spur.
            if (floorOnly && (externalStep || !SurfaceAtlas.coplanar(floorSurfaces))
                    && exits.stream().noneMatch(cell -> external.contains(cell)
                        || Direction.Plane.HORIZONTAL.stream().anyMatch(side -> external.contains(cell.move(side))))) {
                land.stream().filter(cell -> !lots.contains(cell) && !forbidden.contains(cell)
                        && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> external.contains(cell.move(side))))
                    .min(java.util.Comparator.comparingInt((Cell cell) -> exits.stream()
                        .mapToInt(cell::distance).min().orElse(Integer.MAX_VALUE)).thenComparing(Cell::compareTo))
                    .ifPresent(cell -> {
                        exits.add(cell);
                        connections.add(cell);
                    });
            }
            java.util.function.ToIntBiFunction<Cell, Cell> routeCost = (from, to) -> {
                if (!land.contains(to) || !level.hasChunkAt(from.x(), from.z()) || !level.hasChunkAt(to.x(), to.z()) || lots.contains(to)
                        || (forbidden.contains(to) && !external.contains(to))) {
                    return -1;
                }
                if (external.contains(to) || streets.contains(to) || connections.contains(to)) {
                    return 1;
                }
                BlockPos a = floorOnly && terrain.containsKey(from)
                    ? new BlockPos(from.x(), terrain.get(from).top(), from.z()) : stance(level, floorSurfaces, from);
                BlockPos b = floorOnly && terrain.containsKey(to)
                    ? new BlockPos(to.x(), terrain.get(to).top(), to.z()) : stance(level, floorSurfaces, to);
                int slope = Math.abs(a.getY() - b.getY());
                return 1 + slope * 4 + (occupied(level, to, b) ? 40 : 0)
                    + (otherDistricts.contains(to) ? 12 : 0)
                    + (terrain.containsKey(to) && terrain.get(to).wet() ? 12 : 0);
            };
            connections.addAll(DistrictReach.connect(exits, available, routeCost));
            // Where a right of way has cut the district, every piece of street left must still reach a road
            // outside it: join a stranded piece to the nearest road beside the district.
            if (!external.isEmpty()) {
                Set<Cell> ways = new HashSet<>(streets);
                ways.addAll(connections);
                Set<Cell> beside = land.stream().filter(cell -> !lots.contains(cell) && !forbidden.contains(cell)
                        && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> external.contains(cell.move(side))))
                    .collect(java.util.stream.Collectors.toSet());
                for (Set<Cell> piece : DistrictReach.components(ways)) {
                    boolean reaches = piece.stream().anyMatch(cell -> external.contains(cell)
                        || Direction.Plane.HORIZONTAL.stream().anyMatch(side -> external.contains(cell.move(side))));
                    List<Cell> joined = reaches || beside.isEmpty() ? List.of()
                        : DistrictReach.path(piece, beside, routeCost);
                    connections.addAll(joined);
                    // A stub cut off where nothing can reach it, and that no lot fronts, is not kept as a street.
                    Set<Cell> frontages = new HashSet<>();
                    plan.lots().forEach(lot -> frontages.add(lot.frontage()));
                    if (!reaches && joined.isEmpty() && piece.stream().noneMatch(frontages::contains)) {
                        streets.removeAll(piece);
                        connections.removeAll(piece);
                    }
                }
            }
            connections.removeAll(streets);
            List<DistrictPlan.Lot> assigned = new ArrayList<>(DistrictLayout.assign(kind, knobs,
                previous, plan.lots()));
            for (SurfaceAtlas.Chart chart : atlas.charts()) {
                if (chart == primary || (floorOnly && chart.normal() == Direction.UP)) {
                    Set<Cell> localStreets = intersection(streets, chart.cells().keySet());
                    Set<Cell> localConnections = intersection(connections, chart.cells().keySet());
                    plannedCharts.set(plannedCharts.indexOf(chart), chart.roads(localStreets, localConnections));
                }
            }
            List<BoundingBox> boxes = new ArrayList<>();
            assigned.forEach(lot -> boxes.add(lot.box()));
            for (SurfaceAtlas.Chart chart : atlas.charts()) {
                if (chart == primary || (floorOnly && chart.normal() == Direction.UP)) {
                    continue;
                }
                Set<Cell> chartCells = chart.cells().keySet();
                var parameters = chart.normal() == Direction.UP ? kind.lots() : kind.mountedLots();
                if (chart.normal() == Direction.DOWN) {
                    // A hanging street needs a separate column for its suspension rod, beside the walking lane.
                    int width = Math.min(parameters.streetSpacing() - 1, Math.max(3, parameters.streetWidth()));
                    parameters = new DistrictPlanner.Parameters(parameters.lotWidth(), parameters.lotDepth(),
                        parameters.lotAreaMin(), parameters.lotAreaMax(), width, parameters.streetSpacing(),
                        parameters.irregularity(), parameters.forceStreetAccess());
                }
                DistrictPlan reservedMount = DistrictPlan.EMPTY;
                if (chart.normal().getAxis().isHorizontal() && !chartCells.isEmpty()
                        && atlas.charts().stream().anyMatch(other -> other.normal() == Direction.DOWN)) {
                    // Leave a band wide enough to climb in switchbacks between the lower and upper seams.
                    int middle = (chartCells.stream().mapToInt(Cell::x).min().orElseThrow()
                        + chartCells.stream().mapToInt(Cell::x).max().orElseThrow()) / 2;
                    Set<Cell> corridor = chartCells.stream().filter(cell -> Math.abs(cell.x() - middle) <= 2)
                        .collect(java.util.stream.Collectors.toSet());
                    reservedMount = new DistrictPlan(corridor, List.of(), Set.of());
                }
                DistrictPlan local = DistrictPlanner.plan(chartCells, reservedMount, parameters,
                    seed, List.of(), rect -> {
                        Set<SurfaceCell> anchors = chart.anchors(rect);
                        var box = SurfaceAtlas.box(anchors, chart.normal());
                        if (!SurfaceAtlas.curvatureFits(level, anchors)
                                || (chart.normal().getAxis().isHorizontal() && box.getYSpan() < 5)
                                || boxes.stream().anyMatch(box::intersects)) {
                            return false;
                        }
                        boxes.add(box);
                        return true;
                    });
                if (local.streets().isEmpty()) {
                    continue;
                }
                Set<Cell> localConnections = DistrictReach.connect(local.streets(),
                    (from, to) -> chartCells.contains(to) ? 1 : -1);
                plannedCharts.set(plannedCharts.indexOf(chart), chart.roads(local.streets(), localConnections));
                var localLots = local.lots().stream().map(lot -> lot.inChart(chart.normal(),
                    chart.anchors(lot.rect()))).toList();
                assigned.addAll(DistrictLayout.assign(kind, knobs,
                    DistrictPlan.EMPTY, localLots));
            }
            if (!floorOnly) {
                Set<Cell> floorRoads = new HashSet<>(streets);
                floorRoads.addAll(connections);
                surfaceRoads = DistrictReach.connect(level, atlas, floorRoads, surfaces, assigned);
                SurfaceRoads network = surfaceRoads;
                Set<BlockPos> reached = network.reachable(at -> true);
                assigned.removeIf(lot -> !reached.contains(SurfaceRoads.frontage(level, surfaces, lot)));
            }
            plan = new DistrictPlan(streets, assigned, connections, plan.crossings());
        } else {
            plan = new DistrictPlan(kind.layer() == Layer.RIGHT_OF_WAY ? cells : Set.of(), List.of(), Set.of(),
                previous.crossings().entrySet().stream().filter(entry -> cells.contains(entry.getKey()))
                    .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
        }
        return new District(id, kind.id(), dimension, knobs, seed, surfaces, plan, DistrictPlan.VERSION,
            new SurfaceAtlas(plannedCharts, atlas.excluded(), atlas.seams(), surfaceRoads),
            terrain, old == null ? Map.of() : old.filed(), old != null && old.print(),
            old == null || old.maintenance());
    }

    /**
     * The lots of a district that keep their place as it is cut down to the given columns: every lot already ordered
     * or built on, unless what stands on it is in the way of what took the ground. A lot nothing was built on and
     * nothing ordered for is laid out afresh with the rest.
     */
    private static Set<DistrictPlan.Lot> pinned(ServerLevel level, District old, Set<Cell> cells,
            DistrictDemolition demolition) {
        if (old == null) {
            return Set.of();
        }
        Set<Cell> removed = new HashSet<>(old.floorCells());
        removed.removeAll(cells);
        Set<DistrictPlan.Lot> result = new HashSet<>();
        for (DistrictPlan.Lot lot : old.plan().lots()) {
            if (lot.normal() != Direction.UP) {
                continue;
            }
            boolean filed = old.filed().containsKey(DistrictGrowth.lotKey(lot));
            boolean built = lot.rect().cells().anyMatch(cell -> level.hasChunkAt(cell.x(), cell.z())
                && occupied(level, cell, stance(level, lot.anchors(), cell)));
            if (!filed && !built) {
                continue;
            }
            List<Cell> lost = lot.rect().cells().filter(removed::contains).toList();
            boolean inTheWay = demolition.removesLot(old.id(), DistrictGrowth.lotKey(lot))
                || !lost.isEmpty() && (!built || lost.stream().anyMatch(cell ->
                    occupied(level, cell, stance(level, lot.anchors(), cell))));
            if (!inTheWay) {
                result.add(lot);
            }
        }
        return Set.copyOf(result);
    }

    public static boolean touches(Set<SurfaceCell> brush, Set<SurfaceCell> existing) {
        for (SurfaceCell cell : brush) {
            if (existing.contains(cell)) {
                return true;
            }
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (existing.contains(new SurfaceCell(cell.block().relative(direction), cell.face()))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Set<Cell> columns(Set<SurfaceCell> surfaces) {
        return surfaces.stream().filter(cell -> cell.face() == Direction.UP)
            .map(SurfaceCell::column).collect(java.util.stream.Collectors.toSet());
    }

    private static SurfaceCell surface(ServerLevel level, Cell cell) {
        return new SurfaceCell(DistrictReach.stance(level, cell).below(), Direction.UP);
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
            return DistrictReach.stance(level, cell);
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

    public static boolean occupied(ServerLevel level, Cell cell) {
        return occupied(level, cell, DistrictReach.stance(level, cell));
    }

    public static boolean occupied(ServerLevel level, Cell cell, BlockPos at) {
        if (!level.hasChunkAt(cell.x(), cell.z())) {
            return true;
        }
        if (!SiteGround.replaceable(level, at.below(), true)) {
            return true;
        }
        // The ground-stage lot envelope is bounded; a roof beyond it does not occupy the lot.
        int surface = at.getY() + LOT_CLEARANCE;
        for (int y = at.getY(); y < surface; y++) {
            if (!SiteGround.replaceable(level, at.atY(y), true)) {
                return true;
            }
        }
        return false;
    }

    /** Whether something built stands over this footing: not the ground itself, nor what grows on it. */
    public static boolean builtOn(ServerLevel level, BlockPos at) {
        for (int y = 0; y < LOT_CLEARANCE; y++) {
            if (!SiteGround.replaceable(level, at.above(y), true)) {
                return true;
            }
        }
        return false;
    }

    public static boolean suitable(ServerLevel level, Rect rect) {
        return suitable(level, rect, Set.of());
    }

    public static boolean suitable(ServerLevel level, Rect rect, Set<SurfaceCell> surfaces) {
        return groundSuitability(level, surfaces).test(rect);
    }

    private record Ground(BlockPos at, boolean occupied) {
    }

    private static java.util.function.Predicate<Rect> groundSuitability(ServerLevel level, Set<SurfaceCell> surfaces) {
        Map<Cell, Ground> ground = new HashMap<>();
        return rect -> suitable(level, rect, ground, surfaces);
    }

    private static boolean suitable(ServerLevel level, Rect rect, Map<Cell, Ground> ground, Set<SurfaceCell> surfaces) {
        int low = Integer.MAX_VALUE;
        int high = Integer.MIN_VALUE;
        Map<Integer, Integer> heights = new TreeMap<>();
        List<Cell> cells = rect.cells().toList();
        for (Cell cell : cells) {
            Ground column = ground.computeIfAbsent(cell, key -> {
                if (!level.hasChunkAt(key.x(), key.z())) {
                    return new Ground(BlockPos.ZERO, true);
                }
                BlockPos at = stance(level, surfaces, key);
                return new Ground(at, occupied(level, key, at));
            });
            if (column.occupied()) {
                return false;
            }
            BlockPos at = column.at();
            low = Math.min(low, at.getY());
            high = Math.max(high, at.getY());

            heights.merge(at.getY(), 1, Integer::sum);
        }
        if (high - low > SiteGround.MAX_SLOPE) {
            return true;
        }
        // Take the most common height and keep the lower floor on a tie.
        int floor = heights.entrySet().stream().max(Map.Entry.<Integer, Integer>comparingByValue()
            .thenComparing(Map.Entry.comparingByKey(java.util.Comparator.reverseOrder()))).orElseThrow().getKey();
        for (Cell cell : cells) {
            if (!SiteGround.foundationFits(level, new BlockPos(cell.x(), floor - 1, cell.z()), Set.of(), false)) {
                return false;
            }
        }
        return true;
    }

    /** Lets a groundwork district go once its work is done. */
    public static void prepared(Colony colony, UUID id) {
        delete(colony, id);
    }

    private static void syncField(ServerLevel level, Colony colony, District district) {
        DistrictKind kind = DistrictKinds.find(district.kind()).orElseThrow();
        if (kind.field() == null) {
            return;
        }
        // The field's own fence stands on its edge, so its facility keeps to the ground inside the fence, and
        // leaves the way in from each gate unplanted.
        Set<Cell> fence = FieldFence.kept(level, colony, district);
        Set<BlockPos> floor = district.cells().stream().filter(cell -> cell.face() == Direction.UP)
            .filter(cell -> !fence.contains(cell.column()))
            .map(SurfaceCell::block).collect(java.util.stream.Collectors.toSet());
        if (floor.isEmpty()) {
            removeField(colony, district);
            return;
        }
        ColonySettings settings = ColonySettings.empty();
        Chosen chosen = Chosen.load(kind.knobs(), district.knobs());
        for (var knob : kind.knobs().settings()) {
            if (knob instanceof io.github.izakyl.folkways.core.front.api.Schema.Setting.Choice choice) {
                settings = settings.with(choice.key(), new ColonySettings.Value.Choice(chosen.choice(choice.key())));
            }
        }
        ColonyFront.of(colony).putZone(level, district.id(), kind.field(), floor, settings);
    }

    private static void completeField(ServerLevel level, Colony colony, District district, Set<SurfaceCell> brush) {
        DistrictKind kind = DistrictKinds.find(district.kind()).orElseThrow();
        if (kind.field() == null) {
            return;
        }
        Set<BlockPos> painted = brush.stream().filter(district.cells()::contains)
            .map(SurfaceCell::block).collect(java.util.stream.Collectors.toSet());
        ColonyFront.of(colony).zone(district.id()).ifPresent(zone -> {
            // Only the field's own ground is planted: not its fence, nor the ways in from its gates.
            painted.retainAll(zone.cells());
            Enrollments.kinds(colony, kind.field()).forEach(holding -> holding.completeField(level, zone, painted));
        });
    }

    // Whether two districts lie within a cell of each other, by the boxes round their floors.
    private static boolean near(District one, District other) {
        if (one.id().equals(other.id()) || !one.dimension().equals(other.dimension())
                || one.floorCells().isEmpty() || other.floorCells().isEmpty()) {
            return false;
        }
        var a = one.floorCells().stream().mapToInt(Cell::x).summaryStatistics();
        var b = other.floorCells().stream().mapToInt(Cell::x).summaryStatistics();
        var c = one.floorCells().stream().mapToInt(Cell::z).summaryStatistics();
        var d = other.floorCells().stream().mapToInt(Cell::z).summaryStatistics();
        return a.getMin() <= b.getMax() + 1 && b.getMin() <= a.getMax() + 1
            && c.getMin() <= d.getMax() + 1 && d.getMin() <= c.getMax() + 1;
    }

    private static void removeField(Colony colony, District district) {
        if (DistrictKinds.find(district.kind()).map(DistrictKind::field).isPresent()) {
            ColonyFront.of(colony).erase(district.id());
        }
    }

}
