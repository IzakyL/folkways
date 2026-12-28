package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

// Shared by a colony: one bounded, incremental survey at a time, never a room scan per resident.
public final class HousingRooms {
    public enum Grade {
        PENDING(-1, 0), NOT_A_ROOM(0, -6), MODEST(1, 0), DECENT(2, 3), FINE(3, 6), SPLENDID(4, 10);
        public final int tier;
        public final int mood;

        Grade(int tier, int mood) {
            this.tier = tier;
            this.mood = mood;
        }

        static Grade ofTier(int tier) {
            return values()[tier + 1];
        }

        public Component title() {
            return Component.translatable("folkways.housing." + name().toLowerCase(Locale.ROOT));
        }
    }

    public record Room(Grade grade, int area, int beds, int furnishings, boolean lit, boolean entrance,
                boolean mixed, String problem, int completeness, int spaciousness, int comfort, BlockPos mixedBlock,
                Component use, Component suggestion) {
        public Component title() {
            return Component.translatable("folkways.housing.title", grade.title(), use);
        }

        public Component scores() {
            int cap = Math.min(completeness, Math.min(spaciousness, comfort)) + 1;
            boolean capped = grade.tier == cap && (completeness + spaciousness + comfort) / 3 > cap;
            var scores = Component.translatable("folkways.housing.details", completeness, spaciousness, comfort);
            if (capped) {
                scores.append(Component.translatable("folkways.housing.cap"));
            }
            return scores;
        }

        public Component description() {
            return title().copy().append(" · ").append(scores());
        }

        public Component advice() {
            return suggestion;
        }
    }

    public record Cached(Room room, BlockPos anchor, Set<BlockPos> beds, Set<BlockPos> cells, Set<BlockPos> signs,
                  Set<BlockPos> attached, Vec3 center, long checked, Set<String> uses, BlockPos door, String useId, Map<String, Integer> criteria,
                  String region, Set<BlockPos> regionCells) {
    }
    private final Map<ResourceKey<Level>, Map<BlockPos, Cached>> rooms = new HashMap<>();
    // A cell can belong to more than one room, e.g. a barrel in a shared partition wall; each room counts it.
    private final Map<ResourceKey<Level>, Map<BlockPos, Set<Cached>>> interiors = new HashMap<>();
    private Survey survey;
    private static final long ROOM_CONTENT = Interests.register("room_content",
        state -> state.getBlock() instanceof net.minecraft.world.level.block.SignBlock
            || RoomUses.all().stream().anyMatch(use -> anchorMatches(use, state)
                || use.needs().stream().anyMatch(state::is)));
    private final Map<Cached, BlockWatch.Handle> roomWatches = new IdentityHashMap<>();
    private static final int SPACE_STALE = 1200;

    private record SpaceKey(RoomUses.Use use, Set<BlockPos> cells, int hash) {
        SpaceKey(RoomUses.Use use, Set<BlockPos> cells) {
            this(use, cells, cells.hashCode());
        }

        @Override
        public int hashCode() {
            return 31 * use.hashCode() + hash;
        }
    }

    private static final class OpenSpace {
        final ServerLevel level;
        final SpaceKey key;
        final Set<Long> sections = new HashSet<>();
        Cached cached;
        long checked = Long.MIN_VALUE;
        boolean queued;
        boolean dirty;
        Set<BlockPos> stores;
        SpaceCriteria.Survey survey;
        SpaceCriteria.Survey counters;
        List<BlockWatch.Handle> watches = List.of();
        BlockWatch.Handle enclosureWatch;
        Set<BlockPos> enclosureRead = Set.of();

        void close() {
            watches.forEach(BlockWatch.Handle::close);
            if (enclosureWatch != null) {
                enclosureWatch.close();
            }
        }

        void watchEnclosure(boolean complete) {
            if (enclosureWatch == null) {
                return;
            }
            Set<BlockPos> read = new HashSet<>(survey.enclosureReads());
            if (!complete) {
                read.addAll(enclosureRead);
            }
            if (!enclosureRead.equals(read)) {
                enclosureRead = Set.copyOf(read);
                enclosureWatch.reshape(BlockWatch.Shape.cells(enclosureRead));
            }
        }
        final Set<BlockWatch.Change> changes = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<BlockPos> lightChanges = new HashSet<>();
        long lightDue;

        OpenSpace(ServerLevel level, SpaceKey key, Set<BlockPos> stores) {
            this.level = level;
            this.key = key;
            this.stores = stores;
            for (BlockPos at : key.cells()) {
                sections.add(SectionPos.asLong(at));
                sections.add(SectionPos.asLong(at.above()));
            }
        }

        boolean covers(BlockPos at) {
            return key.cells().contains(at) || key.cells().contains(at.below());
        }
    }

    private final Map<ResourceKey<Level>, Map<SpaceKey, OpenSpace>> openSpaces = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<Long, Set<OpenSpace>>> spaceIndex = new HashMap<>();
    private final ArrayDeque<OpenSpace> dirtySpaces = new ArrayDeque<>();
    private final Set<OpenSpace> changedSpaces = new LinkedHashSet<>();
    private final Set<OpenSpace> lightingSpaces = new LinkedHashSet<>();
    private int spaceSurveys;

    int spaceSurveys() {
        return spaceSurveys;
    }

    private void dirty(OpenSpace space) {
        space.dirty = true;
        if (!space.queued) {
            space.queued = true;
            dirtySpaces.addLast(space);
        }
    }

    private void changed(OpenSpace space, List<BlockWatch.Change> changes) {
        space.changes.addAll(changes);
        changedSpaces.add(space);
        var criteria = space.key.use().criteria();
        boolean light = criteria.contains("light") || criteria.contains("safety");
        boolean shelter = criteria.contains("shelter");
        for (var change : changes) {
            if (!change.rebuild() && (shelter || light && SpaceCriteria.affectsLight(change))) {
                space.lightChanges.add(change.cell());
                space.lightDue = space.level.getGameTime() + 5;
                lightingSpaces.add(space);
            }
        }
    }

    private void queueSamples(OpenSpace space) {
        if (!space.queued && space.counters.pending()) {
            space.survey = space.counters;
            space.queued = true;
            dirtySpaces.addLast(space);
        } else if (!space.queued) {
            space.cached = space.counters.result();
        }
    }

    public void refreshSpaces(ServerLevel level, Map<RoomUses.Use, List<Set<BlockPos>>> regions, Set<BlockPos> stores) {
        var previous = openSpaces.computeIfAbsent(level.dimension(), ignored -> new LinkedHashMap<>());
        var index = spaceIndex.computeIfAbsent(level.dimension(), ignored -> new HashMap<>());
        Map<SpaceKey, OpenSpace> next = new LinkedHashMap<>();
        Set<BlockPos> snapshot = Set.copyOf(stores);
        regions.forEach((use, areas) -> {
            for (Set<BlockPos> cells : areas) {
                if (cells.isEmpty()) {
                    continue;
                }
                var key = new SpaceKey(use, cells);
                if (next.containsKey(key)) {
                    continue;
                }
                OpenSpace space = previous.remove(key);
                if (space == null) {
                    key = new SpaceKey(use, Set.copyOf(cells));
                    space = new OpenSpace(level, key, snapshot);
                    for (long section : space.sections) {
                        index.computeIfAbsent(section, ignored -> new HashSet<>()).add(space);
                    }
                    OpenSpace watched = space;
                    space.watches = SpaceCriteria.watch(level, use, key.cells(), changes -> changed(watched, changes));
                    if (use.criteria().contains("enclosure")) {
                        space.enclosureWatch = BlockWatch.watch(level, BlockWatch.Shape.cells(Set.of()),
                            SpaceCriteria.enclosureInterest(), changes -> changed(watched, changes));
                    }
                    dirty(space);
                } else {
                    if (!space.stores.equals(snapshot) && use.criteria().contains("storage")) {
                        dirty(space);
                    }
                    space.stores = snapshot;
                    if (!space.queued && (level.getGameTime() - space.checked >= SPACE_STALE
                            || level.getGameTime() < space.checked)) {
                        dirty(space);
                    }
                }
                next.put(space.key, space);
            }
        });
        for (OpenSpace removed : previous.values()) {
            dirtySpaces.remove(removed);
            changedSpaces.remove(removed);
            lightingSpaces.remove(removed);
            removed.close();
            for (long section : removed.sections) {
                index.computeIfPresent(section, (ignored, spaces) -> {
                    spaces.remove(removed);
                    return spaces.isEmpty() ? null : spaces;
                });
            }
        }
        openSpaces.put(level.dimension(), next);
    }

    private void tickSpaces() {
        for (OpenSpace space : changedSpaces) {
            var changes = List.copyOf(space.changes);
            space.changes.clear();
            if (!space.queued && space.counters != null && space.counters.update(changes)) {
                queueSamples(space);
            } else {
                dirty(space);
            }
        }
        changedSpaces.clear();
        // The light engine propagates writes asynchronously. Sample immediately for responsive grades,
        // and sample affected light-dependent cells again a few ticks later, after propagation.
        lightingSpaces.removeIf(space -> {
            if (space.level.getGameTime() < space.lightDue || space.counters == null
                    || space.survey != null && space.survey != space.counters) {
                return false;
            }
            space.counters.recheckLight(space.lightChanges);
            space.lightChanges.clear();
            queueSamples(space);
            return true;
        });
        for (int budget = 64; budget > 0 && !dirtySpaces.isEmpty(); budget--) {
            OpenSpace space = dirtySpaces.element();
            if (space.survey == null) {
                space.survey = new SpaceCriteria.Survey(space.level, space.key.use(), space.key.cells(), space.stores);
                space.dirty = false;
                spaceSurveys++;
            }
            boolean complete = space.survey.step();
            space.watchEnclosure(complete);
            if (complete) {
                if (!space.dirty) {
                    space.cached = space.survey.result();
                }
                space.counters = space.survey;
                space.checked = space.level.getGameTime();
                space.survey = null;
                space.queued = false;
                dirtySpaces.removeFirst();
                if (space.dirty) {
                    dirty(space);
                }
            }
        }
    }

    public List<Cached> spacesAt(ServerLevel level, BlockPos at) {
        var result = new java.util.ArrayList<>(interiors.getOrDefault(level.dimension(), Map.of())
            .getOrDefault(at, Set.of()));
        for (OpenSpace space : spaceIndex.getOrDefault(level.dimension(), Map.of())
                .getOrDefault(SectionPos.asLong(at), Set.of())) {
            if (space.cached != null && space.covers(at)) {
                result.add(space.cached);
            }
        }
        return result;
    }

    public static int worldTier(ServerLevel level, BlockPos at, String use) {
        return BY_COLONY.values().stream().flatMap(rooms -> rooms.spacesAt(level, at).stream())
            .filter(space -> space.useId().equals(use)).mapToInt(space -> Math.max(0, space.room().grade().tier))
            .max().orElse(0);
    }

    public static double cropFactor(int tier) {
        return new double[]{1, 1, 1.05, 1.10, 1.20}[Math.max(0, tier)];
    }

    public static double breedingFactor(int tier) {
        return new double[]{1, 1, .95, .90, .85}[Math.max(0, tier)];
    }

    public static double workFactor(int tier) {
        return new double[]{1, 1, 1.03, 1.06, 1.10}[Math.max(0, tier)];
    }

    private static final Map<ServerLevel, Map<BlockPos, Cached>> CARDS = new WeakHashMap<>();
    // Each colony's rooms, for the view from above, which asks by colony.
    private static final Map<UUID, HousingRooms> BY_COLONY = new HashMap<>();
    /** How far from where the view from above looks its rooms are surveyed and shown. */
    private static final int LOOK_REACH = 48;
    private static final long ROOM_ANCHOR = Interests.register("room_anchor", HousingRooms::isAnchor);
    private static final int LOOK_ANCHORS = 16;
    /** How long an anchor the view asked about is kept although the colony does not hold it. */
    private static final int LOOK_KEPT = 1200;
    private final Map<BlockPos, Long> looked = new HashMap<>();
    private final ArrayDeque<BlockPos> wanted = new ArrayDeque<>();
    private ServerLevel lookedIn;
    private final Map<ServerLevel, Map<Long, AnchorSection>> anchorSections = new HashMap<>();

    private static boolean isAnchor(BlockState state) {
        return RoomUses.all().stream().anyMatch(use -> anchorMatches(use, state))
            && (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.PART) == BedPart.FOOT);
    }

    private static final class AnchorSection {
        final Map<BlockPos, BlockState> anchors = new HashMap<>();
        final BlockWatch.Handle watch;
        long used;

        AnchorSection(ServerLevel level, SectionPos pos) {
            watch = BlockWatch.watch(level, BlockWatch.Shape.box(BoundingBox.fromCorners(
                pos.origin(), pos.origin().offset(15, 15, 15))), ROOM_ANCHOR, changes -> {
                    for (var change : changes) {
                        if (change.reason() == BlockWatch.Reason.UNLOADED) {
                            anchors.clear();
                        } else if (change.rebuild()) {
                            scan(level, pos);
                        } else if (isAnchor(change.after())) {
                            anchors.put(change.cell(), change.after());
                        } else {
                            anchors.remove(change.cell());
                        }
                    }
                });
            scan(level, pos);
        }

        void scan(ServerLevel level, SectionPos pos) {
            anchors.clear();
            if (!level.hasChunk(pos.x(), pos.z())) {
                return;
            }
            var chunk = level.getChunk(pos.x(), pos.z());
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(pos.y()));
            if (!section.maybeHas(HousingRooms::isAnchor)) {
                return;
            }
            for (BlockPos at : BlockPos.betweenClosed(pos.origin(), pos.origin().offset(15, 15, 15))) {
                BlockState state = section.getBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15);
                if (isAnchor(state)) {
                    anchors.put(at.immutable(), state);
                }
            }
        }
    }

    /** Makes {@code rooms} the ones the view from above shows for that colony. */
    public static void register(UUID colony, HousingRooms rooms) {
        BY_COLONY.put(colony, rooms);
    }

    public static void unload(net.minecraft.world.level.LevelAccessor world) {
        if (!(world instanceof ServerLevel level)) {
            return;
        }
        for (HousingRooms housing : BY_COLONY.values()) {
            var sections = housing.anchorSections.remove(level);
            if (sections != null) {
                sections.values().forEach(section -> section.watch.close());
            }
            var in = housing.rooms.remove(level.dimension());
            if (in != null) {
                in.values().forEach(housing::closeRoomWatch);
            }
            housing.interiors.remove(level.dimension());
            var spaces = housing.openSpaces.remove(level.dimension());
            if (spaces != null) {
                spaces.values().forEach(OpenSpace::close);
                housing.dirtySpaces.removeAll(spaces.values());
                housing.changedSpaces.removeAll(spaces.values());
                housing.lightingSpaces.removeAll(spaces.values());
            }
            housing.spaceIndex.remove(level.dimension());
            if (housing.survey != null && housing.survey.level == level) {
                housing.survey.watch.close();
                housing.survey = null;
            }
            if (housing.lookedIn == level) {
                housing.lookedIn = null;
                housing.wanted.clear();
                housing.looked.clear();
            }
        }
        CARDS.remove(level);
    }

    public static Optional<HousingRooms> of(UUID colony) {
        return Optional.ofNullable(BY_COLONY.get(colony));
    }

    public static Optional<Cached> card(ServerLevel level, BlockPos anchor) {
        return Optional.ofNullable(CARDS.getOrDefault(level, Map.of()).get(anchor));
    }

    public static List<Cached> cards(ServerLevel level) {
        return CARDS.getOrDefault(level, Map.of()).values().stream().distinct().toList();
    }

    private static final Room PENDING = new Room(Grade.PENDING, 0, 0, 0, false, false, false, "pending",
        0, 0, 0, null, Component.translatable("folkways.housing.use.unknown"),
        Component.translatable("folkways.housing.reason.pending"));

    public Room get(ServerLevel level, BlockPos bed) {
        Cached cached = rooms.getOrDefault(level.dimension(), Map.of()).get(bed);
        return cached == null ? PENDING : cached.room();
    }

    public Room request(ServerLevel level, BlockPos bed) {
        Cached cached = rooms.getOrDefault(level.dimension(), Map.of()).get(bed);
        if (RoomUses.all().stream().anyMatch(use -> level.isLoaded(bed) && anchorMatches(use, level.getBlockState(bed)))
                && (cached == null || level.getGameTime() - cached.checked() >= 600)
                && survey == null && level.isLoaded(bed)) {
            survey = new Survey(level, bed);
        }
        return get(level, bed);
    }

    public List<Cached> surveyed(ServerLevel level) {
        Set<Cached> kept = Collections.newSetFromMap(new IdentityHashMap<>());
        kept.addAll(rooms.getOrDefault(level.dimension(), Map.of()).values());
        return kept.stream()
            .filter(cached -> cached.room().grade() != Grade.PENDING)
            .sorted(Comparator.comparing(Cached::anchor)).toList();
    }

    public List<Cached> surveyedSpaces(ServerLevel level) {
        return java.util.stream.Stream.concat(surveyed(level).stream(),
            openSpaces.getOrDefault(level.dimension(), Map.of()).values().stream()
                .map(space -> space.cached).filter(java.util.Objects::nonNull)).toList();
    }

    public Map<Cached, Set<BlockPos>> signsOf(ServerLevel level) {
        List<Cached> surveyed = surveyed(level);
        Map<BlockPos, Cached> owners = new HashMap<>();
        Map<Cached, Set<BlockPos>> signs = new LinkedHashMap<>();
        for (Cached room : surveyed) {
            signs.put(room, new HashSet<>());
            for (BlockPos at : room.signs()) { owners.putIfAbsent(at, room); }
        }
        Set<BlockPos> inside = Set.copyOf(owners.keySet());
        for (Cached room : surveyed) {
            for (BlockPos at : room.attached()) {
                if (inside.contains(at) || !level.isLoaded(at)) { continue; }
                BlockState state = level.getBlockState(at);
                Direction facing;
                if (state.getBlock() instanceof WallSignBlock) {
                    facing = state.getValue(WallSignBlock.FACING);
                } else if (state.getBlock() instanceof WallHangingSignBlock) {
                    facing = state.getValue(WallHangingSignBlock.FACING);
                } else {
                    continue;
                }
                Vec3 right = Vec3.atLowerCornerOf(facing.getOpposite().getClockWise().getNormal());
                Vec3 center = Vec3.atCenterOf(at);
                Comparator<Cached> order = Comparator.<Cached>comparingDouble(
                    candidate -> candidate.center().subtract(center).dot(right)).reversed()
                    .thenComparingDouble(candidate -> candidate.center().distanceToSqr(center)).thenComparing(Cached::anchor);
                Cached previous = owners.get(at);
                if (previous == null || order.compare(room, previous) < 0) { owners.put(at, room); }
            }
        }
        owners.forEach((at, room) -> signs.get(room).add(at));
        signs.replaceAll((room, owned) -> Set.copyOf(owned));
        return signs;
    }

    public void tick() {
        tickSpaces();
        anchorSections.forEach((level, sections) -> sections.values().removeIf(section -> {
            if (level.getGameTime() - section.used > LOOK_KEPT || level.getGameTime() < section.used) {
                section.watch.close();
                return true;
            }
            return false;
        }));
        // The view from above waits for the colony's own beds, which are asked for before every tick.
        while (survey == null && !wanted.isEmpty()) {
            request(lookedIn, wanted.removeFirst());
        }
        if (survey != null && survey.dirty) {
            var old = survey;
            old.watch.close();
            survey = old.level.isLoaded(old.anchor) ? new Survey(old.level, old.anchor) : null;
        }
        if (survey == null || !survey.step(64)) {
            return;
        }
        Cached result = survey.result();
        Map<BlockPos, Cached> in = rooms.computeIfAbsent(survey.level.dimension(), ignored -> new HashMap<>());
        var inside = interiors.computeIfAbsent(survey.level.dimension(), ignored -> new HashMap<>());
        Set<Cached> previous = Collections.newSetFromMap(new IdentityHashMap<>());
        for (BlockPos anchor : survey.anchors.keySet()) {
            if (in.containsKey(anchor)) {
                previous.add(in.get(anchor));
            }
        }
        if (in.containsKey(survey.anchor)) {
            previous.add(in.get(survey.anchor));
        }
        for (Cached cached : previous) {
            invalidateRoom(survey.level, cached);
        }
        for (BlockPos bed : survey.anchors.keySet()) {
            in.put(bed, result);
            CARDS.computeIfAbsent(survey.level, unused -> new HashMap<>()).put(bed, result);
        }
        in.put(survey.anchor, result);
        enter(inside, result);
        Fields.room(survey.level, result.cells(), !survey.pending && !survey.exposed && survey.entrance && survey.lit,
            survey.sources);
        ServerLevel surveyedLevel = survey.level;
        Set<BlockPos> read = new HashSet<>(survey.read);
        read.addAll(survey.seen);
        read.addAll(survey.attached);
        for (BlockPos at : survey.seen) {
            read.add(at.below());
            read.add(at.above());
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                read.add(at.relative(direction));
            }
        }
        roomWatches.put(result, BlockWatch.watch(surveyedLevel, BlockWatch.Shape.cells(read),
            Interests.SOLID | Interests.PASSABLE | Interests.DOOR | Interests.LIGHT_EMITTING | Interests.BED
                | Fields.FIELD_INTEREST | ROOM_CONTENT,
            changes -> invalidateRoom(surveyedLevel, result)));
        survey.watch.close();
        survey = null;
    }

    private void closeRoomWatch(Cached cached) {
        BlockWatch.Handle watch = roomWatches.remove(cached);
        if (watch != null) {
            watch.close();
        }
    }

    private void invalidateRoom(ServerLevel level, Cached cached) {
        closeRoomWatch(cached);
        var inside = interiors.get(level.dimension());
        if (inside != null) {
            leave(inside, cached);
        }
        Fields.room(level, cached.cells(), false);
        CARDS.computeIfAbsent(level, unused -> new HashMap<>()).values().removeIf(value -> value == cached);
        var in = rooms.get(level.dimension());
        if (in != null) {
            in.values().removeIf(value -> value == cached);
        }
    }

    public boolean comfortableAt(ServerLevel level, BlockPos at) {
        Set<Cached> by = interiors.getOrDefault(level.dimension(), Map.of()).getOrDefault(at, Set.of());
        return by.stream().anyMatch(cached -> cached.room().grade().tier >= Grade.DECENT.tier);
    }

    private static void enter(Map<BlockPos, Set<Cached>> inside, Cached cached) {
        cached.cells().forEach(at -> inside.computeIfAbsent(at, ignored -> Collections.newSetFromMap(new IdentityHashMap<>()))
            .add(cached));
    }

    private static void leave(Map<BlockPos, Set<Cached>> inside, Cached cached) {
        cached.cells().forEach(at -> inside.computeIfPresent(at, (ignored, by) -> {
            by.remove(cached);
            return by.isEmpty() ? null : by;
        }));
    }

    public void retain(ServerLevel level, Set<BlockPos> registered) {
        Map<BlockPos, Cached> in = rooms.get(level.dimension());
        if (in != null) {
            Set<Cached> before = new HashSet<>(in.values());
            if (!in.keySet().removeIf(at -> !registered.contains(at) && !looked.containsKey(at)
                    && level.isLoaded(at) && level.getBlockState(at).is(BlockTags.BEDS))) {
                return;
            }
            before.removeAll(in.values());
            before.forEach(cached -> {
                closeRoomWatch(cached);
                Fields.room(level, cached.cells(), false);
            });
            CARDS.computeIfAbsent(level, unused -> new HashMap<>()).values().removeIf(before::contains);
            var inside = interiors.computeIfAbsent(level.dimension(), ignored -> new HashMap<>());
            inside.clear();
            Set<Cached> kept = Collections.newSetFromMap(new IdentityHashMap<>());
            kept.addAll(in.values());
            kept.forEach(cached -> enter(inside, cached));
        }
    }

    public void clear() {
        for (var level : CARDS.keySet()) {
            var owned = rooms.getOrDefault(level.dimension(), Map.of()).values();
            owned.forEach(cached -> Fields.room(level, cached.cells(), false));
            CARDS.get(level).values().removeIf(owned::contains);
        }
        rooms.clear();
        roomWatches.values().forEach(BlockWatch.Handle::close);
        roomWatches.clear();
        openSpaces.values().forEach(spaces -> spaces.values().forEach(OpenSpace::close));
        openSpaces.clear();
        spaceIndex.clear();
        dirtySpaces.clear();
        changedSpaces.clear();
        lightingSpaces.clear();
        interiors.clear();
        if (survey != null) {
            survey.watch.close();
            survey = null;
        }
        anchorSections.values().forEach(sections -> sections.values().forEach(section -> section.watch.close()));
        anchorSections.clear();
        looked.clear();
        wanted.clear();
        lookedIn = null;
        BY_COLONY.values().removeIf(registered -> registered == this);
    }

    public static int grade(int completeness, int spaciousness, int comfort, boolean valid, boolean mixed) {
        if (!valid) {
            return 0;
        }
        return grade(List.of(completeness, spaciousness, comfort), true, mixed);
    }

    static int grade(java.util.Collection<Integer> scores, boolean valid, boolean mixed) {
        if (!valid || scores.isEmpty()) {
            return 0;
        }
        int lowest = scores.stream().mapToInt(Integer::intValue).min().orElse(0);
        int average = scores.stream().mapToInt(Integer::intValue).sum() / scores.size();
        return Math.min(mixed ? 1 : 4, Math.min(lowest + 1, average));
    }

    public static String validityHint(boolean roof, boolean entrance, boolean lit) {
        return !roof ? "roof" : !entrance ? "entrance" : !lit ? "light" : "complete";
    }

    /**
     * The surveyed rooms about {@code focus}, as far as {@code reach} and no farther than the view from above shows
     * them. It also finds the anchors there, a bed or a workstation whether or not the colony holds
     * it, and queues them to be surveyed one at a time after the colony's own beds, so rooms show without being asked
     * for first. Chunk sections holding no anchor are passed over by their palette.
     */
    public List<Cached> look(ServerLevel level, BlockPos focus, int reach) {
        long now = level.getGameTime();
        int radius = net.minecraft.util.Mth.clamp(reach, 8, LOOK_REACH);
        looked.values().removeIf(at -> now - at > LOOK_KEPT || now < at);
        lookedIn = level;
        wanted.clear();
        for (BlockPos at : anchorsNear(level, focus, radius)) {
            wanted.add(at);
            looked.put(at, now);
        }
        return java.util.stream.Stream.concat(surveyed(level).stream(),
            openSpaces.getOrDefault(level.dimension(), Map.of()).values().stream()
                .map(space -> space.cached).filter(java.util.Objects::nonNull))
            .filter(cached -> Math.abs(cached.center().x - focus.getX()) <= radius + 8
                && Math.abs(cached.center().z - focus.getZ()) <= radius + 8
                && Math.abs(cached.anchor().getY() - focus.getY()) <= 24)
            .sorted(Comparator.comparingDouble(cached -> cached.center().distanceToSqr(Vec3.atCenterOf(focus))))
            .toList();
    }

    private List<BlockPos> anchorsNear(ServerLevel level, BlockPos focus, int radius) {
        return anchorsNear(level, focus, radius,
            state -> RoomUses.all().stream().anyMatch(use -> anchorMatches(use, state)));
    }

    private List<BlockPos> anchorsNear(ServerLevel level, BlockPos focus, int radius,
            Predicate<BlockState> anchor) {
        List<BlockPos> found = new java.util.ArrayList<>();
        var sections = anchorSections.computeIfAbsent(level, ignored -> new HashMap<>());
        int bottom = Math.max(level.getMinSection(), (focus.getY() - 16) >> 4);
        int top = Math.min(level.getMaxSection() - 1, (focus.getY() + 16) >> 4);
        for (int cx = (focus.getX() - radius) >> 4; cx <= (focus.getX() + radius) >> 4; cx++) {
            for (int cz = (focus.getZ() - radius) >> 4; cz <= (focus.getZ() + radius) >> 4; cz++) {
                for (int sy = bottom; sy <= top; sy++) {
                    SectionPos pos = SectionPos.of(cx, sy, cz);
                    var section = sections.computeIfAbsent(pos.asLong(), ignored -> new AnchorSection(level, pos));
                    section.used = level.getGameTime();
                    section.anchors.forEach((at, state) -> {
                        if (Math.abs(at.getX() - focus.getX()) <= radius
                                && Math.abs(at.getZ() - focus.getZ()) <= radius
                                && Math.abs(at.getY() - focus.getY()) <= 16 && anchor.test(state)) {
                            found.add(at);
                        }
                    });
                }
            }
        }
        found.sort(Comparator.comparingDouble(at -> at.distSqr(focus)));
        return found.subList(0, Math.min(found.size(), LOOK_ANCHORS));
    }

    public void requestNearby(ServerLevel level, BlockPos at) {
        if (survey != null || interiors.getOrDefault(level.dimension(), Map.of()).containsKey(at)) {
            return;
        }
        for (BlockPos candidate : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 1, 2))) {
            request(level, candidate.immutable());
            if (survey != null) {
                return;
            }
        }
    }

    public double homeComfort(ServerLevel level, BlockPos bed) {
        Cached cached = rooms.getOrDefault(level.dimension(), Map.of()).get(bed);
        if (cached == null || cached.door() == null) {
            return 0;
        }
        double total = 0;
        int count = 0;
        for (BlockPos at : BlockPos.betweenClosed(cached.door().offset(-3, 0, -3),
                cached.door().offset(3, 0, 3))) {
            if (cached.cells().contains(at) || !level.isLoaded(at)) {
                continue;
            }
            total += Fields.value(level, Fields.COMFORT, at);
            count++;
        }
        return count == 0 ? 0 : total / count;
    }

    public Optional<Room> roomAt(ServerLevel level, BlockPos at) {
        return interiors.getOrDefault(level.dimension(), Map.of()).getOrDefault(at, Set.of()).stream()
            .map(Cached::room).max(java.util.Comparator.comparingInt(room -> room.grade().tier));
    }

    public int tierAt(ServerLevel level, BlockPos at, String serves) {
        return interiors.getOrDefault(level.dimension(), Map.of()).getOrDefault(at, Set.of()).stream()
            .filter(cached -> cached.uses().contains(serves))
            .mapToInt(cached -> Math.max(0, cached.room().grade().tier)).max().orElse(0);
    }

    private static final class Survey {
        final ServerLevel level;
        final BlockPos anchor;
        final ArrayDeque<BlockPos> open = new ArrayDeque<>();
        final Set<BlockPos> seen = new HashSet<>();
        final Set<BlockPos> read = new HashSet<>();
        final Set<BlockPos> cells = new HashSet<>();
        final Set<BlockPos> beds = new HashSet<>();
        final Set<BlockPos> signs = new HashSet<>();
        final Set<BlockPos> attached = new HashSet<>();
        final Set<TagKey<Block>> furnishings = new HashSet<>();
        final Map<BlockPos, RoomUses.Use> anchors = new HashMap<>();
        boolean exposed, pending, lit = true, entrance, mixed, dirty;
        final BlockWatch.Handle watch;
        BlockPos door;
        List<Fields.Source> sources = List.of();

        Survey(ServerLevel level, BlockPos bed) {
            this.level = level;
            this.anchor = bed.immutable();
            open.add(anchor);
            watch = BlockWatch.immediate(level, BlockWatch.Shape.cells(Set.of(anchor)), Interests.ANY,
                changes -> dirty = true);
        }

        boolean step(int budget) {
            while (budget-- > 0 && !open.isEmpty()) {
                BlockPos at = open.removeFirst();
                if (!seen.add(at)) { continue; }
                read.add(at);
                read.add(at.below());
                read.add(at.above());
                if (!level.isLoaded(at) || !level.isLoaded(at.above(12))) { pending = true; open.clear(); break; }
                if (Math.abs(at.getX() - anchor.getX()) > 32 || Math.abs(at.getZ() - anchor.getZ()) > 32
                        || cells.size() >= 1024) { pending = true; open.clear(); break; }
                BlockState state = level.getBlockState(at);
                sign(at);
                if (state.getBlock() instanceof DoorBlock) {
                    Direction facing = state.getValue(DoorBlock.FACING);
                    for (Direction side : List.of(facing, facing.getOpposite())) {
                        BlockPos feet = at.relative(side);
                        read.add(feet.below());
                        read.add(feet);
                        read.add(feet.above());
                    }
                    if (!level.isLoaded(at.relative(facing)) || !level.isLoaded(at.relative(facing.getOpposite()))) {
                        pending = true;
                        open.clear();
                        break;
                    }
                    if (Footing.withFeetAt(level, at.relative(facing))
                            && Footing.withFeetAt(level, at.relative(facing.getOpposite()))) {
                        entrance = true;
                        door = at;
                    }
                    boundary(at);
                    continue;
                }
                collect(at, state);
                boolean furniture = furniture(state) || state.getBlock() instanceof BedBlock;
                if (furniture && Footing.nearlyFullHeight(state.getCollisionShape(level, at))) {
                    // Full-height furniture counts as room area but forms a boundary like a wall.
                    if (Footing.holdsAbove(level, at.below())) {
                        cells.add(at);
                        if (!roof(at)) {
                            exposed = true;
                            open.clear();
                            break;
                        }
                        BlockPos lightAt = at.above();
                        // A stacked cabinet shares a floor cell with its bottom block. Read the light above
                        // the stack, not inside the opaque upper cabinet.
                        for (int y = 1; y <= 3; y++) {
                            read.add(at.above(y));
                        }
                        while (lightAt.getY() - at.getY() < 3
                                && furniture(level.getBlockState(lightAt))
                                && Footing.nearlyFullHeight(level.getBlockState(lightAt).getCollisionShape(level, lightAt))) {
                            lightAt = lightAt.above();
                        }
                        // A cabinet built into a wall may have no exposed top; its room lighting comes from
                        // the open floor cells instead of the solid block above it.
                        if (!Footing.nearlyFullHeight(level.getBlockState(lightAt).getCollisionShape(level, lightAt))
                                && level.getMaxLocalRawBrightness(lightAt) < 8) {
                            lit = false;
                        }
                    }
                    if (at.equals(anchor)) {
                        for (Direction side : Direction.Plane.HORIZONTAL) {
                            open.add(at.relative(side));
                        }
                    }
                    boundary(at);
                    continue;
                }
                if (!furniture && !state.getCollisionShape(level, at).isEmpty()) { boundary(at); continue; }
                if (!furniture && !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
                    boundary(at); continue;
                }
                if (!Footing.holdsAbove(level, at.below())) {
                    // An open stairwell is a boundary between floors; an opening to the outdoors has no roof.
                    if (!roof(at)) { exposed = true; open.clear(); break; }
                    continue;
                }
                cells.add(at);
                if (!roof(at)) { exposed = true; open.clear(); break; }
                if (level.getMaxLocalRawBrightness(at) < 8) { lit = false; }
                for (Direction side : Direction.Plane.HORIZONTAL) { open.add(at.relative(side)); }
            }
            watch.reshape(BlockWatch.Shape.cells(read));
            return open.isEmpty();
        }

        boolean roof(BlockPos at) {
            for (int y = 1; y <= 12; y++) {
                BlockPos above = at.above(y);
                read.add(above);
                BlockState state = level.getBlockState(above);
                if (state.is(tag("lighting"))) { furnishings.add(tag("lighting")); }
                // Small fixtures and signs hang below the roof.
                boolean fixture = state.is(tag("lighting"))
                    && !Footing.nearlyFullHeight(state.getCollisionShape(level, above));
                boolean sign = level.getBlockEntity(above) instanceof SignBlockEntity;
                if (y >= 2 && !state.is(BlockTags.LEAVES) && !state.is(Blocks.BARRIER)
                        && !fixture && !sign
                        && !state.getCollisionShape(level, above).isEmpty()) { return true; }
                if (sign) { signs.add(above.immutable()); }
            }
            return false;
        }

        void sign(BlockPos at) {
            if (level.getBlockEntity(at) instanceof SignBlockEntity) { signs.add(at.immutable()); }
        }

        void boundary(BlockPos at) {
            for (int y = 0; y <= 2; y++) {
                BlockPos support = at.above(y);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos neighbour = support.relative(side);
                    read.add(neighbour);
                    if (!level.isLoaded(neighbour)) { continue; }
                    BlockState state = level.getBlockState(neighbour);
                    if (state.getBlock() instanceof WallSignBlock
                            && state.getValue(WallSignBlock.FACING) == side) {
                        attached.add(neighbour);
                    } else if (state.getBlock() instanceof WallHangingSignBlock
                            && state.getValue(WallHangingSignBlock.FACING).getAxis() != side.getAxis()) {
                        // Hanging signs attach along their crossbar, on either side of their facing.
                        attached.add(neighbour);
                    }
                }
            }
        }

        void collect(BlockPos at, BlockState state) {
            for (RoomUses.Use use : RoomUses.all()) {
                for (TagKey<Block> need : use.needs()) {
                    if (state.is(need)) {
                        furnishings.add(need);
                    }
                }
                if (anchorMatches(use, state) && (!(state.getBlock() instanceof BedBlock)
                        || state.getValue(BedBlock.PART) == BedPart.FOOT)) {
                    anchors.put(at, use);
                }
            }
            if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.FOOT) {
                beds.add(at);
            }
        }

        Cached result() {
            Set<RoomUses.Use> uses = Set.copyOf(anchors.values());
            RoomUses.Use primary = anchors.get(anchor);
            if (primary == null) {
                primary = uses.stream().findFirst().orElse(null);
            }
            RoomUses.Use own = primary;
            BlockPos offending = anchors.entrySet().stream().filter(entry -> !entry.getValue().equals(own))
                .map(Map.Entry::getKey).sorted().findFirst().orElse(null);
            mixed = uses.size() > 1;
            int completeness = primary == null ? 0 : primary.needs().isEmpty() ? 4
                : 4 * (int) primary.needs().stream().filter(furnishings::contains).count() / primary.needs().size();
            int area = cells.size() / Math.max(1, anchors.size());
            int spaciousness = area >= 12 ? 4 : area >= 9 ? 3 : area >= 6 ? 2 : area >= 4 ? 1 : 0;
            sources = Fields.roomSources(level, cells);
            int comfort = Fields.roomComfort(level, cells, sources);
            comfort = net.minecraft.util.Mth.clamp(comfort, 0, 4);
            Map<String, Integer> criteria = new LinkedHashMap<>();
            Map<String, Integer> available = Map.of("completeness", completeness, "spaciousness", spaciousness, "comfort", comfort);
            if (primary != null) {
                primary.criteria().forEach(name -> criteria.put(name, available.getOrDefault(name, 0)));
            }
            int tier = HousingRooms.grade(criteria.values(), !pending && !exposed && lit && entrance, mixed);
            Grade grade = pending ? Grade.PENDING : Grade.ofTier(tier);
            String reason = pending ? "pending" : validityHint(!exposed, entrance, lit);
            if (mixed) {
                reason = "mixed";
            } else if (reason.equals("complete") && tier < 4) {
                reason = comfort <= completeness && comfort <= spaciousness ? "comfort"
                    : completeness <= spaciousness ? "furnishings" : "area";
            }
            Component use = Component.translatable("folkways.housing.use." + (primary == null ? "unknown" : (primary.serves().size() == 1 && !primary.serves().get(0).contains(":")
                ? primary.serves().get(0) : (primary.id().getPath().equals("workshop") ? "work" : primary.id().getPath()))));
            Component suggestion = Component.translatable("folkways.housing.reason." + reason);
            if (reason.equals("mixed") && offending != null) {
                suggestion = Component.translatable("folkways.housing.reason.mixed", level.getBlockState(offending).getBlock().getName());
            } else if (reason.equals("furnishings") && primary != null) {
                var missing = primary.needs().stream().filter(need -> !furnishings.contains(need)).findFirst().orElseThrow();
                Block block = BuiltInRegistries.BLOCK.getTag(missing).flatMap(tag -> tag.stream().findFirst())
                    .map(holder -> holder.value()).orElse(Blocks.AIR);
                int next = 4 * ((int) primary.needs().stream().filter(furnishings::contains).count() + 1) / primary.needs().size();
                suggestion = Component.translatable("folkways.housing.reason.furnishings", block.getName(), next,
                    Grade.ofTier(HousingRooms.grade(next, spaciousness, comfort, true, false)).title());
            } else if (reason.equals("area")) {
                int required = new int[]{4, 6, 9, 12}[spaciousness] * anchors.size() - cells.size();
                suggestion = Component.translatable("folkways.housing.reason.area", required, spaciousness + 1,
                    Grade.ofTier(HousingRooms.grade(completeness, spaciousness + 1, comfort, true, false)).title());
            } else if (reason.equals("comfort")) {
                var improvement = Fields.improvement(level, cells, sources, comfort);
                suggestion = Component.translatable("folkways.housing.reason.comfort", improvement.block().getName(),
                    improvement.score(), Grade.ofTier(HousingRooms.grade(completeness, spaciousness,
                        improvement.score(), true, false)).title());
            }
            Vec3 center = Vec3.ZERO;
            for (BlockPos at : cells) { center = center.add(Vec3.atCenterOf(at)); }
            center = cells.isEmpty() ? Vec3.atCenterOf(anchor) : center.scale(1.0 / cells.size());
            Room room = new Room(grade, cells.size(), beds.size(), furnishings.size(), lit, entrance,
                mixed, reason, completeness, spaciousness, comfort, offending, use, suggestion);
            return new Cached(room,
                anchor, Set.copyOf(beds), Set.copyOf(cells), Set.copyOf(signs), Set.copyOf(attached), center,
                level.getGameTime(), uses.stream().flatMap(kind -> kind.serves().stream()).collect(Collectors.toSet()), door,
                primary == null ? "unknown" : primary.id().getPath(),
                Collections.unmodifiableMap(criteria),
                "enclosed", Set.copyOf(cells));
        }
    }

    private static TagKey<Block> tag(String category) {
        return TagKey.create(Registries.BLOCK,
            PlatformIds.of("folkways_core", "housing/" + category));
    }

    private static boolean anchorMatches(RoomUses.Use use, BlockState state) {
        return state.is(use.anchor()) && (!use.serves().contains("dining")
            || !(state.getBlock() instanceof SlabBlock) || state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM);
    }

    private static boolean furniture(BlockState state) {
        return RoomUses.all().stream().anyMatch(use -> anchorMatches(use, state)
            || use.needs().stream().anyMatch(state::is)) || Fields.decorative(state);
    }
}
