package io.github.izakyl.folkways.core.build;

import com.google.gson.JsonElement;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import net.minecraft.network.chat.Component;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.BlockWatch;
import io.github.izakyl.folkways.core.world.api.Interests;
import io.github.izakyl.folkways.core.world.api.Realm;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class Buildings {

    private record Cached(long revision, Map<UUID, Building> buildings, List<Building> list) {
        Cached(long revision, Map<UUID, Building> buildings) {
            this(revision, buildings, List.copyOf(buildings.values()));
        }
    }

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();
    private static final Map<Colony, Observations> WATCHES = new WeakHashMap<>();
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("folkways_core", "buildings");

    static Result maintain(Colony colony, ServerLevel level, Blueprint blueprint, BlockPos anchor, Building building) {
        return maintain(colony, level, blueprint, anchor, building, false);
    }

    static Result maintain(Colony colony, ServerLevel level, Blueprint blueprint, BlockPos anchor, Building building,
            boolean orderCard) {
        String district = building.settings().getString("district:id");
        return AutomaticMaintenance.request(colony, level, building.id(), building.name(), anchor,
            blueprint.volume().size(), district.isEmpty() ? Optional.empty() : Optional.of(UUID.fromString(district)),
            orderCard);
    }

    static void retryMaintenance(Colony colony, MinecraftServer server) {
        AutomaticMaintenance.retry(colony, server);
    }

    private Buildings() {
    }

    static void unload(Colony colony, MinecraftServer server) {
        CACHE.remove(colony);
        var watches = WATCHES.remove(colony);
        if (watches != null) {
            watches.records.values().forEach(watch -> watch.handle.close());
        }
        AutomaticMaintenance.unload(colony);
    }

    public static Building completed(Colony colony, Building building) {
        return completed(colony, building, Optional.empty());
    }

    static Building completed(Colony colony, Building building, Optional<String> inline) {
        if (inline.isPresent()) {
            var settings = building.settings().copy();
            settings.putString(BuildingScripts.INLINE_SOURCE, inline.get());
            building = new Building(building.id(), building.source(), settings, building.name(), building.anchor(),
                building.facing(), building.cells(), building.marks(), building.builtAt(), building.ledger(),
                building.problems(), building.script());
        }
        put(colony, building);
        ColonyTopics.record(colony, new ColonyTopics.Topic(ResourceLocation.fromNamespaceAndPath("folkways_core", "built"),
            new ColonyTopics.Content(ColonyTopics.ContentType.OTHER, ResourceLocation.fromNamespaceAndPath("folkways_core", "building"), 1),
            building.anchor(), Optional.of(building.id()), Optional.of(Component.literal(building.name())),
            building.builtAt(), Set.of(), 1));
        Building completed = execute(colony, building, inline, true);
        if (completed.anchor().realm() instanceof Realm.Frame && ShipTerminals.hasMarks(completed)) {
            completed.anchor().level(ServerLifecycleHooks.getCurrentServer())
                .ifPresent(level -> ShipTerminals.completed(colony, level, completed));
        }
        return completed;
    }

    private static Building execute(Colony colony, Building building, Optional<String> inline, boolean capture) {
        Building result = BuildingScripts.run(colony, building, inline, capture);
        replace(colony, result);
        return result;
    }

    static void replace(Colony colony, Building result) {
        if (exists(colony, result.id())) {
            put(colony, result);
        }
    }

    private static void put(Colony colony, Building building) {
        var records = cached(colony).buildings();
        colony.keepEntry(ID, building.id().toString(), Optional.of(building.save()));
        records.put(building.id(), building);
        CACHE.put(colony, new Cached(colony.keptRevision(ID), records));
    }

    private static void remove(Colony colony, UUID id) {
        var records = cached(colony).buildings();
        colony.keepEntry(ID, id.toString(), Optional.empty());
        records.remove(id);
        CACHE.put(colony, new Cached(colony.keptRevision(ID), records));
        var watches = WATCHES.get(colony);
        if (watches != null) {
            Observation watch = watches.records.remove(id);
            watches.pending.remove(id);
            if (watch != null) {
                watch.handle.close();
            }
        }
        AutomaticMaintenance.dropBuilding(colony, id);
    }

    public record UndoResult(List<String> skipped, List<String> failed, List<Building.Entry> remaining) {
    }

    static UndoResult restore(List<Building.Entry> ledger, Function<String, JsonElement> current,
            Consumer<Building.Entry> restore) {
        List<String> skipped = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        List<Building.Entry> remaining = new ArrayList<>();
        for (Building.Entry entry : ledger.reversed()) {
            try {
                if (!current.apply(entry.path()).equals(entry.after())) {
                    skipped.add(entry.path());
                } else {
                    restore.accept(entry);
                }
            } catch (RuntimeException failure) {
                failed.add(entry.path() + ": " + failure.getMessage());
                remaining.add(entry);
            }
        }
        return new UndoResult(List.copyOf(skipped), List.copyOf(failed), List.copyOf(remaining.reversed()));
    }

    public static UndoResult undo(Colony colony, Building building) {
        var owned = new HashSet<String>();
        building.ledger().forEach(entry -> BuildingScripts.rememberCreation(entry, owned));
        var context = new StateContext(colony, new Actor.Building(building.id()), Scope.building(building, owned));
        var registry = StateRegistry.STATES;
        UndoResult result = restore(building.ledger(), path -> {
            var snapshot = registry.snapshot(context, false);
            return snapshot.get(snapshot.canonicalPath(path));
        }, entry -> {
            var operation = registry.operation(context, entry.path(), entry.before());
            var reply = registry.operations().prepare(context, operation.name(), operation.arguments())
                .apply().get().getNow(null);
            if (reply == null || reply.data().has("error")) {
                throw new IllegalStateException(reply == null ? "unfinished operation" : reply.data().toString());
            }
        });
        replace(colony, building.withLedger(result.remaining(), List.of()));
        return result;
    }

    public static UndoResult rerun(Colony colony, Building building) {
        UndoResult result = undo(colony, building);
        if (result.failed().isEmpty()) {
            all(colony).stream().filter(record -> record.id().equals(building.id())).findFirst()
                .ifPresent(record -> execute(colony, record, Optional.empty(), false));
        }
        return result;
    }

    public static UndoResult delete(Colony colony, Building building) {
        UndoResult result = undo(colony, building);
        remove(colony, building.id());
        return result;
    }

    /** Lets the ship a building was built as go from its moorings; fails when it is not held for this colony. */
    public static UndoResult launch(Colony colony, Building building) {
        boolean let = building.anchor().realm() instanceof Realm.Frame(UUID ship)
            && colony.service(BuildContent.ID, BuildPresence.class).map(site -> site.launch(ship)).orElse(false);
        return new UndoResult(List.of(), let ? List.of() : List.of("not_moored"), building.ledger());
    }

    public static boolean rename(Colony colony, UUID id, String name) {
        Building record = cached(colony).buildings().get(id);
        if (record == null) {
            return false;
        }
        put(colony, new Building(id, record.source(), record.settings(), name, record.anchor(),
            record.facing(), record.cells(), record.marks(), record.builtAt(),
            record.ledger(), record.problems(), record.script()));
        return true;
    }

    static boolean exists(Colony colony, UUID id) {
        return cached(colony).buildings().containsKey(id);
    }

    private static final class Observations {
        final Map<UUID, Observation> records = new LinkedHashMap<>();
        final Set<UUID> pending = new HashSet<>();
        long revision = -1;
    }

    private static final class Observation {
        final ServerLevel level;
        final List<BlockPos> cells;
        final BlockWatch.Handle handle;
        final Set<BlockPos> occupied = new HashSet<>();

        Observation(ServerLevel level, List<BlockPos> cells, Runnable candidate) {
            this.level = level;
            this.cells = cells;
            handle = BlockWatch.watch(level, BlockWatch.Shape.cells(cells), Interests.NON_AIR, changes -> {
                for (var change : changes) {
                    if (change.rebuild()) {
                        for (BlockPos cell : cells) {
                            if (change.section() == null || change.section().equals(SectionPos.of(cell))) {
                                read(cell, change.reason() == BlockWatch.Reason.UNLOADED);
                            }
                        }
                    } else {
                        read(change.cell(), false);
                    }
                }
                if (occupied.isEmpty()) {
                    candidate.run();
                }
            });
            cells.forEach(cell -> read(cell, false));
        }

        void read(BlockPos cell, boolean unloaded) {
            if (unloaded || !level.isLoaded(cell) || !level.isEmptyBlock(cell)) {
                occupied.add(cell);
            } else {
                occupied.remove(cell);
            }
        }
    }

    static void survey(Colony colony, MinecraftServer server) {
        var watches = WATCHES.computeIfAbsent(colony, ignored -> new Observations());
        long revision = colony.keptRevision(ID);
        if (watches.revision != revision) {
            watches.revision = revision;
            for (Building building : all(colony)) {
                if (building.cells().isEmpty()) {
                    continue;
                }
                // A ship's building is watched in its stored cells, wherever the ship has gone.
                building.anchor().level(server).ifPresent(level -> building.stored(level).ifPresent(cells -> {
                    Observation watch = watches.records.get(building.id());
                    if (watch == null || watch.level != level || !watch.cells.equals(cells)) {
                        if (watch != null) {
                            watch.handle.close();
                        }
                        watch = new Observation(level, cells, () -> watches.pending.add(building.id()));
                        watches.records.put(building.id(), watch);
                        if (watch.occupied.isEmpty()) {
                            watches.pending.add(building.id());
                        }
                    }
                }));
            }
            watches.records.keySet().removeIf(id -> {
                if (!exists(colony, id)) {
                    watches.records.get(id).handle.close();
                    return true;
                }
                return false;
            });
        }
        for (UUID id : List.copyOf(watches.pending)) {
            watches.pending.remove(id);
            Observation watch = watches.records.get(id);
            if (watch != null && watch.occupied.isEmpty() && watch.cells.stream()
                    .allMatch(cell -> watch.level.isLoaded(cell) && watch.level.isEmptyBlock(cell))) {
                remove(colony, id);
            }
        }
    }

    public static List<Building> all(Colony colony) {
        return cached(colony).list();
    }

    private static Cached cached(Colony colony) {
        long revision = colony.keptRevision(ID);
        Cached cached = CACHE.get(colony);
        if (cached == null || cached.revision() != revision) {
            Reader reader = Reader.of(colony.kept(ID));
            Map<UUID, Building> records = new LinkedHashMap<>();
            reader.keys().stream().map(reader::child).flatMap(Optional::stream)
                .map(Building::load).flatMap(Optional::stream)
                .sorted(Comparator.comparingLong(Building::builtAt).thenComparing(Building::id))
                .forEach(building -> records.put(building.id(), building));
            cached = new Cached(revision, records);
            CACHE.put(colony, cached);
        }
        return cached;
    }
}
