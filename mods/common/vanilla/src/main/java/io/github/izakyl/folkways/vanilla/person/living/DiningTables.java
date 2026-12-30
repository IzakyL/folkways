package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.PersistentTags;
import io.github.izakyl.folkways.vanilla.world.GeometryCache;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

/** Dining furniture integrations, separate from colony ingredient storage. */
public final class DiningTables {
    public interface Table {
        boolean matches(ServerLevel level, BlockPos table);
        default boolean matches(ServerLevel level, BlockPos table, BlockState state) {
            return matches(level, table);
        }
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
        PlatformIds.of("folkways_core", "housing/table"));
    private static final TagKey<Block> CHAIRS = tag("dining/chairs");
    private static final long FURNITURE = Interests.register("dining_furniture",
        state -> state.is(DINING_TABLES) || state.is(HOUSING_TABLES) || state.is(CHAIRS)
            || state.getBlock() instanceof StairBlock);
    private static final String SEAT_MARKER = "folkways_vanilla:dining_seat";
    private DiningTables() { }

    public static synchronized void register(ResourceLocation id, Table adapter) {
        if (TABLES.putIfAbsent(id, adapter) != null) { throw new IllegalArgumentException("duplicate dining table: " + id); }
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
        return state.is(DINING_TABLES) || state.is(HOUSING_TABLES) || matchesAdapter(level, at, state);
    }

    static boolean matchesAdapter(ServerLevel level, BlockPos at, BlockState state) {
        for (Table adapter : TABLES.values()) {
            if (adapter.matches(level, at, state)) { return true; }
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
                if (body.getVehicle() != null) { PersistentTags.get(body).putUUID(SEAT_MARKER, body.getVehicle().getUUID()); }
                return true;
            }
        }
        // Basic furniture uses the dining action's synchronized pose instead of an artificial mount.
        return false;
    }
    public static void stand(Mob body) {
        var data = PersistentTags.get(body);
        UUID vehicle = data.hasUUID(SEAT_MARKER) ? data.getUUID(SEAT_MARKER) : null;
        data.remove(SEAT_MARKER);
        if (vehicle != null && body.getVehicle() != null && vehicle.equals(body.getVehicle().getUUID())) {
            // Leave the resident on reachable footing beside the chair, ready for the next work route.
            io.github.izakyl.folkways.core.resident.api.WorkGesture.SIT.release(body);
        }
    }
    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, PlatformIds.of("folkways_vanilla", path));
    }
}
