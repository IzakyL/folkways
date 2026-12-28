package io.github.izakyl.folkways.airline;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

// World access is metered on the server thread; pattern and graph work uses only the resulting copy.
final class AirportScan {
    // Runway entrance validation may read two blocks outward and one block along the edge.
    static final int VALIDATION_RADIUS = Airport.RADIUS + 3;
    private final ServerLevel level;
    private static final long SURFACE = Interests.register("airport_surface",
        state -> AirportSurface.material(state) != AirportSurface.OTHER);
    private final BlockWatch.Handle watch;
    private static final long TOWER = Interests.register("airport_tower",
        state -> state.is(AirlineContent.AIRPORT_TOWER.get()));
    private static final long OCCLUSION = Interests.register("airport_occlusion", BlockState::canOcclude);
    private final BlockWatch.Handle towerWatch;
    private BlockWatch.Handle sightWatch;
    private BlockWatch.Handle approachWatch;
    private boolean complete;
    private boolean rebuild;
    private boolean surfaceDirty;
    private final Map<BlockPos, Boolean> visibility = new HashMap<>();
    private final Map<Long, Integer> heights = new HashMap<>();
    private final Map<Airport.End, Map<Long, Double>> endColumns = new HashMap<>();
    private List<Long> approachColumns;
    private int approachCursor;
    private Airport rawSurface;
    private AirportScan retainedGeometry;
    private List<TowerCoverage.Facility> retainedCoverage = List.of();
    private Set<BlockPos> dirtySight = Set.of();
    private List<TowerCoverage.Facility> coverage = List.of();
    private final AirportRegistry registry;
    private final BlockPos tower;
    private final BoundingBox frameBounds;
    private final List<TowerCoverage.Tower> towers;
    private boolean unchanged = true;
    private final Set<BlockPos> sight = new HashSet<>();
    private final Map<Long, Double> approach = new HashMap<>();
    private List<BlockPos> sightCells;
    private final Set<BlockPos> blocked = new HashSet<>();
    private int sightCursor;
    private CompletableFuture<Airport> jurisdiction;
    private final Map<BlockPos, Integer> concrete = new HashMap<>();
    private final Set<Long> loaded = new HashSet<>();
    private Iterator<Long> availability;
    private Long missingChunk;
    private final List<Airport.Problem> problems = new ArrayList<>();
    private int minChunkX;
    private int minChunkZ;
    private int maxChunkX;
    private int maxChunkZ;
    private final Set<Long> visited = new HashSet<>();
    private int region;
    private int chunkX;
    private int chunkZ;
    private int section;
    private int cell = -1;
    private CompletableFuture<Survey> survey;
    private Set<BlockPos> overlaps = Set.of();
    private Airport airport;
    private List<Airport.End> ends;
    private int end;
    private int distance = 1;
    private int across;
    private boolean copied;
    private int copySteps;
    private int copiedCells;

    AirportScan(ServerLevel level, BlockPos tower) {
        this.level = level;
        this.tower = tower;
        frameBounds = storageBounds(level, tower);
        towers = TowerDuty.group(level, tower);
        int minX = towers.stream().mapToInt(value -> value.pos().getX()).min().orElse(tower.getX());
        int maxX = towers.stream().mapToInt(value -> value.pos().getX()).max().orElse(tower.getX());
        int minZ = towers.stream().mapToInt(value -> value.pos().getZ()).min().orElse(tower.getZ());
        int maxZ = towers.stream().mapToInt(value -> value.pos().getZ()).max().orElse(tower.getZ());
        var box = frameBounds == null
            ? new BoundingBox(minX - VALIDATION_RADIUS, level.getMinBuildHeight(), minZ - VALIDATION_RADIUS,
                maxX + VALIDATION_RADIUS, level.getMaxBuildHeight() - 1, maxZ + VALIDATION_RADIUS)
            : new BoundingBox(Math.max(minX - VALIDATION_RADIUS, frameBounds.minX()),
                Math.max(level.getMinBuildHeight(), frameBounds.minY()),
                Math.max(minZ - VALIDATION_RADIUS, frameBounds.minZ()),
                Math.min(maxX + VALIDATION_RADIUS, frameBounds.maxX()),
                Math.min(level.getMaxBuildHeight() - 1, frameBounds.maxY()),
                Math.min(maxZ + VALIDATION_RADIUS, frameBounds.maxZ()));
        registry = AirportRegistry.of(level);
        watch = BlockWatch.immediate(level, BlockWatch.Shape.columns(towers.stream().map(TowerCoverage.Tower::pos).toList(),
            VALIDATION_RADIUS, box), SURFACE,
            changes -> registry.changed(this, changes, Dependency.SURFACE));
        towerWatch = BlockWatch.immediate(level, BlockWatch.Shape.cells(towers.stream()
            .map(TowerCoverage.Tower::pos).toList()), TOWER, changes -> registry.changed(this, changes, Dependency.TOWER));
        AirportScan previous = registry.dependency(tower);
        if (previous != null && previous.reusable(towers, frameBounds)) {
            concrete.putAll(previous.concrete);
            loaded.addAll(previous.loaded);
            retainedGeometry = previous;
            rawSurface = previous.surfaceDirty ? null : previous.rawSurface;
            copied = true;
            if (concrete.size() > Airport.MAX_SURFACE_BLOCKS) {
                oversized();
            }
        } else {
            region();
        }
        for (var member : towers) {
            if (!level.hasChunkAt(member.pos())) {
                unloaded(member.pos());
            }
        }
        registry.watch(this);
    }

    private void region() {
        BlockPos center = towers.get(region).pos();
        minChunkX = (center.getX() - VALIDATION_RADIUS) >> 4;
        minChunkZ = (center.getZ() - VALIDATION_RADIUS) >> 4;
        maxChunkX = (center.getX() + VALIDATION_RADIUS) >> 4;
        maxChunkZ = (center.getZ() + VALIDATION_RADIUS) >> 4;
        chunkX = minChunkX;
        chunkZ = minChunkZ;
    }

    void closeWatch() {
        watch.close();
        towerWatch.close();
        if (sightWatch != null) {
            sightWatch.close();
        }
        if (approachWatch != null) {
            approachWatch.close();
        }
    }

    boolean unchanged() {
        return unchanged;
    }

    void invalidate() {
        unchanged = false;
    }

    boolean needsSurvey() {
        // A restored full ticket can cancel a pending unload without running post-load.
        // Recheck one missing chunk in the periodic pass, without forcing a load.
        if (missingChunk != null && level.hasChunk(ChunkPos.getX(missingChunk), ChunkPos.getZ(missingChunk))) {
            return true;
        }
        var bounds = storageBounds(level, tower);
        return !sameBounds(frameBounds, bounds) || !metadata(towers).equals(metadata(TowerDuty.group(level, tower)));
    }

    private static List<TowerCoverage.Tower> metadata(List<TowerCoverage.Tower> values) {
        return values.stream().map(value -> new TowerCoverage.Tower(value.pos(), value.facing(),
            value.colony(), false)).toList();
    }

    // Frame bounds are local, but scans and block watches use the level's storage coordinates.
    private static BoundingBox storageBounds(ServerLevel level, BlockPos tower) {
        return WorldSpaces.containing(level, tower)
            .flatMap(frame -> frame.bounds().map(box -> box.moved(frame.storageOrigin().getX(),
                frame.storageOrigin().getY(), frame.storageOrigin().getZ())))
            .orElse(null);
    }

    private static boolean sameBounds(BoundingBox a, BoundingBox b) {
        return a == b || a != null && b != null && a.minX() == b.minX() && a.minY() == b.minY()
            && a.minZ() == b.minZ() && a.maxX() == b.maxX() && a.maxY() == b.maxY() && a.maxZ() == b.maxZ();
    }

    private boolean reusable(List<TowerCoverage.Tower> next, BoundingBox bounds) {
        return complete && !rebuild && rawSurface != null && sameBounds(frameBounds, bounds)
            && towers.stream().map(TowerCoverage.Tower::pos).toList()
                .equals(next.stream().map(TowerCoverage.Tower::pos).toList());
    }

    boolean changed(BlockWatch.Change change, Dependency dependency) {
        if (change.rebuild()) {
            rebuild = true;
            return true;
        }
        BlockPos pos = change.cell();
        BlockState before = change.before();
        BlockState after = change.after();
        return switch (dependency) {
            case SURFACE -> {
                int material = AirportSurface.material(after);
                if (AirportSurface.material(before) == material) {
                    yield false;
                }
                if (complete && !rebuild && rawSurface != null) {
                    if (material == AirportSurface.OTHER) {
                        concrete.remove(pos);
                    } else {
                        concrete.put(pos, material);
                    }
                    surfaceDirty = true;
                }
                yield true;
            }
            case TOWER -> before.getBlock() != after.getBlock()
                || before.getValue(AirportTowerBlock.FACING) != after.getValue(AirportTowerBlock.FACING);
            case SIGHT -> {
                // Unknown or dynamic occlusion shapes must be read again outside the setter.
                if (visibilityChanged(pos, before, after)) {
                    if (complete) {
                        visibility.remove(pos);
                    }
                    yield true;
                }
                yield false;
            }
            case APPROACH -> {
                Double plane = approach.get(ChunkPos.asLong(pos.getX(), pos.getZ()));
                if (plane != null && pos.getY() + 1 > plane && before.isAir() != after.isAir()) {
                    if (complete) {
                        heights.remove(ChunkPos.asLong(pos.getX(), pos.getZ()));
                    }
                    yield true;
                }
                yield false;
            }
        };
    }

    enum Dependency { SURFACE, TOWER, SIGHT, APPROACH }

    private void watchSight() {
        sightWatch = BlockWatch.immediate(level, BlockWatch.Shape.cells(sight), OCCLUSION,
            changes -> registry.changed(this, changes, Dependency.SIGHT));
    }

    private void watchApproach() {
        Set<BlockPos> read = new HashSet<>();
        approach.forEach((column, height) -> {
            int x = ChunkPos.getX(column);
            int z = ChunkPos.getZ(column);
            for (int y = Math.max(level.getMinBuildHeight(), (int) Math.floor(height)); y < level.getMaxBuildHeight(); y++) {
                BlockPos at = new BlockPos(x, y, z);
                if (!outsideFrame(at)) {
                    read.add(at);
                }
            }
        });
        approachWatch = BlockWatch.immediate(level, BlockWatch.Shape.cells(read), Interests.NON_AIR,
            changes -> registry.changed(this, changes, Dependency.APPROACH));
    }

    private static boolean visibilityChanged(BlockPos pos, BlockState before, BlockState after) {
        if (before.getBlock().hasDynamicShape() || after.getBlock().hasDynamicShape()
                || !BuiltInRegistries.BLOCK.getKey(before.getBlock())
                    .getNamespace().equals("minecraft")
                || !BuiltInRegistries.BLOCK.getKey(after.getBlock())
                    .getNamespace().equals("minecraft")) {
            return true;
        }
        try {
            return TowerCoverage.blocksSight(before, EmptyBlockGetter.INSTANCE, pos)
                != TowerCoverage.blocksSight(after, EmptyBlockGetter.INSTANCE, pos);
        } catch (RuntimeException dynamicShape) {
            return true;
        }
    }

    ServerLevel level() {
        return level;
    }

    BlockPos tower() {
        return tower;
    }

    boolean advance(Executor worker) {
        if (!copied) {
            copyStep();
            return false;
        }
        if (airport != null && survey == null) {
            return true;
        }
        if (survey == null) {
            Snapshot surface = new Snapshot(Collections.unmodifiableMap(concrete),
                Collections.unmodifiableSet(loaded), tower, towers.stream().map(TowerCoverage.Tower::pos).toList(),
                level.getMinBuildHeight(), level.getMaxBuildHeight());
            List<Airport> neighbors = AirportRegistry.of(level).neighbors(tower);
            Airport retained = rawSurface;
            List<BlockPos> retainedRays = retained != null && retainedGeometry != null
                && metadata(towers).equals(metadata(retainedGeometry.towers))
                ? List.copyOf(retainedGeometry.sight) : null;
            survey = CompletableFuture.supplyAsync(() -> {
                Airport found = retained == null
                    ? new AirportSurvey(surface, surface.cells().keySet(), tower, false).scan() : retained;
                if (retainedRays != null) {
                    return new Survey(found, AirportRegistry.overlapping(found, neighbors), retainedRays);
                }
                Set<BlockPos> samples = new HashSet<>();
                found.footprints().forEach(area -> samples.addAll(TowerCoverage.samples(area)));
                found.ground().edges().forEach(edge -> samples.addAll(TowerCoverage.samples(edge)));
                Set<BlockPos> rays = new HashSet<>();
                for (BlockPos sample : samples) {
                    for (TowerCoverage.Tower observer : towers) {
                        if (observer.geometry(sample) == null) {
                            rays.addAll(TowerCoverage.ray(observer.pos(), sample));
                        }
                    }
                }
                return new Survey(found, AirportRegistry.overlapping(found, neighbors), List.copyOf(rays));
            }, worker);
            return false;
        }
        if (!survey.isDone()) {
            return false;
        }
        if (airport == null) {
            Survey found = survey.join();
            airport = found.airport();
            rawSurface = airport;
            overlaps = found.overlaps();
            sightCells = found.sightCells();
            sightCells = sightCells.stream().filter(pos -> !outsideFrame(pos)).toList();
            sight.addAll(sightCells);
            watchSight();
            if (retainedGeometry != null && !retainedGeometry.rebuild) {
                visibility.putAll(retainedGeometry.visibility);
                visibility.keySet().retainAll(sight);
                if (rawSurface == retainedGeometry.rawSurface
                        && metadata(towers).equals(metadata(retainedGeometry.towers))) {
                    retainedCoverage = retainedGeometry.coverage;
                    Set<BlockPos> dirty = new HashSet<>(sight);
                    dirty.removeAll(visibility.keySet());
                    dirtySight = Set.copyOf(dirty);
                }
            }
            ends = airport.ends();
            problems.addAll(airport.flaws());
            across = ends.isEmpty() ? 0 : -ends.get(0).runway().width() / 2;
        }
        if (sightCursor < sightCells.size()) {
            BlockPos pos = sightCells.get(sightCursor++);
            if (visibility.containsKey(pos)) {
                if (visibility.get(pos)) {
                    blocked.add(pos);
                }
            } else if (!level.hasChunkAt(pos)) {
                copySteps++;
                unloaded(pos);
                blocked.add(pos);
            } else {
                copySteps++;
                copiedCells++;
                boolean obstacle = TowerCoverage.blocksSight(level.getBlockState(pos), level, pos);
                visibility.put(pos, obstacle);
                if (obstacle) {
                    blocked.add(pos);
                }
            }
            return false;
        }
        if (end < ends.size()) {
            approachStep();
            return false;
        }
        if (approachColumns == null) {
            watchApproach();
            if (retainedGeometry != null && !retainedGeometry.rebuild && !retainedGeometry.surfaceDirty) {
                heights.putAll(retainedGeometry.heights);
                heights.keySet().retainAll(approach.keySet());
            }
            retainedGeometry = null;
            approachColumns = List.copyOf(approach.keySet());
            return false;
        }
        if (approachCursor < approachColumns.size()) {
            long column = approachColumns.get(approachCursor++);
            if (!heights.containsKey(column)) {
                copySteps++;
                int x = ChunkPos.getX(column);
                int z = ChunkPos.getZ(column);
                LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) {
                    unloaded(tower, x >> 4, z >> 4);
                } else {
                    copiedCells++;
                    heights.put(column, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15) + 1);
                }
            }
            return false;
        }
        if (jurisdiction == null) {
            endColumns.forEach((runwayEnd, columns) -> {
                if (columns.entrySet().stream().anyMatch(entry ->
                        heights.getOrDefault(entry.getKey(), Integer.MIN_VALUE) > entry.getValue())) {
                    problems.add(new Airport.Problem(AirportFlaw.APPROACH_OBSTRUCTED, runwayEnd.threshold(),
                        runwayEnd.number()));
                }
            });
            Airport raw = airport.named("", List.copyOf(problems));
            Set<BlockPos> obstacles = Set.copyOf(blocked);
            jurisdiction = CompletableFuture.supplyAsync(
                () -> AirportJurisdiction.select(raw, towers, obstacles::contains, tower, retainedCoverage,
                    dirtySight), worker);
            return false;
        }
        if (!jurisdiction.isDone()) {
            return false;
        }
        // A chunk can lose its full ticket before the unload callback invalidates the watch.
        // Check even reused geometry, one chunk per budget step, without acquiring a ticket.
        if (availability == null) {
            availability = loaded.iterator();
        }
        if (!availability.hasNext()) {
            return true;
        }
        copySteps++;
        long chunk = availability.next();
        int x = ChunkPos.getX(chunk);
        int z = ChunkPos.getZ(chunk);
        if (!outsideFrameChunk(x, z) && !level.hasChunk(x, z)) {
            unloaded(tower, x, z);
            return true;
        }
        return false;
    }

    void releaseCopy() {
        complete = true;
        coverage = result().coverage();
        retainedCoverage = List.of();
        dirtySight = Set.of();
        rebuild |= problems.stream().anyMatch(problem -> problem.kind() == AirportFlaw.UNLOADED);
        retainedGeometry = null;
        if (rebuild || rawSurface == null) {
            concrete.clear();
            loaded.clear();
            visibility.clear();
            heights.clear();
        }
        availability = null;
        visited.clear();
        blocked.clear();
        survey = null;
        jurisdiction = null;
        airport = null;
        problems.clear();
        sightCells = null;
        ends = null;
        approachColumns = null;
        endColumns.clear();
    }

    boolean waiting() {
        return survey != null && !survey.isDone() || jurisdiction != null && !jurisdiction.isDone();
    }

    private record Survey(Airport airport, Set<BlockPos> overlaps, List<BlockPos> sightCells) {
    }

    Set<BlockPos> overlaps() {
        return overlaps;
    }

    Airport result() {
        Airport result = jurisdiction == null ? airport.named("", List.copyOf(problems)) : jurisdiction.join();
        if (problems.stream().anyMatch(problem -> problem.kind() == AirportFlaw.UNLOADED)
                && result.flaws().stream().noneMatch(problem -> problem.kind() == AirportFlaw.UNLOADED)) {
            List<Airport.Problem> flaws = new ArrayList<>(result.flaws());
            flaws.add(new Airport.Problem(AirportFlaw.UNLOADED, tower, ""));
            return result.named("", flaws);
        }
        return result;
    }

    boolean approachRead(BlockPos pos) {
        return heights.containsKey(ChunkPos.asLong(pos.getX(), pos.getZ()));
    }

    int copySteps() {
        return copySteps;
    }

    int copiedCells() {
        return copiedCells;
    }

    private void copyStep() {
        copySteps++;
        boolean intersects = towers.stream().anyMatch(value -> {
            int nearX = Math.max(chunkX << 4, Math.min(value.pos().getX(), (chunkX << 4) + 15));
            int nearZ = Math.max(chunkZ << 4, Math.min(value.pos().getZ(), (chunkZ << 4) + 15));
            return inside(value.pos(), new BlockPos(nearX, value.pos().getY(), nearZ), VALIDATION_RADIUS);
        });
        if (!intersects) {
            nextChunk();
            return;
        }
        if (section == 0 && cell == -1 && !visited.add(ChunkPos.asLong(chunkX, chunkZ))) {
            nextChunk();
            return;
        }
        if (outsideFrameChunk(chunkX, chunkZ)) {
            loaded.add(ChunkPos.asLong(chunkX, chunkZ));
            nextChunk();
            return;
        }
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            unloaded(towers.get(region).pos(), chunkX, chunkZ);
            nextChunk();
            return;
        }
        loaded.add(ChunkPos.asLong(chunkX, chunkZ));
        if (section >= chunk.getSectionsCount()) {
            nextChunk();
            return;
        }
        LevelChunkSection current = chunk.getSection(section);
        if (cell == -1) {
            if (!current.maybeHas(state -> AirportSurface.material(state) != AirportSurface.OTHER)) {
                section++;
                return;
            }
            cell = 0;
        }
        int x = cell & 15;
        int z = (cell >> 4) & 15;
        int y = cell >> 8;
        BlockPos pos = new BlockPos((chunkX << 4) + x, level.getSectionYFromSectionIndex(section) * 16 + y,
            (chunkZ << 4) + z);
        if (!outsideFrame(pos) && towers.stream().anyMatch(value -> inside(value.pos(), pos, VALIDATION_RADIUS))) {
            copiedCells++;
            var state = current.getBlockState(x, y, z);
            int material = AirportSurface.material(state);
            if (material != AirportSurface.OTHER) {
                concrete.put(pos, material);
                if (concrete.size() > Airport.MAX_SURFACE_BLOCKS) {
                    oversized();
                    return;
                }
            }
        }
        cell++;
        if (cell == 4096) {
            cell = -1;
            section++;
        }
    }

    private void oversized() {
        airport = new Airport("", tower, List.of(), List.of(), List.of(), GroundGraph.empty(), List.of());
        problems.add(new Airport.Problem(AirportFlaw.SURVEY_TOO_LARGE, tower, ""));
        copied = true;
    }

    private void nextChunk() {
        cell = -1;
        section = 0;
        chunkZ++;
        if (chunkZ > maxChunkZ) {
            chunkZ = minChunkZ;
            chunkX++;
        }
        if (chunkX > maxChunkX) {
            region++;
            copied = region >= towers.size();
            if (!copied) {
                region();
            }
        }
    }

    private void approachStep() {
        Airport.End runwayEnd = ends.get(end);
        double angle = Math.toRadians(runwayEnd.approach().outward());
        double dx = Math.sin(angle);
        double dz = -Math.cos(angle);
        BlockPos pos = BlockPos.containing(runwayEnd.threshold().getX() + 0.5 + dx * distance - dz * across,
            runwayEnd.threshold().getY(), runwayEnd.threshold().getZ() + 0.5 + dz * distance + dx * across);
        double plane = runwayEnd.threshold().getY() + 1 + (double) distance / Airport.APPROACH_SLOPE;
        if (!outsideFrame(pos)) {
            long column = ChunkPos.asLong(pos.getX(), pos.getZ());
            approach.merge(column, plane, Math::min);
            endColumns.computeIfAbsent(runwayEnd, ignored -> new HashMap<>()).merge(column, plane, Math::min);
        }
        across++;
        if (across > runwayEnd.runway().width() / 2) {
            across = -runwayEnd.runway().width() / 2;
            distance++;
        }
        if (distance > Airport.APPROACH_LENGTH) {
            end++;
            distance = 1;
            if (end < ends.size()) {
                across = -ends.get(end).runway().width() / 2;
            }
        }
    }

    private boolean outsideFrameChunk(int x, int z) {
        return frameBounds != null && ((x << 4) > frameBounds.maxX()
            || (x << 4) + 15 < frameBounds.minX() || (z << 4) > frameBounds.maxZ()
            || (z << 4) + 15 < frameBounds.minZ());
    }

    private boolean outsideFrame(BlockPos pos) {
        return frameBounds != null && !frameBounds.isInside(pos);
    }

    private void unloaded(BlockPos pos) {
        unloaded(pos, pos.getX() >> 4, pos.getZ() >> 4);
    }

    private void unloaded(BlockPos pos, int x, int z) {
        if (missingChunk == null) {
            missingChunk = ChunkPos.asLong(x, z);
        }
        if (problems.stream().noneMatch(problem -> problem.kind() == AirportFlaw.UNLOADED
                && problem.pos().equals(pos))) {
            problems.add(new Airport.Problem(AirportFlaw.UNLOADED, pos, ""));
        }
    }

    static boolean inside(BlockPos tower, BlockPos pos) {
        return inside(tower, pos, Airport.RADIUS);
    }

    private static boolean inside(BlockPos tower, BlockPos pos, int radius) {
        long dx = (long) pos.getX() - tower.getX();
        long dz = (long) pos.getZ() - tower.getZ();
        return dx * dx + dz * dz <= (long) radius * radius;
    }

    record Snapshot(Map<BlockPos, Integer> cells, Set<Long> chunks, BlockPos tower, List<BlockPos> towers,
                    int minY, int maxY)
            implements AirportSurface {
        @Override
        public int material(BlockPos pos) {
            return cells.getOrDefault(pos, OTHER);
        }

        @Override
        public boolean loaded(BlockPos pos) {
            return pos.getY() >= minY && pos.getY() < maxY && towers.stream().anyMatch(value -> inside(value, pos, VALIDATION_RADIUS))
                && chunks.contains(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        }
    }
}
