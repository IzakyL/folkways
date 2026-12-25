package io.github.izakyl.folkways.core.world.api;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Server-thread block changes, delivered in batches after writes. */
public final class BlockWatch {

    public enum Reason {
        WRITE, LOADED, UNLOADED, RELOAD
    }

    /** Writes carry both states and a cell; rebuilds have no states or cell, and no section for a data reload. */
    public record Change(Reason reason, SectionPos section, BlockPos cell, BlockState before, BlockState after) {
        public boolean rebuild() {
            return reason != Reason.WRITE;
        }
    }

    private static final long[] FULL = new long[64];
    static {
        Arrays.fill(FULL, -1L);
    }

    public interface Shape {
        static Shape cells(Iterable<BlockPos> cells) {
            Map<Long, long[]> sections = new HashMap<>();
            for (BlockPos cell : cells) {
                long[] bits = sections.computeIfAbsent(SectionPos.asLong(cell), ignored -> new long[64]);
                int index = index(cell);
                bits[index >>> 6] |= 1L << index;
            }
            return () -> sections;
        }

        static Shape around(Iterable<BlockPos> cells, int radius) {
            Map<Long, long[]> sections = new HashMap<>();
            for (BlockPos cell : cells) {
                for (BlockPos at : BlockPos.betweenClosed(cell.offset(-radius, -radius, -radius),
                        cell.offset(radius, radius, radius))) {
                    long[] bits = sections.computeIfAbsent(SectionPos.asLong(at), ignored -> new long[64]);
                    int index = index(at);
                    bits[index >>> 6] |= 1L << index;
                }
            }
            return () -> sections;
        }

        /** The union of horizontal disks, extruded through the given clipped world bounds. */
        static Shape columns(Iterable<BlockPos> centers, int radius, BoundingBox bounds) {
            Map<Long, long[]> columns = new HashMap<>();
            for (BlockPos center : centers) {
                for (int z = Math.max(bounds.minZ(), center.getZ() - radius);
                        z <= Math.min(bounds.maxZ(), center.getZ() + radius); z++) {
                    int dz = z - center.getZ();
                    int dx = (int) Math.sqrt((long) radius * radius - (long) dz * dz);
                    int min = Math.max(bounds.minX(), center.getX() - dx);
                    int max = Math.min(bounds.maxX(), center.getX() + dx);
                    if (min > max) {
                        continue;
                    }
                    for (int sx = min >> 4; sx <= max >> 4; sx++) {
                        long[] bits = columns.computeIfAbsent(ChunkPos.asLong(sx, z >> 4), ignored -> new long[4]);
                        int from = Math.max(0, min - (sx << 4));
                        int to = Math.min(15, max - (sx << 4));
                        int row = (z & 15) * 16;
                        bits[row >>> 6] |= ((1L << (to - from + 1)) - 1) << (from + (row & 63));
                    }
                }
            }
            Map<Long, long[]> sections = new HashMap<>();
            columns.forEach((column, plane) -> {
                long[] full = new long[64];
                for (int y = 0; y < 16; y++) {
                    System.arraycopy(plane, 0, full, y * 4, 4);
                }
                for (int sy = bounds.minY() >> 4; sy <= bounds.maxY() >> 4; sy++) {
                    int min = Math.max(0, bounds.minY() - (sy << 4));
                    int max = Math.min(15, bounds.maxY() - (sy << 4));
                    long[] bits = full;
                    if (min != 0 || max != 15) {
                        bits = new long[64];
                        System.arraycopy(full, min * 4, bits, min * 4, (max - min + 1) * 4);
                    }
                    sections.put(SectionPos.asLong(ChunkPos.getX(column), sy, ChunkPos.getZ(column)), bits);
                }
            });
            return () -> sections;
        }

        static Shape box(BoundingBox box) {
            Map<Long, long[]> sections = new HashMap<>();
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
                for (int y = box.minY() >> 4; y <= box.maxY() >> 4; y++) {
                    for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                        if (box.minX() <= x * 16 && box.maxX() >= x * 16 + 15
                                && box.minY() <= y * 16 && box.maxY() >= y * 16 + 15
                                && box.minZ() <= z * 16 && box.maxZ() >= z * 16 + 15) {
                            sections.put(SectionPos.asLong(x, y, z), FULL);
                            continue;
                        }
                        long[] bits = new long[64];
                        int fromX = Math.max(0, box.minX() - (x << 4));
                        int toX = Math.min(15, box.maxX() - (x << 4));
                        long row = ((1L << (toX - fromX + 1)) - 1) << fromX;
                        for (int dy = Math.max(0, box.minY() - (y << 4));
                                dy <= Math.min(15, box.maxY() - (y << 4)); dy++) {
                            for (int dz = Math.max(0, box.minZ() - (z << 4));
                                    dz <= Math.min(15, box.maxZ() - (z << 4)); dz++) {
                                int index = dy * 256 + dz * 16;
                                bits[index >>> 6] |= row << (index & 63);
                            }
                        }
                        sections.put(SectionPos.asLong(x, y, z), bits);
                    }
                }
            }
            return () -> sections;
        }

        Map<Long, long[]> sections();
    }

    public interface Handle extends AutoCloseable {
        void reshape(Shape shape);

        @Override
        void close();
    }

    public interface Attachment {
        Section folkways$watch();

        void folkways$watch(Section watch);
    }

    public interface ChunkLookup {
        /** The holder of a chunk still in memory, including one waiting to unload. */
        ChunkHolder folkways$heldChunk(long chunk);
    }

    private record Entry(long sequence, Change change, int index, long interest, Section section) {
    }

    private record Band(long since, long[] bits) {
    }

    /** Disjoint bitmaps recording when each set of cells began to be covered. */
    private record Coverage(long[] cells, List<Band> bands) {
        static Coverage reshape(Coverage old, long[] cells, long since, boolean keepHistory) {
            if (old == null || !keepHistory) {
                return new Coverage(cells, List.of(new Band(since, cells)));
            }
            List<Band> bands = new ArrayList<>();
            for (Band band : old.bands) {
                long[] retained = new long[64];
                for (int i = 0; i < 64; i++) {
                    retained[i] = band.bits[i] & cells[i];
                }
                if (nonempty(retained)) {
                    bands.add(new Band(band.since, retained));
                }
            }
            long[] added = new long[64];
            for (int i = 0; i < 64; i++) {
                added[i] = cells[i] & ~old.cells[i];
            }
            if (nonempty(added)) {
                bands.add(new Band(since, added));
            }
            return new Coverage(cells, List.copyOf(bands));
        }

        boolean receives(Entry entry) {
            for (Band band : bands) {
                if (band.since <= entry.sequence && (entry.index < 0 || contains(band.bits, entry.index))) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class Mask {
        long[] cells;
        long[][] interestCells;
        long interest;

        void build(Map<Subscription, Coverage> subscribers, boolean deferredOnly) {
            var matching = subscribers.entrySet().stream()
                .filter(entry -> !deferredOnly || !entry.getKey().immediate).toList();
            cells = matching.size() == 1 ? matching.getFirst().getValue().cells : new long[64];
            boolean mixed = matching.stream().map(entry -> entry.getKey().interest).distinct().limit(2).count() > 1;
            interestCells = mixed ? new long[64][] : null;
            interest = 0;
            for (var entry : matching) {
                long[] bits = entry.getValue().cells;
                long mask = entry.getKey().interest;
                interest |= mask;
                if (matching.size() > 1) {
                    for (int i = 0; i < 64; i++) {
                        cells[i] |= bits[i];
                    }
                }
                if (mixed) {
                    while (mask != 0) {
                        int bit = Long.numberOfTrailingZeros(mask);
                        if (interestCells[bit] == null) {
                            interestCells[bit] = new long[64];
                        }
                        for (int i = 0; i < 64; i++) {
                            interestCells[bit][i] |= bits[i];
                        }
                        mask &= mask - 1;
                    }
                }
            }
        }

        boolean interested(int index, long change) {
            long matching = interest & change;
            if (!contains(cells, index)) {
                return false;
            }
            if (interestCells == null) {
                return matching != 0;
            }
            while (matching != 0) {
                int bit = Long.numberOfTrailingZeros(matching);
                if (contains(interestCells[bit], index)) {
                    return true;
                }
                matching &= matching - 1;
            }
            return false;
        }
    }

    public static final class Section {
        final World world;
        final long key;
        Attachment attached;
        final Map<Subscription, Coverage> subscribers = new LinkedHashMap<>();
        final Mask all = new Mask();
        final Mask deferred = new Mask();
        List<Subscription> immediate = List.of();
        List<Entry> log = new ArrayList<>();

        Section(World world, long key) {
            this.world = world;
            this.key = key;
        }

        void union() {
            all.build(subscribers, false);
            deferred.build(subscribers, true);
            immediate = subscribers.keySet().stream().filter(sub -> sub.immediate).toList();
            if (deferred.interest == 0) {
                log.clear();
                world.dirty.remove(this);
            }
        }

        void publish(Entry entry, boolean defer) {
            if (defer) {
                if (log.isEmpty()) {
                    world.dirty.add(this);
                }
                log.add(entry);
            }
            for (Subscription sub : immediate) {
                Coverage coverage = subscribers.get(sub);
                if (!sub.closed && coverage != null && coverage.receives(entry)
                        && (entry.index < 0 || (sub.interest & entry.interest) != 0)) {
                    sub.listener.accept(List.of(entry.change));
                }
            }
        }
    }

    private static final class World {
        final ServerLevel level;
        final Long2ObjectOpenHashMap<Section> sections = new Long2ObjectOpenHashMap<>() {
            @Override
            public Section get(long key) {
                lookupAttempts++;
                return super.get(key);
            }
        };
        final Set<Section> dirty = new LinkedHashSet<>();
        final Set<Subscription> subscribers = new LinkedHashSet<>();
        final Map<Subscription, List<Entry>> rebuild = new LinkedHashMap<>();
        long sequence;
        int dispatching;

        World(ServerLevel level) {
            this.level = level;
        }
    }

    // Count actual index reads, not setter calls, without adding any work to the setter.
    private static long lookupAttempts;
    private static final Map<ServerLevel, World> WORLDS = new HashMap<>() {
        @Override
        public World get(Object key) {
            lookupAttempts++;
            return super.get(key);
        }
    };
    private static long logAppends;
    private static long subscriptions;

    /** Whether any currently registered subscription covers the given region. */
    public static boolean watched(ServerLevel level, Shape shape) {
        World world = WORLDS.get(level);
        if (world == null) {
            return false;
        }
        Map<Long, long[]> cells = shape.sections();
        return world.subscribers.stream().anyMatch(sub -> RegionalHookMetrics.overlaps(cells, sub.shape));
    }

    public static long subscriptions() {
        return subscriptions;
    }

    public static long lookupAttempts() {
        return lookupAttempts;
    }

    public static long logAppends() {
        return logAppends;
    }

    private static final class Subscription implements Handle {
        final World world;
        final long interest;
        final Consumer<List<Change>> listener;
        final boolean immediate;
        Map<Long, long[]> shape = Map.of();
        boolean closed;

        Subscription(World world, long interest, Consumer<List<Change>> listener, boolean immediate) {
            this.world = world;
            this.interest = interest;
            this.listener = listener;
            this.immediate = immediate;
        }

        @Override
        public void reshape(Shape next) {
            if (closed) {
                return;
            }
            Map<Long, long[]> previous = shape;
            shape = next.sections();
            previous.forEach((key, bits) -> {
                if (!shape.containsKey(key)) {
                    detach(key);
                }
            });
            shape.forEach((key, bits) -> {
                Section section = world.sections.computeIfAbsent(key, id -> new Section(world, id));
                Coverage old = section.subscribers.get(this);
                if (old != null && Arrays.equals(old.cells, bits)) {
                    return;
                }
                section.subscribers.put(this, Coverage.reshape(old, bits, world.sequence + 1,
                    world.dispatching > 0 || !section.log.isEmpty()));
                section.union();
                if (old == null) {
                    attach(section, sectionChunk(world.level, key));
                }
            });
        }

        private void detach(long key) {
            Section section = world.sections.get(key);
            if (section == null) {
                return;
            }
            section.subscribers.remove(this);
            section.union();
            if (section.subscribers.isEmpty()) {
                world.sections.remove(key);
                if (section.attached != null) {
                    section.attached.folkways$watch(null);
                    section.attached = null;
                }
            }
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            shape.keySet().forEach(this::detach);
            shape = Map.of();
            world.subscribers.remove(this);
            world.rebuild.remove(this);
        }
    }

    private BlockWatch() {
    }

    public static Handle watch(ServerLevel level, Shape shape, long interest, Consumer<List<Change>> listener) {
        return subscribe(level, shape, interest, listener, false);
    }

    /** Immediate listeners must not touch the world; they only note changes inside the setter. */
    public static Handle immediate(ServerLevel level, Shape shape, long interest, Consumer<List<Change>> listener) {
        return subscribe(level, shape, interest, listener, true);
    }

    private static Handle subscribe(ServerLevel level, Shape shape, long interest,
                                    Consumer<List<Change>> listener, boolean immediate) {
        subscriptions++;
        Subscription sub = new Subscription(WORLDS.computeIfAbsent(level, World::new), interest, listener, immediate);
        sub.world.subscribers.add(sub);
        sub.reshape(shape);
        RegionalHookMetrics.subscribed(level, sub.shape);
        return sub;
    }

    private static LevelChunk sectionChunk(ServerLevel level, long key) {
        // Prefer the holder during chunk publication, when getChunkNow can still return a cached miss.
        // Sable exposes loaded plot chunks through getChunkNow without completing the vanilla FULL future.
        int x = SectionPos.x(key);
        int z = SectionPos.z(key);
        var source = level.getChunkSource();
        var holder = ((ChunkLookup) source).folkways$heldChunk(ChunkPos.asLong(x, z));
        LevelChunk chunk = holder == null ? null : full(holder);
        return chunk != null ? chunk : source.getChunkNow(x, z);
    }

    private static LevelChunk full(ChunkHolder holder) {
        if (holder.currentlyLoading != null) {
            return holder.currentlyLoading;
        }
        // A chunk whose tickets lapsed stays in memory below FULL and comes back without another load, so it is
        // looked up whatever its level.
        return holder.getChunkIfPresentUnchecked(ChunkStatus.FULL) instanceof LevelChunk chunk ? chunk : null;
    }

    private static void attach(Section section, LevelChunk chunk) {
        if (chunk == null) {
            return;
        }
        int i = chunk.getSectionIndexFromSectionY(SectionPos.y(section.key));
        if (i >= 0 && i < chunk.getSections().length) {
            Attachment attachment = (Attachment) chunk.getSection(i);
            if (section.attached != null && section.attached != attachment) {
                section.attached.folkways$watch(null);
            }
            attachment.folkways$watch(section);
            section.attached = attachment;
        }
    }

    private static int index(BlockPos cell) {
        return (cell.getY() & 15) << 8 | (cell.getZ() & 15) << 4 | (cell.getX() & 15);
    }

    private static boolean contains(long[] bits, int index) {
        return (bits[index >>> 6] & (1L << index)) != 0;
    }

    private static boolean nonempty(long[] bits) {
        for (long word : bits) {
            if (word != 0) {
                return true;
            }
        }
        return false;
    }

    public static void changed(Section section, int x, int y, int z, BlockState before, BlockState after) {
        if (section == null || before == after || !section.world.level.getServer().isSameThread()) {
            return;
        }
        int index = y << 8 | z << 4 | x;
        if (!contains(section.all.cells, index)) {
            return;
        }
        long interest = Interests.change(before, after);
        if (!section.all.interested(index, interest)) {
            return;
        }
        SectionPos position = SectionPos.of(section.key);
        BlockPos pos = position.origin().offset(x, y, z);
        Change change = new Change(Reason.WRITE, position, pos, before, after);
        boolean defer = section.deferred.interested(index, interest);
        if (defer) {
            logAppends++;
        }
        publish(section, new Entry(++section.world.sequence, change, index, interest, section), defer);
    }

    private static void publish(Section section, Entry entry, boolean defer) {
        section.world.dispatching++;
        try {
            section.publish(entry, defer);
        } finally {
            section.world.dispatching--;
        }
    }

    public static void flush(MinecraftServer server) {
        for (World world : List.copyOf(WORLDS.values())) {
            if (world.level.getServer() != server) {
                continue;
            }
            Map<Subscription, List<Entry>> deliveries = new LinkedHashMap<>(world.rebuild);
            world.rebuild.clear();
            List<Section> dirty = List.copyOf(world.dirty);
            world.dirty.clear();
            world.dispatching++;
            try {
                for (Section section : dirty) {
                    List<Entry> log = section.log;
                    section.log = new ArrayList<>();
                    section.subscribers.forEach((sub, coverage) -> {
                        if (!sub.immediate) {
                            for (Entry entry : log) {
                                if ((entry.index < 0 || (sub.interest & entry.interest) != 0)
                                        && coverage.receives(entry)) {
                                    deliveries.computeIfAbsent(sub, ignored -> new ArrayList<>()).add(entry);
                                }
                            }
                        }
                    });
                }
                deliveries.forEach((sub, entries) -> {
                    if (sub.closed) {
                        return;
                    }
                    entries.sort(Comparator.comparingLong(Entry::sequence));
                    List<Change> changes = entries.stream().filter(entry -> {
                        if (entry.section == null) {
                            return true;
                        }
                        Coverage coverage = entry.section.subscribers.get(sub);
                        return coverage != null && coverage.receives(entry);
                    }).map(Entry::change).toList();
                    if (!changes.isEmpty()) {
                        sub.listener.accept(changes);
                    }
                });
            } finally {
                world.dispatching--;
                if (world.dispatching == 0) {
                    for (Section section : dirty) {
                        if (section.log.isEmpty()) {
                            section.subscribers.replaceAll((sub, coverage) -> coverage.bands.size() > 1
                                ? Coverage.reshape(null, coverage.cells, world.sequence + 1, false) : coverage);
                        }
                    }
                }
            }
        }
    }

    public static void install() {
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, event -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
                Interests.invalidate();
                for (World world : List.copyOf(WORLDS.values())) {
                    // The reload event carries a new composite registry access, not the level's original one.
                    if (world.level.getServer().isSameThread()) {
                        reloaded(world);
                    }
                }
            }
        });
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> WORLDS.remove(event.getLevel()));
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, event -> {
            if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk
                    && replaced(level, chunk)) {
                loaded(level, chunk);
            }
        });
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Unload.class, event -> {
            if (event.getChunk() instanceof LevelChunk chunk) {
                unloaded(chunk);
            }
        });
    }

    private static void reloaded(World world) {
        Entry entry = new Entry(++world.sequence, new Change(Reason.RELOAD, null, null, null, null), -1, 0, null);
        for (Subscription sub : List.copyOf(world.subscribers)) {
            if (!sub.closed) {
                if (sub.immediate) {
                    sub.listener.accept(List.of(entry.change));
                } else {
                    world.rebuild.computeIfAbsent(sub, ignored -> new ArrayList<>()).add(entry);
                }
            }
        }
    }

    private static void lifecycle(Section section, Reason reason) {
        Change change = new Change(reason, SectionPos.of(section.key), null, null, null);
        publish(section, new Entry(++section.world.sequence, change, -1, 0, section), section.deferred.interest != 0);
    }

    public static void loaded(ServerLevel level, LevelChunk chunk) {
        World world = WORLDS.get(level);
        if (world != null) {
            for (int i = 0; i < chunk.getSections().length; i++) {
                Section section = world.sections.get(SectionPos.asLong(chunk.getPos().x,
                    chunk.getSectionYFromSectionIndex(i), chunk.getPos().z));
                if (section != null) {
                    attach(section, chunk);
                    lifecycle(section, Reason.LOADED);
                }
            }
        }
    }

    // Sable reads a stored plot's sections in after its chunk's post-load hook, dropping those the watches held.
    private static boolean replaced(ServerLevel level, LevelChunk chunk) {
        World world = WORLDS.get(level);
        if (world != null) {
            for (int i = 0; i < chunk.getSections().length; i++) {
                Section section = world.sections.get(SectionPos.asLong(chunk.getPos().x,
                    chunk.getSectionYFromSectionIndex(i), chunk.getPos().z));
                if (section != null && section.attached != chunk.getSection(i)) {
                    return true;
                }
            }
        }
        return false;
    }

    static void unloaded(LevelChunk chunk) {
        for (var section : chunk.getSections()) {
            Attachment attachment = (Attachment) section;
            Section watch = attachment.folkways$watch();
            attachment.folkways$watch(null);
            if (watch != null && watch.attached == attachment) {
                watch.attached = null;
                lifecycle(watch, Reason.UNLOADED);
            }
        }
    }
}
