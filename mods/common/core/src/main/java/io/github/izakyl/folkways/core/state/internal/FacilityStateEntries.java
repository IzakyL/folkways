package io.github.izakyl.folkways.core.state.internal;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Visibility;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.facility.api.Contribution;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.facility.api.FacilityDeclarations;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.facility.api.Facility;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.facility.api.Operations;
import io.github.izakyl.folkways.core.facility.api.Routine;
import io.github.izakyl.folkways.core.facility.api.Trigger;
import io.github.izakyl.folkways.core.facility.api.control.Reading;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.state.api.Actor;
import io.github.izakyl.folkways.core.state.api.Scope;
import io.github.izakyl.folkways.core.state.api.StateContext;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Persistent named declarations attached to facilities, independent of the building undo ledger. */
public final class FacilityStateEntries {

    private static final ResourceLocation ID = PlatformIds.of("folkways_core", "facility_state");
    private static final Map<Colony, Map<String, Entry>> CACHE = new WeakHashMap<>();
    private static final Map<Colony, Map<UUID, List<Entry>>> OWNERS = new WeakHashMap<>();

    public record Entry(String path, UUID owner, boolean carrier, WorldPos at, JsonObject value) implements FacilityDeclarations.Entry {

        @Override
        public Optional<Contribution> projection(Colony colony) {
            return FacilityStateEntries.projection(colony, this);
        }

        @Override
        public boolean isNode() {
            return path.startsWith("nodes/");
        }

        @Override
        public Node node(ServerLevel level) {
            return FacilityStateEntries.node(this, level);
        }

        @Override
        public boolean wanted(ServerLevel level) {
            return NodeStatePaths.wanted(level, at, value);
        }
    }

    private FacilityStateEntries() {
    }

    public static void install() {
        FacilityDeclarations.install(new FacilityDeclarations.Source() {
            @Override
            public List<Entry> owned(Colony colony, UUID owner, ServerLevel level) {
                return FacilityStateEntries.owned(colony, owner, level);
            }

            @Override
            public void release(Colony colony, UUID owner) {
                FacilityStateEntries.release(colony, owner);
            }

            @Override
            public void refresh(Colony colony, MinecraftServer server) {
                FacilityStateEntries.refresh(colony, server);
            }

            @Override
            public void unload(Colony colony, MinecraftServer server) {
                FacilityStateEntries.unload(colony, server);
            }
        });
        Operations.register((colony, id) -> all(colony).values().stream()
            .filter(entry -> entry.carrier() && entry.owner().equals(id)).findFirst()
            .map(entry -> carrier(colony, entry)));
        Operations.listing(colony -> all(colony).values().stream().filter(Entry::carrier)
            .map(entry -> carrier(colony, entry)).toList());
    }

    static Map<String, Entry> entries(Colony colony, String prefix) {
        Map<String, Entry> result = new LinkedHashMap<>();
        all(colony).forEach((path, entry) -> {
            if (path.startsWith(prefix + "/")) {
                result.put(path.substring(prefix.length() + 1), entry);
            }
        });
        return result;
    }

    private static Map<String, Entry> all(Colony colony) {
        return CACHE.computeIfAbsent(colony, unused -> {
            Map<String, Entry> loaded = new LinkedHashMap<>();
            for (Reader reader : Reader.of(colony.kept(ID)).children("entries")) {
                String path = reader.string("path").orElseThrow();
                loaded.put(path, new Entry(path, reader.uuid("owner").orElseThrow(),
                    reader.flag("carrier").orElseThrow(),
                    reader.child("at").flatMap(WorldPos::load).orElseThrow(),
                    JsonParser.parseString(new String(reader.blob("value").orElseThrow().getByteArray("json"),
                        StandardCharsets.UTF_8)).getAsJsonObject()));
            }
            return loaded;
        });
    }

    private static void save(Colony colony) {
        OWNERS.remove(colony);
        colony.keep(ID, Writer.of().children("entries", all(colony).values(), entry -> {
            var value = new CompoundTag();
            value.putByteArray("json", entry.value().toString().getBytes(StandardCharsets.UTF_8));
            return Writer.of().string("path", entry.path()).uuid("owner", entry.owner())
                .flag("carrier", entry.carrier()).blob("at", entry.at().save()).blob("value", value).tag();
        }).tag());
    }

    static void put(StateContext context, String prefix, String name, WorldPos at, JsonObject value) {
        UUID owner = UUID.randomUUID();
        var stored = value.deepCopy();
        stored.addProperty("dimension", at.level(context.server()).orElseThrow().dimension().location().toString());
        String path = prefix + "/" + name;
        all(context.colony()).put(path, new Entry(path, owner, true, at, stored));
        save(context.colony());
        refresh(context.colony(), context.server());
        Facilities.refresh(context.colony(), owner);
    }

    static void nameHolding(StateContext context, JsonObject args, UUID owner, WorldPos at) {
        if (args.has("name")) {
            String path = "facilities/" + args.get("name").getAsString();
            all(context.colony()).put(path, new Entry(path, owner, false, at, new JsonObject()));
            save(context.colony());
        }
    }

    static void remove(StateContext context, String prefix, String name) {
        Entry entry = all(context.colony()).remove(prefix + "/" + name);
        if (entry != null) {
            save(context.colony());
            if (entry.carrier()) {
                Operators.removeFacility(context.colony(), entry.owner());
                entry.at().level(context.server()).ifPresent(level ->
                    Facilities.unregister(level, context.colony().id(), entry.owner()));
            } else {
                Facilities.refresh(context.colony(), entry.owner());
            }
        }
    }

    public static void release(Colony colony, UUID owner) {
        if (all(colony).values().removeIf(entry -> entry.owner().equals(owner))) {
            save(colony);
            Facilities.refresh(colony, owner);
        }
    }

    public static void refresh(Colony colony, MinecraftServer server) {
        for (Entry entry : all(colony).values()) {
            if (entry.carrier()) {
                entry.at().level(server).filter(level -> level.isLoaded(entry.at().block(level)))
                    .filter(level -> !Facilities.registered(level, colony.id(), entry.owner()))
                    .ifPresent(level -> Facilities.register(level, colony, carrier(colony, entry)));
            }
        }
    }

    public static void unload(Colony colony, MinecraftServer server) {
        for (Entry entry : all(colony).values()) {
            if (entry.carrier()) {
                entry.at().level(server).ifPresent(level -> Facilities.unregister(level, colony.id(), entry.owner()));
            }
        }
        CACHE.remove(colony);
        OWNERS.remove(colony);
    }

    public static List<Entry> owned(Colony colony, UUID owner, ServerLevel level) {
        return OWNERS.computeIfAbsent(colony, unused -> all(colony).values().stream()
                .filter(entry -> !entry.path().startsWith("facilities/"))
                .collect(java.util.stream.Collectors.groupingBy(Entry::owner)))
            .getOrDefault(owner, List.of()).stream().filter(entry -> entry.at().in(level)).toList();
    }

    public static Optional<Contribution> projection(Colony colony, Entry entry) {
        var context = new StateContext(colony, new Actor.Building(entry.owner()), Scope.COLONY);
        if (entry.path().startsWith("fields/")) {
            return Optional.of(new Contribution.Field(FieldStatePaths.source(context, entry.value()).value()));
        }
        return Optional.empty();
    }

    public static io.github.izakyl.folkways.core.work.api.Node node(Entry entry, ServerLevel level) {
        return NodeStatePaths.createNode(level, entry.at(), entry.value());
    }

    private static Carrier carrier(Colony colony, Entry entry) {
        var extent = FacilityExtent.blocks(List.of(entry.at()));
        return new Carrier(entry, extent);
    }

    private record Carrier(Entry entry, FacilityExtent extent) implements Facility, Operating {

        @Override
        public UUID id() {
            return entry.owner();
        }

        @Override
        public WorldPos site() {
            return entry.at();
        }

        @Override
        public Visibility visibility() {
            return Visibility.HIDDEN;
        }

        @Override
        public boolean exclusiveExtent() {
            return false;
        }

        @Override
        public FacilityExtent extent(ServerLevel level) {
            return extent;
        }

        @Override
        public Card card() {
            return Facility.super.card();
        }

        @Override
        public Facility facility() {
            return this;
        }

        @Override
        public Component title() {
            return Component.literal(entry.path());
        }

        @Override
        public Optional<ServerLevel> loaded(MinecraftServer server) {
            return site().level(server).filter(level -> level.isLoaded(site().block(level)));
        }

        @Override
        public Map<String, Boolean> switches() {
            return Map.of();
        }

        @Override
        public List<String> running() {
            return List.of();
        }

        @Override
        public Optional<Recent> recent() {
            return Optional.empty();
        }

        @Override
        public Optional<String> disabled(String routine, Map<String, Value> enabledWhen) {
            return Optional.of("unknown");
        }

        @Override
        public List<DefinedFacilities.Problem> run(ServerPlayer by, String routine, Map<String, Value> arguments) {
            return List.of();
        }

        @Override
        public List<DefinedFacilities.Problem> setParameter(String parameter, Value value) {
            return List.of();
        }

        @Override
        public List<DefinedFacilities.Problem> toggle(String trigger, boolean enabled) {
            return List.of();
        }

        @Override
        public Map<String, Routine.Use> routines() {
            return Map.of();
        }

        @Override
        public List<Trigger> triggers() {
            return List.of();
        }

        @Override
        public Map<String, Value> parameters() {
            return Map.of();
        }

        @Override
        public Map<String, Reading> readings(ServerLevel level) {
            return Map.of();
        }
    }
}
