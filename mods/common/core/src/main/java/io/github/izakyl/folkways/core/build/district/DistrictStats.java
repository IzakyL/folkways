package io.github.izakyl.folkways.core.build.district;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.github.izakyl.folkways.core.build.AutomaticMaintenance;
import io.github.izakyl.folkways.core.build.BuildPresence;
import io.github.izakyl.folkways.core.build.DistrictGrowth;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import io.github.izakyl.folkways.core.facility.api.Facility;
import io.github.izakyl.folkways.core.facility.api.FacilityChanges;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.front.api.PastDay;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyScopes;
import io.github.izakyl.folkways.core.front.engine.colony.HeldFacilities;
import io.github.izakyl.folkways.core.front.engine.colony.PanelFacilities;
import io.github.izakyl.folkways.core.colony.api.Homes;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * What a district holds now, read from the world's facts over its area and never kept: who lives there (by the beds
 * {@link Homes} tells), which facilities stand there and how many cannot work, and what the colony's work made there
 * over the past day ({@link PastDay}). A district keeps no facts of its own; its card asks for these.
 *
 * <p>The area is the painted columns, from a little below the lowest paint of each to a building's height above the
 * highest. Facilities are found through an index of the colony's facilities by chunk, built again when a facility of
 * the level changes. Each district's figures are kept until its paint changes, a facility over one of its chunks
 * changes ({@link FacilityChanges}), or {@link #REFRESH_TICKS} pass, whichever is first; who lives where and what was
 * made change without a facility changing, and are caught up by that refresh. All of it runs on the server thread.
 */
public final class DistrictStats {

    /** How long figures stand at most before they are read again, in ticks. */
    public static final long REFRESH_TICKS = 300;
    /** How far below a column's lowest paint the area reaches. */
    private static final int BELOW = 4;
    /** How far above a column's highest paint the area reaches: a building's height. */
    private static final int ABOVE = 32;
    /** How many kinds of facility and goods a card is told at most. */
    private static final int MOST = 8;

    /** The facilities of one kind in the district, and how many of them cannot work now. */
    public record Group(ResourceLocation kind, boolean held, int count, int invalid) {
    }

    /** A district's figures: residents with a bed there, its facilities, and what was made there over a day. */
    public record Stats(int residents, int facilities, int invalid, List<Group> groups,
            Map<ResourceLocation, Long> made, long at) {
    }

    private record Cached(Set<SurfaceCell> cells, Area area, long revisions, Stats stats) {
    }

    private record Indexed(Operating operating, List<WorldPos> marks) {
    }

    private static final class Index {
        long revision = -1;
        long at;
        final Long2ObjectOpenHashMap<List<Indexed>> chunks = new Long2ObjectOpenHashMap<>();
    }

    private static final class Kept {
        final Colony colony;
        final Map<UUID, Cached> districts = new HashMap<>();
        final Map<ServerLevel, Index> indexes = new HashMap<>();

        Kept(Colony colony) {
            this.colony = colony;
        }
    }

    // By colony id; what a colony no longer loaded, razed or of a server gone keeps is let go on the next read.
    private static final Map<UUID, Kept> KEPT = new HashMap<>();

    private DistrictStats() {
    }

    /** The district's figures now, read again only when its cache no longer stands. */
    public static Optional<Stats> of(Colony colony, District district, ServerLevel any) {
        ServerLevel level = any.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, district.dimension()));
        if (level == null) {
            return Optional.empty();
        }
        KEPT.values().removeIf(stale -> Colonies.of(level.getServer(), stale.colony.id())
            .filter(live -> live == stale.colony).isEmpty());
        Kept kept = KEPT.get(colony.id());
        if (kept == null || kept.colony != colony) {
            kept = new Kept(colony);
            KEPT.put(colony.id(), kept);
        }
        long now = level.getGameTime();
        Cached cached = kept.districts.get(district.id());
        Area area = cached != null && cached.cells().equals(district.cells()) ? cached.area() : Area.of(district);
        long revisions = area.revisions(level);
        if (cached != null && cached.cells().equals(district.cells()) && cached.revisions() == revisions
                && now - cached.stats().at() < REFRESH_TICKS && now >= cached.stats().at()) {
            return Optional.of(cached.stats());
        }
        Stats stats = read(level, colony, area, index(level, colony, kept, now), now);
        kept.districts.put(district.id(), new Cached(district.cells(), area, revisions, stats));
        kept.districts.keySet().retainAll(Districts.all(colony).stream().map(District::id).toList());
        return Optional.of(stats);
    }

    private static Stats read(ServerLevel level, Colony colony, Area area, Index index, long now) {
        int residents = (int) Homes.of(colony).values().stream().filter(area::contains).count();
        Set<Operating> inside = new LinkedHashSet<>();
        area.chunks.forEach((long chunk) -> {
            List<Indexed> there = index.chunks.get(chunk);
            if (there != null) {
                there.stream().filter(entry -> entry.marks().stream().anyMatch(area::contains))
                    .forEach(entry -> inside.add(entry.operating()));
            }
        });
        Map<ResourceLocation, int[]> counts = new LinkedHashMap<>();
        Map<ResourceLocation, Boolean> held = new HashMap<>();
        int invalid = 0;
        for (Operating operating : inside) {
            boolean broken = invalid(level, operating);
            invalid += broken ? 1 : 0;
            int[] count = counts.computeIfAbsent(operating.kind(), ignored -> new int[2]);
            count[0]++;
            count[1] += broken ? 1 : 0;
            held.putIfAbsent(operating.kind(), operating instanceof HeldFacilities.Held);
        }
        List<Group> groups = counts.entrySet().stream()
            .map(entry -> new Group(entry.getKey(), held.get(entry.getKey()), entry.getValue()[0],
                entry.getValue()[1]))
            .sorted(Comparator.comparingInt(Group::count).reversed()
                .thenComparing(group -> group.kind().toString()))
            .toList();
        Map<ResourceLocation, Long> made = new LinkedHashMap<>();
        PastDay.madeWithin(colony, area::contains, now - PastDay.TICKS).entrySet().stream().limit(MOST)
            .forEach(entry -> made.put(entry.getKey(), entry.getValue()));
        return new Stats(residents, inside.size(), invalid, groups, made, now);
    }

    private static boolean invalid(ServerLevel level, Operating operating) {
        try {
            return operating.loaded(level.getServer()).filter(at -> at == level)
                .map(at -> operating.facility().invalidReason(at).isPresent()).orElse(false);
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    // ------------------------------------------------------------------------------------------- facilities by chunk

    private static Index index(ServerLevel level, Colony colony, Kept kept, long now) {
        Index index = kept.indexes.computeIfAbsent(level, ignored -> new Index());
        long revision = FacilityChanges.revision(level);
        if (index.revision == revision && now - index.at < REFRESH_TICKS && now >= index.at) {
            return index;
        }
        index.revision = revision;
        index.at = now;
        index.chunks.clear();
        for (Operating operating : Operations.all(colony)) {
            if (operating instanceof ColonyScopes.Scope || operating instanceof PanelFacilities.Section
                    || operating.effectiveVisibility() != Visibility.SHOWN) {
                continue;
            }
            List<WorldPos> marks = marks(level, operating.facility());
            if (marks.isEmpty()) {
                continue;
            }
            Indexed entry = new Indexed(operating, marks);
            LongSet chunks = new LongOpenHashSet();
            marks.forEach(mark -> chunks.add(chunk(mark.cell())));
            chunks.forEach((long chunk) -> index.chunks.computeIfAbsent(chunk, ignored -> new ArrayList<>())
                .add(entry));
        }
        return index;
    }

    /** The cells a facility is found by: its site and, once loaded, the blocks of its extent and its boxes' corners. */
    private static List<WorldPos> marks(ServerLevel level, Facility facility) {
        List<WorldPos> marks = new ArrayList<>();
        try {
            WorldPos site = facility.site();
            if (!site.in(level.dimension())) {
                return List.of();
            }
            marks.add(site);
            if (!level.isLoaded(site.cell())) {
                return marks;
            }
            for (FacilityExtent.Element element : facility.extent(level).elements()) {
                if (element instanceof FacilityExtent.Block block && block.pos().in(level.dimension())) {
                    marks.add(block.pos());
                } else if (element instanceof FacilityExtent.Box box && box.realm().isDimension(level.dimension())) {
                    marks.add(new WorldPos(box.realm(), box.min()));
                    marks.add(new WorldPos(box.realm(), box.max()));
                    marks.add(new WorldPos(box.realm(), new BlockPos((box.min().getX() + box.max().getX()) / 2,
                        (box.min().getY() + box.max().getY()) / 2, (box.min().getZ() + box.max().getZ()) / 2)));
                }
            }
        } catch (RuntimeException unreadable) {
            return marks;
        }
        return marks;
    }

    private static long chunk(BlockPos cell) {
        return ChunkPos.asLong(cell.getX() >> 4, cell.getZ() >> 4);
    }

    // ------------------------------------------------------------------------------------------------------ the area

    /** The painted columns of a district, each with the heights it reaches, and the chunks they lie in. */
    private record Area(ResourceKey<Level> dimension, Map<Long, int[]> columns, LongSet chunks) {

        static Area of(District district) {
            Map<Long, int[]> columns = new HashMap<>();
            LongSet chunks = new LongOpenHashSet();
            for (SurfaceCell cell : district.cells()) {
                int y = cell.block().getY();
                columns.merge(column(cell.x(), cell.z()), new int[]{y, y},
                    (had, one) -> new int[]{Math.min(had[0], y), Math.max(had[1], y)});
                chunks.add(chunk(cell.block()));
            }
            return new Area(ResourceKey.create(Registries.DIMENSION, district.dimension()), columns, chunks);
        }

        boolean contains(WorldPos pos) {
            if (!pos.in(dimension)) {
                return false;
            }
            int[] heights = columns.get(column(pos.cell().getX(), pos.cell().getZ()));
            return heights != null && pos.cell().getY() >= heights[0] - BELOW && pos.cell().getY() <= heights[1] + ABOVE;
        }

        /** The sum of the change counters over the area's chunks, which only grows while anything there changes. */
        long revisions(ServerLevel level) {
            long[] sum = {0};
            chunks.forEach((long chunk) -> sum[0] += FacilityChanges.revision(level, chunk));
            return sum[0];
        }

        private static long column(int x, int z) {
            return ((long) x << 32) | (z & 0xFFFFFFFFL);
        }
    }

    // ------------------------------------------------------------------------------------------------- for the card

    /** Current construction status, shared by the state tree and the overhead tool. */
    public record Status(List<String> lots, JsonObject progress, JsonArray maintenance, String realize) {
    }

    public static Status status(Colony colony, District district, ServerLevel level) {
        List<String> lots = new ArrayList<>();
        Map<String, Integer> counts = new HashMap<>();
        for (var lot : district.plan().lots()) {
            String state = level == null ? "unreachable" : DistrictGrowth.lotState(level, colony, district, lot);
            lots.add(state);
            counts.merge(state, 1, Integer::sum);
        }
        JsonObject progress = new JsonObject();
        progress.addProperty("lots", lots.size());
        for (String state : List.of("built", "filed", "waiting_street")) {
            progress.addProperty(state, counts.getOrDefault(state, 0));
            counts.remove(state);
        }
        counts.remove("printing");
        JsonObject blocked = new JsonObject();
        counts.forEach(blocked::addProperty);
        progress.add("blocked", blocked);
        JsonArray maintenance = new JsonArray();
        AutomaticMaintenance.forDistrict(colony, district.id()).forEach(entry -> {
            JsonObject status = new JsonObject();
            status.addProperty("building", entry.id().toString());
            status.addProperty("name", entry.name());
            status.addProperty("reason", entry.reason().name().toLowerCase(java.util.Locale.ROOT));
            maintenance.add(status);
        });
        return new Status(List.copyOf(lots), progress, maintenance,
            BuildPresence.districtPaused(colony, district.id()) ? "paused" : "build");
    }

    /** The card's answer: the figures of the district {@code id} names, or a refusal. */
    static JsonObject reply(ServerLevel level, Colony colony, JsonObject body) {
        JsonObject reply = new JsonObject();
        Optional<District> district = Optional.empty();
        try {
            UUID id = UUID.fromString(body.get("id").getAsString());
            district = Districts.all(colony).stream().filter(found -> found.id().equals(id)).findFirst();
        } catch (RuntimeException unreadable) {
            // Refused below.
        }
        Optional<Stats> stats = district.flatMap(found -> of(colony, found, level));
        if (stats.isEmpty()) {
            reply.addProperty("applied", false);
            reply.addProperty("reason", "unknown_district");
            return reply;
        }
        reply.addProperty("applied", true);
        reply.addProperty("id", district.get().id().toString());
        reply.addProperty("residents", stats.get().residents());
        reply.addProperty("facilities", stats.get().facilities());
        reply.addProperty("invalid", stats.get().invalid());
        JsonArray groups = new JsonArray();
        stats.get().groups().stream().limit(MOST).forEach(group -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("kind", group.kind().toString());
            entry.addProperty("held", group.held());
            entry.addProperty("count", group.count());
            entry.addProperty("invalid", group.invalid());
            groups.add(entry);
        });
        reply.add("groups", groups);
        JsonArray made = new JsonArray();
        stats.get().made().forEach((item, count) -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("item", item.toString());
            entry.addProperty("count", count);
            made.add(entry);
        });
        reply.add("made", made);
        return reply;
    }
}
