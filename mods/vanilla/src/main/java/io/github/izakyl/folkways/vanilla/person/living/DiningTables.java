package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.Keepouts;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Dining furniture integrations, separate from colony ingredient storage. */
public final class DiningTables {
    public interface Table {
        boolean matches(ServerLevel level, BlockPos table);
        Container inventory(ServerLevel level, BlockPos table);
        default boolean placeFood(ServerLevel level, BlockPos table, ItemStack actual, Direction facing) { return false; }
        default Optional<BlockState> sample() { return Optional.empty(); }
        // Native display furniture can opt in to previews ahead of plain tagged furniture.
        default boolean preferredSample() { return false; }
        // Matching must only change on block writes or chunk replacement when opting into the cache.
        default boolean stable() { return false; }
        // Maximum distance of every block read by matches; unknown dependencies disable caching.
        default int dependencyRadius() { return -1; }
        default long interests() { return Interests.ANY; }
    }
    public interface Seat {
        boolean matches(ServerLevel level, BlockPos chair);
        boolean sit(ServerLevel level, BlockPos chair, Mob body);
        default boolean available(ServerLevel level, BlockPos chair, Mob diner) { return true; }
        default int dependencyRadius() { return -1; }
        default long interests() { return Interests.ANY; }
    }
    private static final Map<ResourceLocation, Table> TABLES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Seat> SEATS = new LinkedHashMap<>();
    private static final TagKey<Block> DINING_TABLES = tag("dining/tables");
    private static final TagKey<Block> HOUSING_TABLES = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath("folkways_core", "housing/table"));
    private static final TagKey<Block> CHAIRS = tag("dining/chairs");
    private static final long FURNITURE = Interests.register("dining_furniture",
        state -> state.is(DINING_TABLES) || state.is(HOUSING_TABLES) || state.is(CHAIRS)
            || state.getBlock() instanceof StairBlock);
    private static final String SEAT_MARKER = "folkways_vanilla:dining_seat";
    private record ChunkKey(ServerLevel level, int x, int z) { }
    private record TableCell(BlockState state, boolean table) { }
    private static final class TableChunk {
        final LevelChunk chunk;
        final Map<BlockPos, TableCell> cells = new HashMap<>();
        final BlockWatch.Handle watch;
        final int radius;

        TableChunk(ServerLevel level, LevelChunk chunk, int radius, long interest) {
            this.chunk = chunk;
            this.radius = radius;
            watch = BlockWatch.immediate(level, BlockWatch.Shape.cells(List.of()), interest, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        if (change.section() == null) {
                            cells.clear();
                        } else {
                            cells.keySet().removeIf(at -> sectionIntersects(at, change.section()));
                        }
                    } else {
                        cells.keySet().removeIf(at -> Math.abs(at.getX() - change.cell().getX()) <= radius
                            && Math.abs(at.getY() - change.cell().getY()) <= radius
                            && Math.abs(at.getZ() - change.cell().getZ()) <= radius);
                    }
                }
                // Invalidated positions cease to be dependencies until queried again.
                watchShape();
            });
        }

        private boolean sectionIntersects(BlockPos at, SectionPos section) {
            return ((at.getX() - radius) >> 4) <= section.x() && ((at.getX() + radius) >> 4) >= section.x()
                && ((at.getY() - radius) >> 4) <= section.y() && ((at.getY() + radius) >> 4) >= section.y()
                && ((at.getZ() - radius) >> 4) <= section.z() && ((at.getZ() + radius) >> 4) >= section.z();
        }

        void put(BlockPos at, TableCell cell) {
            cells.put(at.immutable(), cell);
            watchShape();
        }

        private void watchShape() {
            watch.reshape(BlockWatch.Shape.around(cells.keySet(), radius));
        }
    }
    private static final Map<ChunkKey, TableChunk> TABLE_CHUNKS = new LinkedHashMap<>(16, 0.75f, true);
    private static boolean keepoutInstalled;
    private DiningTables() { }

    /** Furniture remains reachable from beside it, but its top is never a work or walking footing. */
    static synchronized void installKeepout() {
        if (keepoutInstalled) { return; }
        Keepouts.install(DiningTables.class, (level, x, y, z) -> level instanceof ServerLevel server
            && keepout(server, new BlockPos(x, y - 1, z)));
        NeoForge.EVENT_BUS.addListener(DiningTables::unloadChunk);
        NeoForge.EVENT_BUS.addListener(DiningTables::unloadLevel);
        keepoutInstalled = true;
    }

    private static void unloadChunk(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            var pos = event.getChunk().getPos();
            TableChunk removed = TABLE_CHUNKS.remove(new ChunkKey(level, pos.x, pos.z));
            if (removed != null) {
                removed.watch.close();
            }
        }
    }

    private static void unloadLevel(LevelEvent.Unload event) {
        TABLE_CHUNKS.entrySet().removeIf(entry -> {
            if (entry.getKey().level() != event.getLevel()) {
                return false;
            }
            entry.getValue().watch.close();
            return true;
        });
    }

    public static synchronized void register(ResourceLocation id, Table adapter) {
        if (TABLES.putIfAbsent(id, adapter) != null) { throw new IllegalArgumentException("duplicate dining table: " + id); }
        TABLE_CHUNKS.values().forEach(chunk -> chunk.watch.close());
        TABLE_CHUNKS.clear();
    }
    public static synchronized void registerSeat(ResourceLocation id, Seat adapter) {
        if (SEATS.putIfAbsent(id, adapter) != null) { throw new IllegalArgumentException("duplicate dining seat: " + id); }
    }
    public static Optional<Container> inventory(ServerLevel level, BlockPos table) {
        if (!level.isLoaded(table)) { return Optional.empty(); }
        for (Table adapter : TABLES.values()) {
            if (adapter.matches(level, table)) { return Optional.ofNullable(adapter.inventory(level, table)); }
        }
        return Optional.empty();
    }
    public static boolean placeFood(ServerLevel level, BlockPos table, ItemStack actual, Direction facing) {
        if (!level.isLoaded(table)) { return false; }
        for (Table adapter : TABLES.values()) {
            if (adapter.matches(level, table)) { return adapter.placeFood(level, table, actual, facing); }
        }
        return false;
    }
    /** Tags are synced to clients; adapters are installed during common setup. */
    public static boolean anyTable() {
        return !TABLES.isEmpty()
            || BuiltInRegistries.BLOCK.getTag(DINING_TABLES).filter(tables -> tables.size() > 0).isPresent()
            || BuiltInRegistries.BLOCK.getTag(HOUSING_TABLES).filter(tables -> tables.size() > 0).isPresent();
    }
    /** Resolve afresh so previews follow the current world's table tags. */
    public static Optional<BlockState> sample() {
        var preferred = TABLES.values().stream().filter(Table::preferredSample)
            .flatMap(adapter -> adapter.sample().stream()).findFirst();
        if (preferred.isPresent()) {
            return preferred;
        }
        for (TagKey<Block> tag : List.of(DINING_TABLES, HOUSING_TABLES)) {
            var tagged = BuiltInRegistries.BLOCK.getTag(tag)
                .flatMap(tables -> tables.stream().findFirst()).map(table -> table.value().defaultBlockState());
            if (tagged.isPresent()) { return tagged; }
        }
        return TABLES.values().stream().flatMap(adapter -> adapter.sample().stream()).findFirst();
    }
    private static boolean taggedTable(BlockState state) {
        return (state.is(DINING_TABLES) || state.is(HOUSING_TABLES))
            && (!(state.getBlock() instanceof SlabBlock) || state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM);
    }

    private static boolean keepout(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at)) { return false; }
        BlockState state = level.getBlockState(at);
        if (taggedTable(state)) { return true; }
        if (TABLES.isEmpty()) {
            return false;
        }
        if (TABLES.values().stream().anyMatch(adapter -> !adapter.stable() || adapter.dependencyRadius() < 0)) {
            return table(level, at);
        }
        int radius = TABLES.values().stream().mapToInt(Table::dependencyRadius).max().orElse(0);
        int x = at.getX() >> 4;
        int z = at.getZ() >> 4;
        LevelChunk loaded = level.getChunkSource().getChunkNow(x, z);
        if (loaded == null) { return false; }
        ChunkKey key = new ChunkKey(level, x, z);
        TableChunk chunk = TABLE_CHUNKS.get(key);
        if (chunk == null || chunk.chunk != loaded) {
            if (chunk != null) { chunk.watch.close(); }
            long interest = TABLES.values().stream().mapToLong(Table::interests).reduce(0, (one, other) -> one | other);
            chunk = new TableChunk(level, loaded, radius, interest);
            TABLE_CHUNKS.put(key, chunk);
            if (TABLE_CHUNKS.size() > 256) {
                ChunkKey oldest = TABLE_CHUNKS.keySet().iterator().next();
                TABLE_CHUNKS.remove(oldest).watch.close();
            }
        }
        TableCell cached = chunk.cells.get(at);
        if (cached != null && cached.state == state) { return cached.table; }
        boolean found = false;
        for (Table adapter : TABLES.values()) {
            if (adapter.matches(level, at)) { found = true; break; }
        }
        chunk.put(at, new TableCell(state, found));
        return found;
    }

    static long geometryInterest() {
        long interest = FURNITURE | Interests.FLUID | Interests.CONTAINER
            | GeometryCache.FOOTING;
        for (Table table : TABLES.values()) {
            interest |= table.interests();
        }
        for (Seat seat : SEATS.values()) {
            interest |= seat.interests();
        }
        return interest;
    }

    static int geometryRadius() {
        int radius = 0;
        for (Table table : TABLES.values()) {
            radius = Math.max(radius, table.dependencyRadius());
        }
        for (Seat seat : SEATS.values()) {
            radius = Math.max(radius, seat.dependencyRadius());
        }
        return 3 + radius;
    }

    static boolean unknownGeometry() {
        return TABLES.values().stream().anyMatch(table -> !table.stable() || table.dependencyRadius() < 0)
            || SEATS.values().stream().anyMatch(seat -> seat.dependencyRadius() < 0);
    }

    public static boolean table(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at)) { return false; }
        var state = level.getBlockState(at);
        if (taggedTable(state)) { return true; }
        for (Table adapter : TABLES.values()) {
            if (adapter.matches(level, at)) { return true; }
        }
        return false;
    }
    public static boolean chair(ServerLevel level, BlockPos at) {
        if (!level.isLoaded(at)) { return false; }
        var state = level.getBlockState(at);
        return state.is(CHAIRS)
            || state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM
            || SEATS.values().stream().anyMatch(adapter -> adapter.matches(level, at));
    }
    public static boolean available(ServerLevel level, BlockPos chair) {
        return available(level, chair, null);
    }
    /** An ongoing diner may keep its own seat; every other actual passenger blocks it. */
    public static boolean available(ServerLevel level, BlockPos chair, Mob diner) {
        if (!chair(level, chair)) { return false; }
        for (Seat adapter : SEATS.values()) {
            if (adapter.matches(level, chair)) { return adapter.available(level, chair, diner); }
        }
        return true;
    }
    public static boolean sit(ServerLevel level, BlockPos chair, Mob body) {
        if (body.level() != level || body.isPassenger() || !available(level, chair, body)) { return false; }
        for (Seat adapter : SEATS.values()) {
            if (adapter.matches(level, chair) && adapter.sit(level, chair, body)) {
                if (body.getVehicle() != null) { body.getPersistentData().putUUID(SEAT_MARKER, body.getVehicle().getUUID()); }
                return true;
            }
        }
        // Basic furniture uses the dining action's synchronized pose instead of an artificial mount.
        return false;
    }
    public static void stand(Mob body) {
        var data = body.getPersistentData();
        UUID vehicle = data.hasUUID(SEAT_MARKER) ? data.getUUID(SEAT_MARKER) : null;
        data.remove(SEAT_MARKER);
        if (vehicle != null && body.getVehicle() != null && vehicle.equals(body.getVehicle().getUUID())) {
            // Leave the resident on reachable footing beside the chair, ready for the next work route.
            io.github.izakyl.folkways.core.resident.api.WorkGesture.SIT.release(body);
        }
    }
    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("folkways_vanilla", path));
    }
}
