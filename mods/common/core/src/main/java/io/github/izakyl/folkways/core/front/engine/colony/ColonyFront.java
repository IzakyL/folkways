package io.github.izakyl.folkways.core.front.engine.colony;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.api.ToolPolicy;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.core.front.api.CoreSettings;
import io.github.izakyl.folkways.core.front.api.DrawnFacilities.Result;
import io.github.izakyl.folkways.core.front.api.FrontView;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.front.engine.colony.ZoneDrafts.Duplicates;
import io.github.izakyl.folkways.core.front.engine.net.ColonyOverviews;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

// What the book draws on a colony: the areas and lines it holds for the plugins that drew them, and the settings
// a player chose for each, and for the colony as a whole. Where they lie is the colony's; the settings are kept here.
public final class ColonyFront implements FrontView {

    public static final ResourceLocation OWNER =
        Fronts.OWNER;
    /** Where the parameters of a colony's holdings and of the colony as a whole are kept. */
    public static final ResourceLocation KEEP = PlatformIds.of("folkways_core", "facilities");

    private static final String TAG_HOLDINGS = "holdings";
    private static final String TAG_COLONY = "colony";
    private long keptRevision;

    private static final Map<UUID, ColonyFront> HELD = new ConcurrentHashMap<>();

    private volatile ToolPolicy toolRules;

    private record ZoneKey(UUID id, ResourceKey<Level> dimension) {
    }

    private record CachedZone(Claim holding, ColonySettings settings,
        Map<Realm, Optional<BlockPos>> origins, Optional<ColonyZone> zone) {
        static CachedZone of(Claim holding, ColonySettings settings, ServerLevel level) {
            Map<Realm, Optional<BlockPos>> origins = new LinkedHashMap<>();
            ((Claimed.Area) holding.what()).covered().forEach(at -> origins.computeIfAbsent(at.realm(),
                realm -> WorldSpaces.storage(level, new WorldPos(realm, BlockPos.ZERO))));
            return new CachedZone(holding, settings, Map.copyOf(origins), ColonyZone.in(holding, level, settings));
        }

        boolean matches(Claim current, ColonySettings chosen, ServerLevel level) {
            return holding == current && settings.equals(chosen)
                && origins.entrySet().stream()
                .allMatch(entry -> entry.getValue().equals(
                    WorldSpaces.storage(level, new WorldPos(entry.getKey(), BlockPos.ZERO))));
        }
    }

    private final Map<ZoneKey, CachedZone> zoneCache = new LinkedHashMap<>();
    private final Colony colony;
    private final Map<UUID, ColonySettings> drawn = new LinkedHashMap<>();
    private final Map<ResourceLocation, ColonySettings> settings = new LinkedHashMap<>();

    private ColonyFront(Colony colony) {
        this.colony = colony;
        settings.putAll(ColonySchemas.fresh());
    }

    public static ColonyFront of(Colony colony) {
        ColonyFront held = HELD.get(colony.id());
        if (held != null && held.colony == colony && held.keptRevision == colony.keptRevision(KEEP)) {
            return held;
        }
        ColonyFront afresh = read(colony);
        HELD.put(colony.id(), afresh);
        return afresh;
    }

    public static void refresh(Colony colony) {
        ColonyFront front = read(colony);
        front.write();
    }

    public static void forget(UUID colony) {
        HELD.remove(colony);
        ColonyOverviews.forget(colony);
    }

    public static void forgetAll() {
        HELD.clear();
    }

    public long stocked(MinecraftServer server, ItemSpec what) {
        return ColonyStocks.available(colony, server, what);
    }

    public List<ColonyZone> zonesIn(ServerLevel level) {
        List<ColonyZone> found = new ArrayList<>();
        zoneCache.keySet().removeIf(key -> colony.claim(key.id()).isEmpty());
        for (Claim holding : colony.claims()) {
            if (holding.what() instanceof Claimed.Area) {
                zoneIn(holding, level).ifPresent(found::add);
            }
        }
        return List.copyOf(found);
    }

    // Every zone, each in the level its first cell lies in.
    public List<ColonyZone> zones() {
        List<ColonyZone> found = new ArrayList<>();
        for (Claim holding : colony.claims()) {
            resolved(holding).ifPresent(found::add);
        }
        return List.copyOf(found);
    }

    public Optional<ColonyZone> zone(UUID zone) {
        return colony.claim(zone).flatMap(this::resolved);
    }

    private Optional<ColonyZone> resolved(Claim holding) {
        MinecraftServer server = GameRuntime.currentServer();
        if (server == null || !(holding.what() instanceof Claimed.Area)) {
            return Optional.empty();
        }
        return ((Claimed.Area) holding.what()).covered().iterator().next().level(server)
            .flatMap(level -> zoneIn(holding, level));
    }

    // Storage coordinates change when the holding or its frame changes, not on every colony tick.
    private Optional<ColonyZone> zoneIn(Claim holding, ServerLevel level) {
        ColonySettings chosen = settingsOf(holding);
        ZoneKey key = new ZoneKey(holding.id(), level.dimension());
        CachedZone cached = zoneCache.get(key);
        if (cached == null || !cached.matches(holding, chosen, level)) {
            cached = CachedZone.of(holding, chosen, level);
            zoneCache.put(key, cached);
        }
        return cached.zone();
    }

    public Optional<ColonyZone> addZone(ServerLevel level, ResourceLocation delegation, Set<BlockPos> cells,
            ColonySettings chosen) {
        return drawZone(level, delegation, cells, chosen, Duplicates.ALLOW).map(Result::view);
    }

    Optional<Result<ColonyZone>> drawZone(ServerLevel level, ResourceLocation delegation, Set<BlockPos> cells,
            ColonySettings chosen, Duplicates duplicates) {
        Set<WorldPos> covered = new LinkedHashSet<>(cells.size());
        cells.forEach(cell -> covered.add(WorldPos.of(level, cell)));
        return draw(delegation, new Claimed.Area(covered), chosen, duplicates,
            (holding, settled) -> ColonyZone.in(holding, level, settled));
    }

    public void putZone(ServerLevel level, UUID id, ResourceLocation delegation, Set<BlockPos> cells,
            ColonySettings chosen) {
        Set<WorldPos> covered = new LinkedHashSet<>(cells.size());
        cells.forEach(cell -> covered.add(WorldPos.of(level, cell)));
        colony.putArea(id, delegation, new Claimed.Area(covered));
        drawn.put(id, ColonySchemas.conformDelegation(delegation, chosen));
        write();
    }

    public List<ColonyPath> paths() {
        MinecraftServer server = GameRuntime.currentServer();
        if (server == null) {
            return List.of();
        }
        List<ColonyPath> found = new ArrayList<>();
        for (Claim holding : colony.claims()) {
            if (holding.what() instanceof Claimed.Line) {
                ColonyPath.of(holding, server, settingsOf(holding)).ifPresent(found::add);
            }
        }
        return List.copyOf(found);
    }

    public Optional<ColonyPath> path(UUID id) {
        MinecraftServer server = GameRuntime.currentServer();
        return colony.claim(id).flatMap(holding -> ColonyPath.of(holding, server, settingsOf(holding)));
    }

    public Optional<ColonyPath> addPath(ServerLevel level, ResourceLocation delegation, List<BlockPos> points,
            ColonySettings chosen) {
        return drawPath(level, delegation, points, chosen, Duplicates.ALLOW).map(Result::view);
    }

    Optional<Result<ColonyPath>> drawPath(ServerLevel level, ResourceLocation delegation, List<BlockPos> points,
            ColonySettings chosen, Duplicates duplicates) {
        List<WorldPos> line = new ArrayList<>(points.size());
        points.forEach(point -> line.add(WorldPos.of(level, point)));
        return draw(delegation, new Claimed.Line(line), chosen, duplicates,
            (holding, settled) -> ColonyPath.of(holding, level.getServer(), settled));
    }

    private <T> Optional<Result<T>> draw(ResourceLocation delegation, Claimed shape, ColonySettings chosen,
            Duplicates duplicates, BiFunction<Claim, ColonySettings, Optional<T>> view) {
        ColonySettings settled = ColonySchemas.conformDelegation(delegation, chosen);
        if (duplicates == Duplicates.REUSE) {
            for (Claim holding : colony.claims(delegation)) {
                if (shape.equals(holding.what()) && settled.equals(settingsOf(holding))) {
                    return view.apply(holding, settled).map(existing -> new Result<>(existing, false));
                }
            }
        }
        return colony.hold(delegation, shape).flatMap(holding -> {
            drawn.put(holding.id(), settled);
            write();
            return view.apply(holding, settled).map(added -> new Result<>(added, true));
        });
    }

    // Replaces the settings drawn on a zone or a path.
    public boolean setDrawn(UUID id, ColonySettings chosen) {
        Optional<Claim> holding = colony.claim(id);
        if (holding.isEmpty()) {
            return false;
        }
        ColonySettings settled = ColonySchemas.conformDelegation(holding.get().owner(), chosen);
        if (settled.equals(settingsOf(holding.get()))) {
            return false;
        }
        drawn.put(id, settled);
        write();
        return true;
    }

    // Lets go a zone or a path the book drew.
    public boolean erase(UUID id) {
        Optional<Claim> holding = colony.claim(id)
            .filter(held -> held.what() instanceof Claimed.Area || held.what() instanceof Claimed.Line);
        if (holding.isEmpty()) {
            return false;
        }
        colony.release(id, ClaimRelease.LET_GO);
        drawn.remove(id);
        write();
        return true;
    }

    /** The settings chosen for any holding the book drew or pointed at: a zone, a path, a block or a point. */
    public Optional<ColonySettings> drawn(UUID id) {
        return colony.claim(id).map(this::settingsOf);
    }

    private ColonySettings settingsOf(Claim holding) {
        ColonySettings chosen = drawn.get(holding.id());
        return chosen != null ? chosen : ColonySettings.byDefault(ColonySchemas.ofDelegation(holding.owner()));
    }

    public ColonySettings settings(ResourceLocation scope) {
        ColonySettings held = settings.get(scope);
        return held == null ? ColonySettings.empty() : held;
    }

    public boolean setSetting(ResourceLocation scope, String key, ColonySettings.Value value) {
        ColonySettings held = settings.get(scope);
        if (held == null) {
            return false;
        }
        ColonySettings.Value standing = held.conformedTo(ColonySchemas.of(scope)).valueOf(key).orElse(null);
        if (standing == null || standing.getClass() != value.getClass()) {
            return false;
        }
        ColonySettings next = ColonySchemas.conform(scope, held.with(key, value));
        if (next.equals(held)) {
            return false;
        }
        settings.put(scope, next);
        toolRules = null;
        write();
        return true;
    }

    public static void toolsReloaded() {
        HELD.values().forEach(front -> front.toolRules = null);
    }

    public ToolPolicy toolRules() {
        if (toolRules == null) {
            Map<ResourceLocation, Set<Item>> allowed = new LinkedHashMap<>();
            for (var vocation : Vocations.all()) {
                ColonySettings effective = settings(vocation.id()).conformedTo(
                    new Schema(List.of(CoreSettings.tool(vocation))));
                allowed.put(vocation.id(), effective.items("tool")
                    .map(Goods::members).orElse(Set.of()));
            }
            toolRules = new ToolPolicy(allowed);
        }
        return toolRules;
    }

    private void write() {
        toolRules = null;
        drawn.keySet().removeIf(id -> colony.claim(id).isEmpty());
        colony.keep(KEEP, save());
        keptRevision = colony.keptRevision(KEEP);
        ColonyOverviews.forget(colony.id());
        HELD.put(colony.id(), this);
    }

    private CompoundTag save() {
        Writer writer = Writer.of();
        Writer byHolding = writer.child(TAG_HOLDINGS);
        drawn.forEach((id, held) -> byHolding.blob(id.toString(),
            io.github.izakyl.folkways.core.facility.api.control.Value.saveAll(held.parameters())));
        Writer scopes = writer.child(TAG_COLONY);
        settings.forEach((scope, held) -> scopes.blob(scope.toString(),
            io.github.izakyl.folkways.core.facility.api.control.Value.saveAll(held.parameters())));
        return writer.tag();
    }

    private static ColonyFront read(Colony colony) {
        ColonyFront front = new ColonyFront(colony);
        front.keptRevision = colony.keptRevision(KEEP);
        Reader reader = Reader.of(colony.kept(KEEP));
        if (reader.keys().isEmpty()) {
            return front;
        }
        CompoundTag kept = colony.kept(KEEP);
        Reader byHolding = reader.child(TAG_HOLDINGS).orElseThrow();
        for (String key : byHolding.keys()) {
            UUID id = UUID.fromString(key);
            Optional<Claim> holding = colony.claim(id);
            if (holding.isEmpty()) {
                // Claims can be released outside the front while its last saved drawing still names them.
                continue;
            }
            ResourceLocation delegation = holding.get().owner();
            ColonySettings loaded = ColonySettings.ofParameters(io.github.izakyl.folkways.core.facility.api.control.Value
                .loadAll(parameters(kept.getCompound(TAG_HOLDINGS), key)));
            front.drawn.put(id, ColonySchemas.conformDelegation(delegation, loaded));
        }
        Map<ResourceLocation, ColonySettings> loaded = new LinkedHashMap<>();
        Reader scopes = reader.child(TAG_COLONY).orElseThrow();
        for (String key : scopes.keys()) {
            ResourceLocation scope = PlatformIds.parse(key);
            loaded.put(scope, ColonySettings.ofParameters(io.github.izakyl.folkways.core.facility.api.control.Value
                .loadAll(parameters(kept.getCompound(TAG_COLONY), key))));
        }
        loaded.forEach((scope, held) -> front.settings.put(scope, ColonySchemas.conform(scope, held)));
        return front;
    }

    // A malformed entry rejects the whole keep rather than quietly becoming defaults.
    private static CompoundTag parameters(CompoundTag scopes, String key) {
        if (!(scopes.get(key) instanceof CompoundTag held)) {
            throw new IllegalArgumentException("malformed facility parameters for " + key);
        }
        return held;
    }
}
