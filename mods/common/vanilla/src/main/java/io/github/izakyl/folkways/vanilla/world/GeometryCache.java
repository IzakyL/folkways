package io.github.izakyl.folkways.vanilla.world;

import io.github.izakyl.folkways.core.facility.api.FacilityChanges;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Independently invalidated block surveys, sharing sparse subscriptions per section and interest. */
public final class GeometryCache<K, V> implements AutoCloseable {
    public static final long FOOTING = Interests.SOLID | Interests.PASSABLE | Interests.DOOR
        | Interests.FOOTING | Interests.FENCE_GATE;

    private static final class Entry<V> {
        final ServerLevel level;
        Object configuration;
        final long interests;
        Map<Long, long[]> sections = Map.of();
        Map<Long, Long> facilities = Map.of();
        long facilityRevision;
        boolean dirty = true;
        V value;

        Entry(ServerLevel level, Object configuration, long interests) {
            this.level = level;
            this.configuration = configuration;
            this.interests = interests;
        }

        void snapshot() {
            if ((interests & FOOTING) == 0) {
                return;
            }
            Map<Long, Long> revisions = new HashMap<>();
            for (long section : sections.keySet()) {
                long chunk = ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section));
                revisions.put(chunk, FacilityChanges.revision(level, chunk));
            }
            facilities = revisions;
            facilityRevision = FacilityChanges.revision(level);
        }

        void facilitiesChanged() {
            long revision = FacilityChanges.revision(level);
            if (facilities.isEmpty() || facilityRevision == revision) {
                return;
            }
            facilities.replaceAll((chunk, before) -> {
                long now = FacilityChanges.revision(level, chunk);
                dirty |= now != before;
                return now;
            });
            facilityRevision = revision;
        }
    }

    private record SectionKey(ServerLevel level, long section, long interests) { }

    private static final class Bucket<V> {
        final SectionKey key;
        final Map<Entry<V>, long[]> members = new HashMap<>();
        BlockWatch.Handle watch;
        long[] union = new long[64];

        Bucket(SectionKey key) {
            this.key = key;
        }

        void changed(List<BlockWatch.Change> changes) {
            for (BlockWatch.Change change : changes) {
                if (change.rebuild()) {
                    members.keySet().forEach(entry -> entry.dirty = true);
                } else {
                    BlockPos cell = change.cell();
                    int bit = (cell.getY() & 15) << 8 | (cell.getZ() & 15) << 4 | (cell.getX() & 15);
                    members.forEach((entry, bits) -> {
                        if ((bits[bit >>> 6] & (1L << bit)) != 0) {
                            entry.dirty = true;
                        }
                    });
                }
            }
        }

        void put(Entry<V> entry, long[] bits) {
            long[] previous = members.put(entry, bits);
            if (previous == null) {
                long[] combined = union.clone();
                for (int i = 0; i < 64; i++) {
                    combined[i] |= bits[i];
                }
                reshape(combined);
            } else if (!Arrays.equals(previous, bits)) {
                rebuild();
            }
        }

        boolean remove(Entry<V> entry) {
            members.remove(entry);
            if (members.isEmpty()) {
                watch.close();
                return true;
            }
            rebuild();
            return false;
        }

        private void rebuild() {
            long[] combined = new long[64];
            for (long[] bits : members.values()) {
                for (int i = 0; i < 64; i++) {
                    combined[i] |= bits[i];
                }
            }
            reshape(combined);
        }

        private void reshape(long[] combined) {
            if (Arrays.equals(union, combined)) {
                return;
            }
            union = combined;
            BlockWatch.Shape shape = () -> Map.of(key.section(), combined);
            if (watch == null) {
                watch = BlockWatch.immediate(key.level(), shape, key.interests(), this::changed);
            } else {
                watch.reshape(shape);
            }
        }
    }

    private final Map<K, Entry<V>> entries = new HashMap<>();
    private final Map<SectionKey, Bucket<V>> buckets = new HashMap<>();

    public V get(K key, ServerLevel level, Object configuration, Supplier<BlockWatch.Shape> shape,
                 long interests, Supplier<V> read) {
        Entry<V> entry = entries.get(key);
        if (!sameSource(entry, level, interests)) {
            entry = create(key, level, configuration, interests);
            reshape(entry, shape.get());
        } else if (!entry.configuration.equals(configuration)) {
            entry.configuration = configuration;
            entry.dirty = true;
            reshape(entry, shape.get());
        }
        entry.facilitiesChanged();
        if (entry.dirty) {
            entry.value = read.get();
            entry.dirty = false;
        }
        return entry.value;
    }

    /** Record the actual searched cells, including misses and unavailable cells at the boundary. */
    public V tracked(K key, ServerLevel level, Object configuration, long interests,
            Function<Consumer<BlockPos>, V> read) {
        Entry<V> entry = entries.get(key);
        if (!sameSource(entry, level, interests)) {
            entry = create(key, level, configuration, interests);
        } else if (!entry.configuration.equals(configuration)) {
            entry.configuration = configuration;
            entry.dirty = true;
        }
        entry.facilitiesChanged();
        if (entry.dirty) {
            Set<BlockPos> dependencies = new HashSet<>();
            entry.value = read.apply(cell -> dependencies.add(cell.immutable()));
            reshape(entry, BlockWatch.Shape.cells(dependencies));
            entry.dirty = false;
        }
        return entry.value;
    }

    private boolean sameSource(Entry<V> entry, ServerLevel level, long interests) {
        return entry != null && entry.level == level && entry.interests == interests;
    }

    private Entry<V> create(K key, ServerLevel level, Object configuration, long interests) {
        remove(key);
        Entry<V> fresh = new Entry<>(level, configuration, interests);
        entries.put(key, fresh);
        return fresh;
    }

    private void reshape(Entry<V> entry, BlockWatch.Shape shape) {
        Map<Long, long[]> next = shape.sections();
        for (long section : entry.sections.keySet()) {
            if (!next.containsKey(section)) {
                detach(entry, section);
            }
        }
        next.forEach((section, bits) -> {
            SectionKey key = new SectionKey(entry.level, section, entry.interests);
            buckets.computeIfAbsent(key, Bucket::new).put(entry, bits);
        });
        entry.sections = next;
        entry.snapshot();
    }

    private void detach(Entry<V> entry, long section) {
        SectionKey key = new SectionKey(entry.level, section, entry.interests);
        Bucket<V> bucket = buckets.get(key);
        if (bucket.remove(entry)) {
            buckets.remove(key);
        }
    }

    public void remove(K key) {
        Entry<V> entry = entries.remove(key);
        if (entry != null) {
            for (long section : entry.sections.keySet()) {
                detach(entry, section);
            }
        }
    }

    public void retain(Predicate<K> keep) {
        for (K key : List.copyOf(entries.keySet())) {
            if (!keep.test(key)) {
                remove(key);
            }
        }
    }

    @Override
    public void close() {
        for (Bucket<V> bucket : buckets.values()) {
            bucket.watch.close();
        }
        buckets.clear();
        entries.clear();
    }
}
