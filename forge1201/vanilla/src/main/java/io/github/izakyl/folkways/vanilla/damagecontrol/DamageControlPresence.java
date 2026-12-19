package io.github.izakyl.folkways.vanilla.damagecontrol;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.build.api.BuildingCompletion.Result;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.Sweep;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.FrontView;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.front.api.ZoneView;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyStalls;
import io.github.izakyl.folkways.core.front.engine.colony.ColonyFront;
import io.github.izakyl.folkways.core.front.engine.colony.ColonySettings;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.Placement;
import io.github.izakyl.folkways.core.work.api.SchematicPrinter;
import io.github.izakyl.folkways.core.work.api.Stall;
import io.github.izakyl.folkways.core.work.api.ToolNeed;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.StructureSnapshots;
import io.github.izakyl.folkways.core.world.api.ChangeCauses;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.vanilla.FolkwaysVanillaConfig;
import io.github.izakyl.folkways.core.build.MaintenanceOrders;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.server.ServerLifecycleHooks;

final class DamageControlPresence implements HoldingKind, ColonyPanel, Claim.Watch {
    static final String RECORD = "record";
    private record Repair(UUID zone, long revision, Node node) {
    }

    private final Colony colony;
    private final Sweep sweep;
    private final Map<ResourceKey<Level>, FireSurvey> surveys = new LinkedHashMap<>();
    private final Incidents incidents = new Incidents();
    private final Map<UUID, StructureSnapshots.Snapshot> baselines = new LinkedHashMap<>();
    private final Map<UUID, Long> revisions = new LinkedHashMap<>();
    private final Map<UUID, ZoneView> zones = new LinkedHashMap<>();
    private record ZoneIndex(long tick, Map<Long, List<ZoneView>> chunks) {
    }

    private record ChangeWatch(Set<BlockPos> cells,
            Runnable handle) { }
    private final Map<UUID, ChangeWatch> watchers = new LinkedHashMap<>();
    private final Map<ServerLevel, ZoneIndex> changeZones = new LinkedHashMap<>();
    private final Map<UUID, Map<WorldPos, BlockState>> missing = new LinkedHashMap<>();
    private final Map<WorldPos, Repair> repairs = new LinkedHashMap<>();
    private final Map<UUID, Iterator<BlockPos>> repairCursors = new LinkedHashMap<>();
    private final Map<ResourceKey<Level>, List<WorldPos>> knownFires = new LinkedHashMap<>();
    private final Map<ResourceKey<Level>, Integer> fireTurns = new LinkedHashMap<>();
    private Set<WorldPos> fires = Set.of();
    private final Map<UUID, Long> waiting = new LinkedHashMap<>();
    private final Map<UUID, ExtinguishNode> responding = new LinkedHashMap<>();
    private final Map<UUID, Long> retryAfter = new LinkedHashMap<>();
    private final Map<UUID, Map<WorldPos, Long>> unreachable = new LinkedHashMap<>();
    private long responseTick = Long.MIN_VALUE;
    private int responsesLeft;
    private int surveyTurn;
    private final Map<WorldPos, DamageControlRefusal> refusals = new LinkedHashMap<>();
    private boolean closed;
    private Runnable stopListening = () -> { };
    private boolean baselineDirty;

    static Result built(Colony colony, ServerLevel level, BlockPos anchor, Vec3i size) {
        if ((long) size.getX() * size.getY() * size.getZ() > FolkwaysVanillaConfig.maxDamageControlCells()) {
            return Result.TOO_LARGE;
        }
        BlockPos end = anchor.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        for (int x = anchor.getX() >> 4; x <= end.getX() >> 4; x++) {
            for (int z = anchor.getZ() >> 4; z <= end.getZ() >> 4; z++) {
                if (!level.hasChunk(x, z)) {
                    return Result.UNLOADED;
                }
            }
        }
        Set<BlockPos> cells = new LinkedHashSet<>();
        BlockPos.betweenClosed(anchor, end).forEach(pos -> cells.add(pos.immutable()));
        return colony.service(DamageControlContent.ID, DamageControlPresence.class).flatMap(presence -> {
            var settings = ColonySettings.empty().with("repair", new ColonySettings.Value.Flag(true));
            return ColonyFront.of(colony).addZone(level, DamageControlContent.ID, cells, settings).map(zone -> {
                var snapshot = MaintenanceBaseline.capture(level, zone, WorldPos.of(level, anchor), colony, true);
                presence.baselines.put(zone.id(), snapshot);
                presence.watchZone(level, zone);
                presence.revisions.put(zone.id(), 1L);
                presence.changeZones.clear();
                presence.remember();
                presence.sweep.nudge();
                return Result.CREATED;
            });
        }).orElse(Result.UNAVAILABLE);
    }

    DamageControlPresence(Colony colony) {
        this(colony, true);
    }

    DamageControlPresence(Colony colony, boolean listening) {
        this.colony = colony;
        if (listening) {
            listen();
        }
        sweep = new Sweep(colony, DamageControlContent.ID, 100);
        Reader saved = Reader.of(colony.kept(DamageControlContent.ID));
        if (saved.keys().isEmpty()) {
            return;
        }
        for (Reader entry : saved.requiredChildren("baselines")) {
            entry.uuid("zone").ifPresent(id -> entry.blob("snapshot").flatMap(StructureSnapshots::load)
                .ifPresent(snapshot -> {
                    baselines.put(id, snapshot);
                    revisions.put(id, entry.longValue("revision").orElseThrow());
                }));
        }
    }

    void listen() {
        var listener = new WeakReference<>(this);
        stopListening = ChangeCauses.listen((level, pos, cause) -> {
            DamageControlPresence presence = listener.get();
            if (presence != null) {
                presence.changed(level, pos, cause);
            }
        });
    }

    @Override
    public void held(Claim claim) {
        changeZones.clear();
        if (!baselines.containsKey(claim.id())) return;
        ColonyFront.of(colony).zone(claim.id()).ifPresent(zone -> {
            if (!zone.cells().isEmpty() && zone.cells().size() <= FolkwaysVanillaConfig.maxDamageControlCells()) {
                var server = ServerLifecycleHooks.getCurrentServer();
                zone.at(zone.cells().iterator().next()).level(server).ifPresent(level -> watchZone(level, zone));
            }
        });
    }

    @Override
    public void validityChanged(Claim claim) {
        unwatch(claim.id());
        held(claim);
    }

    @Override
    public void released(Claim claim, ClaimRelease why) {
        unwatch(claim.id());
    }

    private void unwatch(UUID id) {
        changeZones.clear();
        ChangeWatch watch = watchers.remove(id);
        if (watch != null) watch.handle().run();
    }

    void tick(MinecraftServer server) {
        List<ColonyView> views = new ArrayList<>();
        server.getAllLevels().forEach(level -> views.add(colony.view(level)));
        survey(views, FolkwaysVanillaConfig.damageControlScanBudget());
        // Area deletion and setting changes need not write a block; revisit only the suspended claims.
        colony.claimProtectionChanged();
        missing.keySet().retainAll(zones.keySet());
        refusals.keySet().retainAll(fires());
        for (ExtinguishNode node : List.copyOf(responding.values())) {
            node.target().level(server).ifPresent(level -> {
                if (!node.continues(level)) {
                    if (level.isLoaded(node.target().block(level))
                        && !FireSurvey.fire(level.getBlockState(node.target().block(level)))) {
                        node.resolved(level);
                    } else {
                        node.cancel();
                    }
                }
            });
        }
        for (ColonyView view : views) {
            for (Resident resident : view.residents()) {
                Bodies.of(view.level().getEntity(resident.id())).ifPresent(body ->
                    plan(new Responder(body), view));
            }
        }
        if (baselineDirty) {
            remember();
        }
        sweep.tick(server, this::refresh, this::goals);
    }

    boolean restores(WorldPos cell, ResourceLocation block) {
        if (closed || baselines.isEmpty()) {
            return false;
        }
        for (var claim : colony.claims(DamageControlContent.ID)) {
            if (!(claim.what() instanceof Claimed.Area area)
                || area.covered().size() > FolkwaysVanillaConfig.maxDamageControlCells()
                || !area.covered().contains(cell)
                || ColonyFront.of(colony).drawn(claim.id()).filter(settings -> settings.flag("repair")).isEmpty()) {
                continue;
            }
            var baseline = baselines.get(claim.id());
            if (baseline != null && baseline.origin().sameRealm(cell)) {
                BlockState wanted = baseline.cells().get(cell.cell().subtract(baseline.origin().cell()));
                if (wanted != null && BuiltInRegistries.BLOCK.getKey(wanted.getBlock()).equals(block)) {
                    return true;
                }
            }
        }
        return false;
    }

    void survey(List<ColonyView> views, int allowance) {
        zones.clear();
        FrontView front = Fronts.of(colony);
        Map<ResourceKey<Level>, List<? extends ZoneView>> byDimension = new LinkedHashMap<>();
        List<ColonyView> covered = new ArrayList<>();
        for (ColonyView view : views) {
            List<? extends ZoneView> here = front.zonesIn(view.level()).stream()
                .filter(zone -> zone.delegation().equals(DamageControlContent.ID)
                    && !zone.cells().isEmpty()
                    && zone.cells().size() <= FolkwaysVanillaConfig.maxDamageControlCells())
                .toList();
            here.forEach(zone -> {
                zones.put(zone.id(), zone);
                if (baselines.containsKey(zone.id())) {
                    watchZone(view.level(), zone);
                }
            });
            if (!here.isEmpty()) {
                covered.add(view);
                byDimension.put(view.dimension(), here);
            }
        }
        watchers.entrySet().removeIf(entry -> {
            if (!zones.containsKey(entry.getKey()) || !baselines.containsKey(entry.getKey())) {
                entry.getValue().handle().run();
                return true;
            }
            return false;
        });
        surveys.entrySet().removeIf(entry -> {
            if (byDimension.containsKey(entry.getKey())) {
                return false;
            }
            entry.getValue().close();
            return true;
        });
        int left = allowance;
        int first = covered.isEmpty() ? 0 : Math.floorMod(surveyTurn++, covered.size());
        for (int i = 0; i < covered.size(); i++) {
            ColonyView view = covered.get((first + i) % covered.size());
            int budget = (left + covered.size() - i - 1) / (covered.size() - i);
            FireSurvey.Inspection periodic = SuppressionMethods.all().stream().anyMatch(SuppressionMethod::periodicInspection)
                ? (zone, pos, state) -> inspectEquipment(view.level(), zone, pos, state) : null;
            left -= surveys.computeIfAbsent(view.dimension(), dimension -> new FireSurvey())
                .scan(view.level(), byDimension.get(view.dimension()), budget,
                    (zone, pos, state) -> inspect(view.level(), zone, pos, state), periodic);
        }
        knownFires.clear();
        Set<WorldPos> found = new LinkedHashSet<>();
        surveys.forEach((dimension, survey) -> {
            knownFires.put(dimension, List.copyOf(survey.fires()));
            found.addAll(survey.fires());
        });
        fires = Set.copyOf(found);
    }

    private void watchZone(ServerLevel level, ZoneView zone) {
        ChangeWatch previous = watchers.get(zone.id());
        if (previous == null || !previous.cells().equals(zone.cells())) {
            if (previous != null) {
                previous.handle().run();
            }
            watchers.put(zone.id(), new ChangeWatch(Set.copyOf(zone.cells()),
                ChangeCauses.interest(level, zone.cells())));
        }
    }

    private void inspect(ServerLevel level, ZoneView zone, BlockPos pos, BlockState standing) {
        inspectEquipment(level, zone, pos, standing);
        observe(level, zone, pos, standing, ChangeCauses.cause(level, pos));
    }

    private void inspectEquipment(ServerLevel level, ZoneView zone, BlockPos pos, BlockState standing) {
        SuppressionMethods.all().forEach(method -> method.inspect(colony, zone, level, pos, standing));
    }

    private void changed(ServerLevel level, BlockPos pos, ChangeCauses.Cause cause) {
        if (closed || baselines.isEmpty() || colony.service(DamageControlContent.ID, DamageControlPresence.class)
            .filter(presence -> presence == this).isEmpty()) {
            return;
        }
        for (ZoneView zone : changedZones(level, pos)) {
            if (baselines.containsKey(zone.id()) && zone.cells().contains(pos)) {
                observe(level, zone, pos, level.getBlockState(pos), cause);
            }
        }
    }

    List<ZoneView> changedZones(ServerLevel level, BlockPos pos) {
        ZoneIndex index = changeZones.get(level);
        if (index == null || index.tick() != level.getGameTime()) {
            Map<Long, List<ZoneView>> chunks = new LinkedHashMap<>();
            for (ZoneView zone : Fronts.of(colony).zonesIn(level)) {
                if (!baselines.containsKey(zone.id())) {
                    continue;
                }
                Set<Long> occupied = new LinkedHashSet<>();
                for (BlockPos cell : zone.cells()) {
                    occupied.add(ChunkPos.asLong(cell.getX() >> 4, cell.getZ() >> 4));
                }
                for (long chunk : occupied) {
                    chunks.computeIfAbsent(chunk, ignored -> new ArrayList<>()).add(zone);
                }
            }
            index = new ZoneIndex(level.getGameTime(), chunks);
            changeZones.put(level, index);
        }
        return index.chunks().getOrDefault(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4), List.of());
    }

    private void observe(ServerLevel level, ZoneView zone, BlockPos pos, BlockState standing,
            ChangeCauses.Cause cause) {
        StructureSnapshots.Snapshot baseline = baselines.get(zone.id());
        if (baseline == null || !baseline.origin().in(level)) {
            return;
        }
        WorldPos at = zone.at(pos);
        BlockPos offset = pos.subtract(baseline.origin().block(level));
        BlockState wanted = baseline.cells().get(offset);
        Map<WorldPos, BlockState> absent = missing.computeIfAbsent(zone.id(), id -> new LinkedHashMap<>());
        if (wanted == standing || cause != ChangeCauses.Cause.PLAYER && wanted != null
            && standing.is(wanted.getBlock())) {
            absent.remove(at);
            return;
        }
        boolean sanctioned = cause == ChangeCauses.Cause.RESIDENT || cause == ChangeCauses.Cause.GROWTH
            || cause == ChangeCauses.Cause.UNKNOWN && MaintenanceOrders.buildingAt(colony, level, at);
        if (!sanctioned && cause != ChangeCauses.Cause.PLAYER) {
            if (wanted != null) {
                absent.put(at, wanted);
            }
            return;
        }
        absent.remove(at);
        BlockState accepted = MaintenanceBaseline.accepts(standing, colony, zone, pos)
            || standing.isAir() && wanted != null && (sanctioned || wanted.isAir()) ? standing : null;
        if (wanted != accepted) {
            Map<BlockPos, BlockState> cells = new LinkedHashMap<>(baseline.cells());
            if (accepted == null) {
                cells.remove(offset);
            } else {
                cells.put(offset, accepted);
            }
            baselines.put(zone.id(), new StructureSnapshots.Snapshot(baseline.origin(), cells, baseline.unsupported()));
            repairCursors.remove(zone.id());
            baselineDirty = true;
        }
    }

    void refresh(MinecraftServer server) {
        if (baselines.keySet().removeIf(id -> colony.claim(id).isEmpty())) {
            revisions.keySet().retainAll(baselines.keySet());
            changeZones.clear();
            remember();
        }
        repairCursors.keySet().retainAll(baselines.keySet());
        repairs.entrySet().removeIf(entry -> {
            Repair repair = entry.getValue();
            return !active(repair.zone(), "repair")
                || revisions.getOrDefault(repair.zone(), 0L) != repair.revision()
                || !missing.getOrDefault(repair.zone(), Map.of()).containsKey(entry.getKey());
        });
        for (ZoneView zone : zones.values()) {
            Optional<ServerLevel> world = zone.at(zone.cells().iterator().next()).level(server);
            if (world.isEmpty()) {
                continue;
            }
            ServerLevel level = world.get();
            if (!zone.settings().flag("repair") || !fires().isEmpty()) {
                continue;
            }
            Map<WorldPos, BlockState> absent = missing.getOrDefault(zone.id(), Map.of());
            Map<WorldPos, BlockState> targets = new LinkedHashMap<>();
            StructureSnapshots.Snapshot baseline = baselines.get(zone.id());
            if (baseline == null) {
                continue;
            }
            Map<BlockPos, BlockState> recorded = baseline.in(level);
            Iterator<BlockPos> cursor = repairCursors.computeIfAbsent(zone.id(), id -> baseline.cells().keySet()
                .iterator());
            for (int checked = 0; checked < Math.min(128, baseline.cells().size()); checked++) {
                if (!cursor.hasNext()) {
                    cursor = baseline.cells().keySet().iterator();
                    repairCursors.put(zone.id(), cursor);
                }
                BlockPos pos = cursor.next().offset(baseline.origin().block(level));
                if (!absent.containsKey(zone.at(pos))) {
                    continue;
                }
                if (recorded.get(pos).isAir()) {
                    targets.put(zone.at(pos), recorded.get(pos));
                    continue;
                }
                SchematicPrinter.adapter()
                    .launch(cell -> recorded.getOrDefault(cell, Blocks.AIR.defaultBlockState()), pos)
                    .filter(launch -> launch.produces().stream()
                        .allMatch(cell -> absent.containsKey(zone.at(cell))))
                    .ifPresent(launch -> launch.produces()
                        .forEach(cell -> targets.put(zone.at(cell), recorded.get(cell))));
            }
            long revision = revisions.getOrDefault(zone.id(), 0L);
            for (Node node : MaintenanceOrders.missing(level, targets, DamageControlContent.ID,
                DamageControlContent.trade(), DamageControlContent.REPAIRING,
                () -> active(zone.id(), "repair") && revisions.getOrDefault(zone.id(), 0L) == revision
                && fires().isEmpty(), at -> absent.containsKey(at) && ChangeCauses.cause(level, at.block(level))
                    != ChangeCauses.Cause.PLAYER && !MaintenanceOrders.buildingAt(colony, level, at),
                DamageControlRefusal.CONFLICT,
                (done, how) -> {
                    repairs.values().removeIf(old -> old.node().id().equals(done.id()));
                    sweep.nudge();
                }, zone.id())) {
                WorldPos at = ((WorkSite.AtBlock) node.spec().site()).pos();
                repairs.putIfAbsent(at, new Repair(zone.id(), revision, node));
            }
        }
    }

    private boolean active(UUID zone, String setting) {
        return !closed && zones.containsKey(zone) && zones.get(zone).settings().flag(setting);
    }

    List<Grown> goals(ColonyView view) {
        List<Grown> goals = new ArrayList<>();
        responding.values().stream().filter(node -> node.target().in(view.level()))
            .forEach(node -> goals.add(Grown.of(node)));
        repairs.forEach((at, repair) -> {
            if (at.in(view.level())) {
                goals.add(Grown.of(repair.node()).atFacility(repair.zone()));
            }
        });
        return goals;
    }

    Optional<ExtinguishNode> plan(Worker who, ColonyView view) {
        if (closed || !who.body().isAlive() || who.body().isRemoved()
            || Bodies.of(who.body()).flatMap(body -> body.licences().of(DamageControlContent.trade())).isEmpty()) {
            return Optional.empty();
        }
        ServerLevel level = view.level();
        long now = level.getServer().overworld().getGameTime();
        UUID worker = who.resident().id();
        var permissions = Operators.read(colony).permissions(worker);
        ExtinguishNode retained = responding.get(worker);
        if (retained != null) {
            if (retained.continues(level) && retained.spec().facility().filter(permissions::allows).isPresent()) {
                return Optional.of(retained);
            }
            if (retained.target().in(level) && level.isLoaded(retained.target().block(level))
                && !FireSurvey.fire(level.getBlockState(retained.target().block(level)))) {
                retained.resolved(level);
            } else {
                retained.ended(level, Ending.DROPPED);
            }
            responding.remove(worker, retained);
            return Optional.empty();
        }
        if (retryAfter.getOrDefault(worker, Long.MIN_VALUE) > now || fires.isEmpty()
            || !incidents.available(worker, FolkwaysVanillaConfig.damageControlConcurrency())) {
            return Optional.empty();
        }
        if (responseTick != now) {
            responseTick = now;
            responsesLeft = FolkwaysVanillaConfig.damageControlConcurrency();
            waiting.values().removeIf(seen -> seen < now - 1);
            retryAfter.values().removeIf(until -> until <= now);
            unreachable.values().forEach(positions -> positions.values().removeIf(until -> until <= now));
            unreachable.values().removeIf(Map::isEmpty);
        }
        waiting.put(worker, now);
        if (responsesLeft == 0 || !waiting.keySet().iterator().next().equals(worker)) {
            return Optional.empty();
        }
        waiting.remove(worker);
        responsesLeft--;
        retryAfter.put(worker, now + 20);
        Map<WorldPos, Long> blocked = unreachable.computeIfAbsent(worker, id -> new LinkedHashMap<>());
        List<WorldPos> known = knownFires.getOrDefault(view.dimension(), List.of());
        if (known.isEmpty()) {
            return Optional.empty();
        }
        // Selection reads only the shared survey. Bound both addresses considered and expensive footing searches.
        int first = fireTurns.getOrDefault(view.dimension(), 0);
        List<WorldPos> candidates = new ArrayList<>();
        int count = Math.min(128, known.size());
        for (int i = 0; i < count; i++) {
            WorldPos at = known.get(Math.floorMod(first + i, known.size()));
            if (incidents.free(at, worker) && !blocked.containsKey(at)) {
                candidates.add(at);
            }
        }
        fireTurns.put(view.dimension(), Math.floorMod(first + count, known.size()));
        candidates.sort(Comparator.comparingDouble(at -> who.body().distanceToSqr(Vec3.atCenterOf(at.block(level)))));
        boolean firstTarget = true;
        for (WorldPos target : candidates) {
            if (!firstTarget) {
                if (responsesLeft == 0) {
                    break;
                }
                responsesLeft--;
            }
            firstTarget = false;
            var facility = zones.values().stream().filter(zone -> zone.settings().flag("extinguish")
                && zone.cells().contains(target.block(level)) && zone.at(target.block(level)).equals(target))
                .map(ZoneView::id).filter(permissions::allows).findFirst();
            if (facility.isEmpty()) {
                continue;
            }
            Optional<SuppressionMethod.Plan> selected = Optional.empty();
            for (SuppressionMethod method : SuppressionMethods.all()) {
                selected = method.plan(level, who, target);
                if (selected.isPresent()) {
                    break;
                }
            }
            if (selected.isEmpty()) {
                refusals.put(target, DamageControlRefusal.NO_REACH);
                blocked.put(target, now + 20);
                continue;
            }
            refusals.remove(target);
            ExtinguishNode node = new ExtinguishNode(target, worker, facility.get(), selected.get(), incidents,
                () -> protectedFire(target, level) && who.body().level() == level
                    && who.body().isAlive() && !who.body().isRemoved()
                    && Bodies.of(who.body()).flatMap(body -> body.colonyId()).filter(colony.id()::equals).isPresent()
                    && Bodies.of(who.body()).flatMap(body -> body.licences()
                        .of(DamageControlContent.trade())).isPresent(),
                ended -> {
                    if (responding.remove(worker, ended)) {
                        retryAfter.put(worker, level.getServer().overworld().getGameTime() + 20);
                        ended.failure().filter(DamageControlRefusal.class::isInstance)
                            .map(DamageControlRefusal.class::cast).ifPresent(why -> refusals.put(target, why));
                        if (ended.failure().filter(DamageControlRefusal.NO_REACH::equals).isPresent()) {
                            blocked.put(target, level.getServer().overworld().getGameTime() + 20);
                        }
                        sweep.nudge();
                    }
                }, this::reconcile);
            responding.put(worker, node);
            sweep.nudge();
            return Optional.of(node);
        }
        return Optional.empty();
    }

    private void reconcile(ServerLevel level) {
        FireSurvey survey = surveys.get(level.dimension());
        // Only known incidents are revisited after a paid area pulse; discovery still uses the bounded survey.
        if (survey != null) {
            survey.reconcile(level);
        }
        knownFires.clear();
        Set<WorldPos> found = new LinkedHashSet<>();
        surveys.forEach((dimension, known) -> {
            knownFires.put(dimension, List.copyOf(known.fires()));
            found.addAll(known.fires());
        });
        fires = Set.copyOf(found);
        for (ExtinguishNode node : List.copyOf(responding.values())) {
            if (node.target().in(level) && level.isLoaded(node.target().block(level))
                && !FireSurvey.fire(level.getBlockState(node.target().block(level)))) {
                node.resolved(level);
            }
        }
        sweep.nudge();
    }

    private boolean protectedFire(WorldPos at, ServerLevel level) {
        return !closed && at.in(level) && zones.values().stream().anyMatch(zone -> zone.settings().flag("extinguish")
            && zone.cells().contains(at.block(level)) && zone.at(at.block(level)).equals(at));
    }

    private Set<WorldPos> fires() {
        return fires;
    }

    void closed(Closing why) {
        closed = true;
        stopListening.run();
        watchers.values().forEach(watch -> watch.handle().run());
        watchers.clear();
        surveys.values().forEach(FireSurvey::close);
        surveys.clear();
        if (why == Closing.INACTIVE) {
            baselines.clear();
            revisions.clear();
            remember();
            colony.claimProtectionChanged();
        } else if (why != Closing.RAZED && baselineDirty) {
            remember();
        }
        List.copyOf(responding.values()).forEach(ExtinguishNode::cancel);
        incidents.clear();
        responding.clear();
        repairs.clear();
    }

    private record Responder(Body person) implements Worker {
        public Resident resident() {
            return person.resident();
        }

        public Mob body() {
            return person.mob();
        }

        public Container pack() {
            return person.pack();
        }

        public List<Store> within() {
            return List.of();
        }

        public ItemStack held(ToolNeed need) {
            return ItemStack.EMPTY;
        }

        public void spill(ItemStack stack) {
            throw new UnsupportedOperationException("planning cannot spill items");
        }

        public Effects effects() {
            return person.effects();
        }

        public List<Node> route() {
            return List.of();
        }

        public Placement placement() {
            return Placement.NOWHERE;
        }
    }

    private void remember() {
        baselineDirty = false;
        colony.keep(DamageControlContent.ID, Writer.of()
            .children("baselines", baselines.keySet(), id -> Writer.of().uuid("zone", id)
                .longValue("revision", revisions.getOrDefault(id, 1L))
                .blob("snapshot", baselines.get(id).save())
                .tag())
            .tag());
    }

    Attempt record(UUID id, ColonyView view) {
        Optional<? extends ZoneView> found = Fronts.of(colony).zonesIn(view.level()).stream()
            .filter(zone -> zone.id().equals(id) && zone.delegation().equals(DamageControlContent.ID))
            .findFirst();
        if (found.isEmpty() || found.get().cells().isEmpty()
            || found.get().cells().size() > FolkwaysVanillaConfig.maxDamageControlCells()) {
            return Attempt.refused(DamageControlRefusal.UNSUPPORTED);
        }
        ZoneView zone = found.get();
        if (zone.cells().stream().anyMatch(pos -> !view.level().isLoaded(pos))) {
            return Attempt.refused(DamageControlRefusal.NOT_LOADED);
        }
        WorldPos origin = zone.at(zone.cells().iterator().next());
        if (zone.cells().stream().anyMatch(pos -> !zone.at(pos).sameRealm(origin))) {
            return Attempt.refused(DamageControlRefusal.UNSUPPORTED);
        }
        try {
            baselines.put(id, MaintenanceBaseline.record(view.level(), zone, colony));
            watchZone(view.level(), zone);
        } catch (IllegalArgumentException unsupported) {
            return Attempt.refused(DamageControlRefusal.UNSUPPORTED);
        }
        changeZones.clear();
        revisions.merge(id, 1L, Long::sum);
        repairCursors.remove(id);
        missing.remove(id);
        repairs.clear();
        remember();
        colony.claimProtectionChanged();
        sweep.nudge();
        return Attempt.went();
    }

    static void enrollPanel(Registering event) {
        event.panel(DamageControlContent.ID, colony -> colony.service(DamageControlContent.ID,
            DamageControlPresence.class).map(ColonyPanel.class::cast));
    }

    @Override
    public List<Card.Row> rows(Page page, ColonyView view) {
        if (page != Page.OVERVIEW) {
            return List.of();
        }
        List<Card.Row> rows = new ArrayList<>();
        for (WorldPos fire : knownFires.getOrDefault(view.dimension(), List.of())) {
            if (!fire.in(view.level())) {
                continue;
            }
            BlockPos at = fire.block(view.level());
            DamageControlRefusal refusal = refusals.get(fire);
            List<Line> details = refusal == null ? List.of()
                : List.of(Line.text(Component.translatable(refusal.translationKey())));
            rows.add(Card.Row.of(new ItemStack(Items.WATER_BUCKET),
                Line.text(Component.translatable("folkways.page.damage_control.fire", at.toShortString())),
                details).at(at));
        }
        for (Stall stall : colony.stallsIn(view.dimension())) {
            if (stall.doing().equals(DamageControlContent.REPAIRING)
                || stall.doing().equals(DamageControlContent.REFILLING)
                || stall.doing().equals(DamageControlContent.EXTINGUISHING)) {
                rows.add(Card.Row.of(ItemStack.EMPTY,
                    Line.text(ColonyStalls.reason(stall)), List.of()));
            }
        }
        return List.copyOf(rows);
    }

    DamageControlState state(ColonyView view) {
        List<DamageControlState.Area> areas = new ArrayList<>();
        List<DamageControlState.Mark> marks = new ArrayList<>();
        for (var zone : Fronts.of(colony).zonesIn(view.level())) {
            if (!zone.delegation().equals(DamageControlContent.ID) || areas.size() >= DamageControlState.MAX_AREAS) {
                continue;
            }
            BlockPos min = zone.cells().stream().reduce((a, b) -> new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()))).orElseThrow();
            BlockPos max = zone.cells().stream().reduce((a, b) -> new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()))).orElseThrow();
            int flags = 1;
            List<String> keys = List.of("extinguish", "repair", "refill");
            for (int bit = 0; bit < keys.size(); bit++) {
                if (zone.settings().flag(keys.get(bit))) {
                    flags |= 1 << (bit + 1);
                }
            }
            List<Line> lines = new ArrayList<>(zoneStatus(zone));
            lines.add(Line.text(Component.translatable(baselines.containsKey(zone.id())
                ? "folkways.damage_control.baseline.recorded" : "folkways.damage_control.baseline.empty")));
            var snapshot = baselines.get(zone.id());
            if (snapshot != null && snapshot.unsupported() > 0) {
                lines.add(Line.text(Component.translatable("folkways.page.damage_control.unsupported",
                    snapshot.unsupported())));
            }
            areas.add(new DamageControlState.Area(zone.id(), min, max, flags, baselines.containsKey(zone.id()), lines));
            for (var assignment : incidents.assigned().entrySet()) {
                if (!assignment.getKey().in(view.level())
                    || !zone.cells().contains(assignment.getKey().block(view.level()))) {
                    continue;
                }
                var entity = view.level().getEntity(assignment.getValue());
                if (entity != null) {
                    mark(marks, zone.id(), entity.blockPosition(), 0x70D6FF,
                        List.of(Line.text(Component.translatable("folkways.damage_control.worker",
                            entity.getDisplayName()))));
                }
            }
            for (Stall stall : colony.stallsIn(view.dimension())) {
                if (showsStall(zone, stall) && stall.where().in(view.level())
                    && zone.cells().contains(stall.where().block(view.level()))) {
                    mark(marks, zone.id(), stall.where().block(view.level()), 0xFF70D0,
                        ColonyStalls.lines(colony, view.level(),
                            cell -> cell.equals(stall.where().block(view.level())), candidate -> showsStall(zone, candidate)));
                }
            }
            for (WorldPos fire : fires) {
                if (fire.in(view.level()) && zone.cells().contains(fire.block(view.level()))) {
                    List<Line> detail = new ArrayList<>();
                    detail.add(Line.text(Component.translatable("folkways.damage_control.fire")));
                    if (refusals.containsKey(fire)) {
                        detail.add(Line.text(Component.translatable(refusals.get(fire).translationKey())));
                    }
                    UUID worker = incidents.assigned().get(fire);
                    var entity = worker == null ? null : view.level().getEntity(worker);
                    if (entity != null) {
                        detail.add(Line.text(Component.translatable("folkways.damage_control.worker",
                            entity.getDisplayName())));
                    }
                    mark(marks, zone.id(), fire.block(view.level()), 0xFF6038, detail);
                }
            }
            for (var cell : missing.getOrDefault(zone.id(), Map.of()).entrySet()) {
                if (cell.getKey().in(view.level())) {
                    mark(marks, zone.id(), cell.getKey().block(view.level()), 0xFFD45C,
                        List.of(Line.text(Component.translatable("folkways.damage_control.missing",
                            Component.translatable(cell.getValue().getBlock().getDescriptionId())))));
                }
            }
        }
        // Repairing and refilling workers also show when they are away fetching materials or water.
        for (var resident : view.residents()) {
            var entity = view.level().getEntity(resident.id());
            if (entity == null) {
                continue;
            }
            Bodies.of(entity).ifPresent(body -> body.doing().filter(doing ->
                damageDoing(doing.what()) || doing.toward().filter(DamageControlPresence::damageDoing).isPresent())
                .ifPresent(doing -> {
                    List<Line> lines = new ArrayList<>();
                    lines.add(Line.text(Component.translatable("folkways.damage_control.worker",
                        entity.getDisplayName())));
                    lines.add(Line.busy(doing));
                    body.balk().ifPresent(balk -> lines.add(Line.blocked(Notice.of(
                        balk.why(), balk.doing().about().map(Notice::named)
                        .orElseGet(() -> Notice.text(""))))));
                    mark(marks, DamageControlCommand.NONE, entity.blockPosition(), 0x70D6FF, lines);
                }));
        }
        return new DamageControlState(colony.id(), view.dimension().location(), List.copyOf(areas), List.copyOf(marks));
    }

    private static boolean damageDoing(ResourceLocation doing) {
        return doing.equals(DamageControlContent.ID) || doing.equals(DamageControlContent.EXTINGUISHING)
            || doing.equals(DamageControlContent.REPAIRING) || doing.equals(DamageControlContent.REFILLING);
    }

    private static void mark(List<DamageControlState.Mark> marks, UUID area, BlockPos at, int color, List<Line> lines) {
        if (marks.size() < DamageControlState.MAX_MARKS) {
            marks.add(new DamageControlState.Mark(area, at, color, lines));
        }
    }

    private long fires(ZoneView zone) {
        return zone.cells().stream().map(zone::at).filter(fires::contains).count();
    }

    @Override
    public List<Card.Element> elements() {
        return List.of(new Card.Element.Button(RECORD, Optional.empty(), Map.of(),
            Optional.of(new Card.Label("folkways.page.damage_control.reset", true))));
    }

    @Override
    public Optional<List<DefinedFacilities.Problem>> act(HoldingKind.Held held, ServerPlayer by, String routine,
            Map<String, io.github.izakyl.folkways.core.facility.api.control.Value> arguments) {
        if (!routine.equals(RECORD)) {
            return Optional.empty();
        }
        Attempt attempt = record(held.id(), colony.view(by.serverLevel()));
        return Optional.of(attempt.refusal()
            .map(why -> List.of(new DefinedFacilities.Problem("routine", why)))
            .orElse(List.of()));
    }

    @Override
    public List<Line> lines(HoldingKind.Held held, ColonyView view) {
        return held.zone().filter(zone -> zone.delegation().equals(DamageControlContent.ID))
            .map(zone -> zoneStatus(zone)).orElse(List.of());
    }

    @Override
    public boolean showsStall(Held held, Stall stall) {
        return held.zone().filter(zone -> showsStall(zone, stall)).isPresent();
    }

    private boolean showsStall(ZoneView zone, Stall stall) {
        if (stall.doing().equals(DamageControlContent.REPAIRING)) {
            return zone.settings().flag("repair")
                && missing.getOrDefault(zone.id(), Map.of()).containsKey(stall.where());
        }
        return damageDoing(stall.doing());
    }

    private List<Line> zoneStatus(ZoneView zone) {
        return List.of(Line.text(Component.translatable("folkways.page.damage_control.status", fires(zone),
            missing.getOrDefault(zone.id(), Map.of()).size(),
            baselines.containsKey(zone.id()) ? baselines.get(zone.id()).cells().size() : 0)));
    }
}
