package io.github.izakyl.folkways.core.build;

import com.google.gson.JsonElement;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.state.api.StateRegistry;
import io.github.izakyl.folkways.core.world.api.Realm;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

public final class Buildings {

    private record Cached(long revision, Map<UUID, Building> buildings) {
    }

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();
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
        return execute(colony, building, inline, true);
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

    static void survey(Colony colony, MinecraftServer server) {
        // Only retire a nonempty record when every recorded cell is loaded and air. Standing buildings
        // normally reject on their first cell; incomplete observations never retire a record.
        for (Building building : all(colony)) {
            var level = building.anchor().level(server);
            if (!building.cells().isEmpty() && level.flatMap(building::stored).filter(cells -> cells.stream()
                    .allMatch(cell -> level.get().isLoaded(cell) && level.get().isEmptyBlock(cell))).isPresent()) {
                remove(colony, building.id());
            }
        }
    }

    public static List<Building> all(Colony colony) {
        return List.copyOf(cached(colony).buildings().values());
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
