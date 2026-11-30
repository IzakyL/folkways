package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.world.api.WorldPos;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * How often the facilities over each chunk have changed: a counter per chunk, raised whenever a loaded facility is
 * registered, republishes its contributions or goes away, on every chunk its site and extent touch now or touched
 * before. Readers that derive something from the facilities over an area keep the counters they saw and derive again
 * once one of them moves. Counters are never saved; they only ever grow while the level is loaded.
 */
public final class FacilityChanges {

    /** A box wider than this many chunks a side is told by its corners and site only. */
    private static final int MOST_CHUNKS = 32;

    private static final Map<ServerLevel, Long2LongOpenHashMap> CHUNKS = new WeakHashMap<>();
    private static final Map<ServerLevel, long[]> LEVELS = new WeakHashMap<>();
    private static final Map<ServerLevel, Map<UUID, LongSet>> TOLD = new WeakHashMap<>();

    private FacilityChanges() {
    }

    /** The counter of that chunk, by {@link ChunkPos#toLong}. */
    public static long revision(ServerLevel level, long chunk) {
        Long2LongOpenHashMap counters = CHUNKS.get(level);
        return counters == null ? 0 : counters.get(chunk);
    }

    /** How many changes the level has seen in all. */
    public static long revision(ServerLevel level) {
        long[] total = LEVELS.get(level);
        return total == null ? 0 : total[0];
    }

    /** A facility of this level changed what it is or publishes; {@code extent} is what it involves now. */
    static void changed(ServerLevel level, UUID facility, WorldPos site, FacilityExtent extent) {
        LongSet now = chunks(level, site, extent);
        LongSet before = TOLD.computeIfAbsent(level, ignored -> new java.util.HashMap<>()).put(facility, now);
        raise(level, now);
        if (before != null) {
            raise(level, before);
        }
    }

    /** A facility of this level went away. */
    static void removed(ServerLevel level, UUID facility, WorldPos site, FacilityExtent extent) {
        Map<UUID, LongSet> told = TOLD.get(level);
        LongSet before = told == null ? null : told.remove(facility);
        raise(level, chunks(level, site, extent));
        if (before != null) {
            raise(level, before);
        }
    }

    private static void raise(ServerLevel level, LongSet chunks) {
        Long2LongOpenHashMap counters = CHUNKS.computeIfAbsent(level, ignored -> new Long2LongOpenHashMap());
        chunks.forEach((long chunk) -> counters.addTo(chunk, 1));
        LEVELS.computeIfAbsent(level, ignored -> new long[1])[0]++;
    }

    private static LongSet chunks(ServerLevel level, WorldPos site, FacilityExtent extent) {
        LongSet chunks = new LongOpenHashSet();
        add(level, site, chunks);
        for (FacilityExtent.Element element : extent.elements()) {
            switch (element) {
                case FacilityExtent.Block block -> add(level, block.pos(), chunks);
                case FacilityExtent.Box box -> {
                    if (!box.realm().isDimension(level.dimension())) {
                        continue;
                    }
                    int minX = box.min().getX() >> 4;
                    int minZ = box.min().getZ() >> 4;
                    int maxX = box.max().getX() >> 4;
                    int maxZ = box.max().getZ() >> 4;
                    if (maxX - minX >= MOST_CHUNKS || maxZ - minZ >= MOST_CHUNKS) {
                        chunks.add(ChunkPos.asLong(minX, minZ));
                        chunks.add(ChunkPos.asLong(maxX, maxZ));
                        continue;
                    }
                    for (int x = minX; x <= maxX; x++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            chunks.add(ChunkPos.asLong(x, z));
                        }
                    }
                }
                case FacilityExtent.Entity ignored -> {
                }
            }
        }
        return chunks;
    }

    private static void add(ServerLevel level, WorldPos pos, LongSet chunks) {
        if (pos.in(level.dimension())) {
            BlockPos cell = pos.cell();
            chunks.add(ChunkPos.asLong(cell.getX() >> 4, cell.getZ() >> 4));
        }
    }
}
