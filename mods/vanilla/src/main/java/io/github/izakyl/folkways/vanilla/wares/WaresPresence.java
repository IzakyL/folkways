package io.github.izakyl.folkways.vanilla.wares;

import io.github.izakyl.folkways.vanilla.ApproachCache;
import io.github.izakyl.folkways.core.facility.api.Contribution;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.inventory.api.StoreWorkstations;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.KitProviders;

import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.colony.api.Sweep;
import io.github.izakyl.folkways.core.facility.api.Facilities;
import io.github.izakyl.folkways.core.inventory.api.port.StoreAccess;
import io.github.izakyl.folkways.core.item.api.BlockNames;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.store.api.ColonyStores;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.front.api.GhostSource;
import io.github.izakyl.folkways.core.front.api.Fronts;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

final class WaresPresence implements GhostSource, HoldingKind {

    private final Colony colony;
    private final ApproachCache approaches = new ApproachCache();
    private final ApproachCache storage = new ApproachCache();
    private final Map<WorldPos, Block> stationBlocks = new LinkedHashMap<>();

    private final Sweep sweep;

    private final CraftRecipes tenure;

    private final Map<WorldPos, StationHost> stations = new LinkedHashMap<>();

    private record StoreStation(WorldPos at, StoreWorkstations.Capability capability, Block block) {
    }

    private final Map<StoreStation, PackCraftHost> storeStations = new LinkedHashMap<>();

    private final Bookings spokenFor = new Bookings();

    private volatile Map<Block, Set<WorldPos>> cookers = Map.of();

    private final Function<Block, Set<WorldPos>> kin = block -> cookers.getOrDefault(block, Set.of());

    private final Upkeep upkeep;

    WaresPresence(Colony colony, CraftRecipes tenure) {
        this.colony = colony;
        this.sweep = new Sweep(colony, WaresContent.ID, 40);
        this.upkeep = new Upkeep(spokenFor, sweep::nudge);
        this.tenure = tenure;
    }

    public void tick(MinecraftServer server) {
        sweep.tick(server, this::refresh, this::goals);
    }

    void refresh(MinecraftServer server) {
        RecipeIndex recipes = tenure.recipes();
        Optional<ItemSpec> fuel = fuel();
        Set<WorldPos> candidates = new LinkedHashSet<>();
        Set<WorldPos> stores = new LinkedHashSet<>();
        List<WorldPos> standing = new ArrayList<>();
        Set<StoreStation> provided = new LinkedHashSet<>();
        List<Upkeep.Cold> cold = new ArrayList<>();
        List<Upkeep.Stranded> stranded = new ArrayList<>();
        for (ColonyView view : colony.views(server)) {
            ServerLevel level = view.level();
            List<Workshop> here = new ArrayList<>();
            for (BlockPos pos : view.blocks(WaresContent.STATION)) {
                Optional<StationPrefab> nativeStation = StationPrefab.at(level, pos);
                if (nativeStation.isEmpty()) {
                    continue;
                }
                StationPrefab prefab = nativeStation.get();
                WorldPos at = prefab.site();
                BlockState state = level.getBlockState(pos);
                candidates.add(at);
                Optional<Stances> footings = approaches.get(level, at);
                if (footings.isEmpty()) {
                    stations.remove(at);
                    continue;
                }
                StationHost host = stations.get(at);
                if (host == null || stationBlocks.get(at) != prefab.block() || !host.stances().equals(footings.get())) {
                    stationBlocks.put(at, prefab.block());
                    host = prefab.host(footings.get(), spokenFor, kin, sweep::nudge);
                    stations.put(at, host);
                }
                for (Contribution projection : prefab.offering(host, recipes, fuel).projections(level, Map.of())) {
                    if (projection instanceof Contribution.Workshop work) {
                        here.add(colony.claimAt(at).map(claim -> work.workshop().atFacility(claim.id()))
                            .orElse(work.workshop()));
                    }
                }
                standing.add(at);
                upkeep(level, host, at, state, fuel, cold, stranded);
            }
            for (BlockPos pos : view.blocks(ColonyStores.ID)) {
                if (StoreAccess.unavailable(level, pos)) {
                    continue;
                }
                Set<StoreWorkstations.Capability> capabilities = StoreWorkstations.at(level, pos);
                if (capabilities.isEmpty() || DefinedFacilities.covers(level, WorldPos.of(level, pos))) {
                    continue;
                }
                WorldPos at = WorldPos.of(level, pos);
                stores.add(at);
                Optional<Stances> footings = storage.get(level, at).flatMap(cells ->
                    Stances.of(cells.cells().stream().filter(at::sameRealm).toList()));
                if (footings.isEmpty()) {
                    continue;
                }
                var container = Facilities.container(level, at).filter(store -> !store.network());
                if (container.isEmpty()) {
                    continue;
                }
                List<Workshop> offers = new ArrayList<>();
                Block block = level.getBlockState(pos).getBlock();
                for (StoreWorkstations.Capability capability : capabilities) {
                    // A separately enrolled vanilla station already offers this same capability.
                    if (stations.containsKey(at) && block == capability.station()) {
                        continue;
                    }
                    StoreStation key = new StoreStation(at, capability, block);
                    PackCraftHost host = storeStations.get(key);
                    if (host == null || !host.stances().equals(footings.get())) {
                        host = new PackCraftHost(at, block, capability, footings.get(), world ->
                            !StoreAccess.unavailable(world, at.block(world))
                                && colony.claims(ColonyStores.ID).stream()
                                .anyMatch(claim -> claim.what().singleCell().filter(at::equals).isPresent())
                                && StoreWorkstations.at(world, at.block(world)).contains(capability));
                        storeStations.put(key, host);
                    }
                    offers.add(host.frozen(recipes, level, fuel));
                    provided.add(key);
                }
                for (Contribution projection : container.get().withWorkshops(offers).projections(level, Map.of())) {
                    if (projection instanceof Contribution.Workshop work) {
                        here.add(colony.claimAt(at).map(claim -> work.workshop().atFacility(claim.id()))
                            .orElse(work.workshop()));
                    }
                }
            }
            for (var resident : view.residents()) {
                var body = Optional.ofNullable(level.getEntity(resident.id()))
                    .flatMap(Bodies::of);
                if (body.isEmpty() || !body.get().mob().isAlive()) {
                    continue;
                }
                var capabilities = KitProviders.capabilities(body.get());
                for (var capability : capabilities.workstations()) {
                    PackCraftHost host = new PackCraftHost(body.get().id(),
                        io.github.izakyl.folkways.core.world.api.WorldSpaces.at(body.get().mob()), capability,
                        world -> Optional.ofNullable(world.getEntity(resident.id()))
                            .flatMap(Bodies::of)
                            .filter(held -> held.colonyId().filter(colony.id()::equals).isPresent()
                                && held.mob().isAlive()
                                && KitProviders.capabilities(held)
                                    .workstations().contains(capability)).isPresent());
                    here.add(host.frozen(recipes, level, fuel));
                }
            }
            colony.publish(WaresContent.ID, level.dimension(), here);
        }
        approaches.retain(candidates);
        storage.retain(stores);
        stationBlocks.keySet().retainAll(standing);
        stations.keySet().retainAll(standing);
        storeStations.keySet().retainAll(provided);
        Map<Block, Set<WorldPos>> byBlock = new LinkedHashMap<>();
        stations.forEach((at, host) -> {
            if (host instanceof CookHost cook) {
                byBlock.computeIfAbsent(cook.block(), key -> new LinkedHashSet<>()).add(at);
            }
        });
        byBlock.replaceAll((block, ats) -> Set.copyOf(ats));
        cookers = Map.copyOf(byBlock);
        upkeep.found(cold, stranded);
    }

    public List<Grown> goals(ColonyView view) {
        return upkeep.goals(view.level()).stream().map(goal -> colony
            .claimAt(goal.nodes().getFirst().spec().site().where()).map(claim -> goal.atFacility(claim.id()))
            .orElse(goal)).toList();
    }

    private static void upkeep(ServerLevel level, StationHost host, WorldPos at, BlockState state,
                               Optional<ItemSpec> fuel, List<Upkeep.Cold> cold,
                               List<Upkeep.Stranded> stranded) {
        Block block = state.getBlock();
        if (!Stations.COOKERS.containsKey(block)) {
            return;
        }
        if (fuel.isPresent() && Machines.coldWithCharge(level, at.block(level), state)) {
            cold.add(new Upkeep.Cold(at, block, host.stances(), fuel.get()));
        }
        Machines.finished(level, at.block(level)).ifPresent(machine -> stranded.add(new Upkeep.Stranded(at, block,
            host.stances(), machine.getItem(Machines.RESULT_SLOT).copy())));
    }

    public void closed(Closing why) {
        approaches.close();
        storage.close();
        stationBlocks.clear();
        if (why == Closing.SHUTDOWN) {
            return;
        }
        stations.clear();
        storeStations.clear();
        spokenFor.clear();
        upkeep.clear();
    }

    // A cooker looked at tells its load and fuel turning and how far through it is.
    @Override
    public List<Line> lines(Held held, ColonyView view) {
        return statusLines(held.site().block(view.level()), view);
    }

    private List<Line> statusLines(BlockPos at, ColonyView view) {
        ServerLevel level = view.level();
        if (stations.containsKey(WorldPos.of(level, at))) {
            List<Line> lines = new ArrayList<>();
            Sentence told = Hearths.told(level, at, fuel());
            if (!told.isEmpty()) {
                lines.add(Line.told(told));
            }
            Hearths.progress(level, at).ifPresent(lines::add);
            return List.copyOf(lines);
        }
        return List.of();
    }

    // Over every cooker, a card naming it with what its own look card tells.
    @Override
    public List<Placard> placards(ColonyView view) {
        ServerLevel level = view.level();
        List<Placard> placards = new ArrayList<>();
        for (Map.Entry<WorldPos, StationHost> station : stations.entrySet()) {
            WorldPos cell = station.getKey();
            if (!(station.getValue() instanceof CookHost) || !cell.in(level) || !level.isLoaded(cell.block(level))) {
                continue;
            }
            BlockPos at = cell.block(level);
            placards.add(placard(level, at, statusLines(at, view)));
        }
        return List.copyOf(placards);
    }

    private static Placard placard(ServerLevel level, BlockPos at, List<Line> told) {
        List<Line> lines = new ArrayList<>();
        lines.add(Line.text(BlockNames.at(level, at)));
        lines.addAll(told);
        UUID id = UUID.nameUUIDFromBytes(("folkways_vanilla:wares/" + level.dimension().location() + "/" + at.asLong())
            .getBytes(StandardCharsets.UTF_8));
        return new Placard(id, new Placard.Outline.Box(at, at), lines);
    }

    private Optional<ItemSpec> fuel() {
        return Fronts.of(colony).settings(WaresContent.ID).items(WaresContent.FUEL.key());
    }
}
