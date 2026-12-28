package io.github.izakyl.folkways.core.shell.chiselsandbits;

import io.github.izakyl.folkways.core.shell.chiselsandbits.CandBStructureCodec.Validated;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import net.jpountz.lz4.LZ4FrameInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.Tag;

/** Shared decode budgets and bounded cache for schematic cells. */
public final class VoxelProcessing {
    private VoxelProcessing() {
    }

    private static final long CACHE_BYTES = 128 * 1024 * 1024;
    private static final Map<Tag, Validated> CACHE = new LinkedHashMap<>(16, 0.75F, true);
    private static long cacheBytes;
    private static final ThreadLocal<Batch> PROCESSING = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> DRAWING = new ThreadLocal<>();

    public record Usage(int reads, long bytes) {}

    /** Accounting for the current synchronous operation, including attempts stopped by its budget. */
    static Usage usage() {
        Batch batch = PROCESSING.get();
        return batch == null ? new Usage(0, 0) : new Usage(batch.reads, batch.bytes);
    }

    static StructureCompat.Processing drawing() {
        Batch previous = PROCESSING.get();
        Boolean drawing = DRAWING.get();
        PROCESSING.remove();
        DRAWING.set(true);
        return () -> {
            if (previous == null) {
                PROCESSING.remove();
            } else {
                PROCESSING.set(previous);
            }
            if (drawing == null) {
                DRAWING.remove();
            } else {
                DRAWING.set(drawing);
            }
        };
    }

    private static final class Batch implements StructureCompat.Processing {
        private final long started = System.nanoTime();
        private int reads;
        private long bytes;

        void check() {
            if (reads == 0) {
                return;
            }
            if (reads > CandBConfig.value(CandBConfig.BLUEPRINT_READS) || bytes > CandBConfig.value(CandBConfig.BLUEPRINT_BYTES)
                || reads != 0 && System.nanoTime() - started > CandBConfig.value(CandBConfig.BLUEPRINT_MILLIS) * 1_000_000L) {
                throw new StructureCompat.Failure("folkways.refusal.build.structure_budget");
            }
        }

        void read() {
            reads++;
            check();
        }

        @Override
        public void close() {
            try { check(); } finally { PROCESSING.remove(); }
        }
    }

    static StructureCompat.Processing processing() {
        if (PROCESSING.get() != null || Boolean.TRUE.equals(DRAWING.get())) {
            return () -> { };
        }
        Batch batch = new Batch();
        PROCESSING.set(batch);
        return batch;
    }

    static void work() {
        Batch batch = PROCESSING.get();
        if (batch != null) {
            batch.read();
        }
    }

    private static void charge(long bytes) {
        Batch batch = PROCESSING.get();
        if (batch != null) {
            batch.bytes += bytes;
            batch.check();
        }
    }

    static class Read {
        private final long started = System.nanoTime();
        long bytes;
        long heap;

        void check() {
            checkBatch();
            if (System.nanoTime() - started > CandBConfig.value(CandBConfig.PROCESSING_MILLIS) * 1_000_000L) {
                throw new IllegalArgumentException("Voxel processing budget exceeded");
            }
        }

        CompoundTag inflate(byte[] compressed, boolean legacy) {
            check();
            int maximum = CandBConfig.value(CandBConfig.DECODE_BYTES);
            if (compressed.length > maximum || heap >= maximum) {
                throw new IllegalArgumentException("Schematic cell exceeds the decode limit");
            }
            NbtAccounter quota = CandBStructureCodec.quota(maximum - heap);
            try (InputStream lz4 = new LZ4FrameInputStream(new ByteArrayInputStream(compressed));
                    DataInputStream input = new DataInputStream(new FilterInputStream(lz4) {
                        private void used(int count) {
                            if (count > 0) {
                                bytes += count;
                                charge(count);
                            }
                            if (bytes > maximum) {
                                throw new IllegalArgumentException("Cumulative voxel decode limit exceeded");
                            }
                            check();
                        }

                        @Override
                        public int read() throws IOException {
                            int result = in.read();
                            used(result < 0 ? 0 : 1);
                            return result;
                        }

                        @Override
                        public int read(byte[] buffer, int offset, int length) throws IOException {
                            int result = in.read(buffer, offset, length);
                            used(result);
                            return result;
                        }
                    })) {
                Tag read = CandBStructureCodec.readTag(input, quota, legacy);
                heap += quota.getUsage();
                check();
                if (read instanceof CompoundTag compound) {
                    return compound;
                }
                throw new IllegalArgumentException("Missing voxel storage");
            } catch (IOException failure) {
                throw new IllegalArgumentException("Invalid voxel storage", failure);
            }
        }
    }

    /** Placement is bounded by copies, not just distinct cache misses. */
    static void placement(CompoundTag tag) {
        Validated decoded = validated(tag);
        work();
        charge(decoded.decodedBytes());
    }

    static Validated validated(CompoundTag tag) {
        Tag data = tag.get("data");
        if (data == null) {
            throw new IllegalArgumentException("Missing voxel data");
        }
        int resolution = tag.contains("folkways_core:resolution") ? tag.getInt("folkways_core:resolution") : 16;
        if (resolution < 1 || resolution > 32 || (resolution & resolution - 1) != 0) {
            throw new IllegalArgumentException("Unsupported voxel resolution");
        }
        CompoundTag key = new CompoundTag();
        key.put("data", data);
        key.putInt("resolution", resolution);
        long encodedBytes = data.sizeInBytes();
        if (encodedBytes > CandBConfig.value(CandBConfig.DECODE_BYTES)) {
            throw new IllegalArgumentException("Voxel input exceeds the decode limit");
        }
        Validated found;
        synchronized (CACHE) { found = CACHE.get(key); }
        if (found != null) {
            if (found.decodedBytes() > CandBConfig.value(CandBConfig.DECODE_BYTES)
                || found.counts().size() > CandBConfig.value(CandBConfig.MATERIALS)) {
                throw new IllegalArgumentException("Cached voxel data exceeds current limits");
            }
            return found;
        }
        work();
        var read = new CandBStructureCodec.CellRead();
        var storage = CandBStructureCodec.read(data, read, resolution);
        long bytes = Math.max(encodedBytes, Math.max(read.bytes, read.heap));
        charge(bytes - read.bytes);
        Validated decoded = new Validated(storage, read.counted, bytes);
        // Keep the first snapshot when two decodes of the same cell finish concurrently.
        synchronized (CACHE) {
            if (!CACHE.containsKey(key)) {
                cache(key.copy(), decoded);
            }
        }
        return decoded;
    }

    static void cache(CompoundTag key, Validated validated) {
        synchronized (CACHE) {
            Validated old = CACHE.put(key, validated);
            if (old != null) {
                cacheBytes -= weight(key, old);
            }
            cacheBytes += weight(key, validated);
            while (cacheBytes > CACHE_BYTES || CACHE.size() > 8192) {
                var oldest = CACHE.entrySet().iterator();
                var entry = oldest.next();
                cacheBytes -= weight(entry.getKey(), entry.getValue());
                oldest.remove();
            }
        }
    }

    static void checkBatch() {
        Batch batch = PROCESSING.get();
        if (batch != null) {
            batch.check();
        }
    }

    private static long weight(Tag key, Validated decoded) {
        return key.sizeInBytes() + decoded.decodedBytes() + 32768L
            + decoded.paletteSize() * 256L + decoded.counts().size() * 128L;
    }
}
