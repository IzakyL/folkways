package io.github.izakyl.folkways.vanilla.create.dispatch;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.vanilla.ApproachCache;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Attempt;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.facility.api.Post;
import io.github.izakyl.folkways.core.facility.api.Posts;
import io.github.izakyl.folkways.core.colony.api.SupplySources;
import io.github.izakyl.folkways.core.colony.api.Sweep;
import io.github.izakyl.folkways.core.facility.api.control.PostKey;
import io.github.izakyl.folkways.core.facility.api.control.SlotSnapshot;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.api.ColonyPanel;
import io.github.izakyl.folkways.core.front.api.HoldingKind;
import io.github.izakyl.folkways.core.front.api.MemberPointing;
import io.github.izakyl.folkways.core.front.api.ResidentLines;
import io.github.izakyl.folkways.core.inventory.api.InventoryProviders;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.resident.api.Doings;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetwork;
import io.github.izakyl.folkways.core.shell.create.dispatch.PackageNetworks;
import io.github.izakyl.folkways.core.transport.api.TransportPublication;
import io.github.izakyl.folkways.core.transport.api.TransportSnapshot;
import io.github.izakyl.folkways.core.transport.api.TransportTravel;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.world.api.Stances;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.facility.api.ListedFacility;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailContent;
import io.github.izakyl.folkways.vanilla.create.rail.domain.RailPresence;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

public final class DispatchPresence implements ResidentLines, MemberPointing, ColonyPanel, HoldingKind {

    private static final String TAG_NETWORKS = "networks";
    private static final String TAG_MAIL = "mail";
    private static final String TAG_CHAINS = "chains";

    private static final ResourceLocation PORT = PlatformIds.of("folkways_vanilla", "delegation/port");
    private static final ResourceLocation PARCEL =
        PlatformIds.of("create", "cardboard_package_12x12");
    private static final ResourceLocation CHAIN = PlatformIds.of("create", "chain_conveyor");

    private final Colony colony;

    private final Sweep sweep;

    private final Networks networks = new Networks();
    private final ChainNets chains = new ChainNets();
    private final Map<UUID, CollectNode> collecting = new ConcurrentHashMap<>();
    // One posting for every post offered, so an unchanged post is offered as the same one.
    private final PackNode.Posting posting = this::send;
    private final Map<ResourceKey<Level>, TransportPublication.Offering> offered = new java.util.HashMap<>();
    private long postVersion;
    private final Map<UUID, TakeNode> taking = new ConcurrentHashMap<>();
    private final Mailroom mail = new Mailroom();
    private final Eta eta = new Eta();

    private List<Post> keeperPosts = List.of();

    // Physical approaches to ports and seats are retained until the geometry changes.
    private final ApproachCache standings = new ApproachCache();
    private final Set<WorldPos> usedApproaches = new LinkedHashSet<>();
    private final ApproachCache deskApproaches = new ApproachCache();

    private final Set<ResourceKey<Level>> transportLevels = new LinkedHashSet<>();

    private Map<ResourceKey<Level>, List<InventoryProviders.Endpoint>> endpoints = Map.of();
    private Map<ResourceKey<Level>, Set<UUID>> incompleteNetworks = Map.of();
    private long inventoryRevision;
    private Map<WorldPos, List<PackageNetwork.Parcel>> parcels;
    private InventorySnapshot inventory;
    private InventorySnapshot inventoryReadSnapshot;
    private Map<WorldPos, InventorySnapshot.Store> observations = Map.of();
    private Map<WorldPos, InventorySnapshot.Version> inventoryRead = Map.of();
    private boolean networksChanged;

    private volatile NetworkSnapshot seen = NetworkSnapshot.empty();
    private Map<UUID, List<Depot>> sourceDepots = Map.of();
    private long sourceTick;

    // A chain net given to the colony, by one of its chains, as the page lists it.
    private record ChainRow(WorldPos at, List<WorldPos> frogports, int chains, DispatchPresence presence)
        implements ListedFacility {
        @Override
        public UUID id() {
            return UUID.nameUUIDFromBytes(("folkways_vanilla:dispatch/chain/" + at)
                .getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public WorldPos site() {
            return at;
        }

        @Override
        public Component title() {
            return Component.literal(at.cell().toShortString());
        }

        @Override
        public Optional<ResourceLocation> icon() {
            return Optional.of(CHAIN);
        }

        @Override
        public List<Line> lines(ServerLevel level, Map<String, Value> readings) {
            List<Line> lines = new ArrayList<>();
            lines.add(Line.text(Component.translatable("folkways.page.dispatch.chain", frogports.size(), chains)));
            Map<WorldPos, NetworkSnapshot.Port> ports = presence.seen.ports();
            for (WorldPos frogport : frogports) {
                NetworkSnapshot.Port port = ports.get(frogport);
                if (port != null) {
                    String address = port.address().isBlank() ? frogport.cell().toShortString() : port.address();
                    lines.add(Line.text(Component.literal(address + " · ").append(portDetail(port))));
                }
            }
            return List.copyOf(lines);
        }
    }

    // A postbox given to the colony: the station it is set to, and what waits in it for which train.
    private record PostRow(WorldPos at, String address, Optional<String> station, int parcels,
                           List<Optional<Component>> waiting) {
    }

    private volatile List<ChainRow> chainRows = List.of();

    private volatile List<PostRow> postRows = List.of();

    private volatile Map<WorldPos, Stances> strays = Map.of();

    // Which network each of our seated keepers is at the desk of.
    private volatile Map<UUID, UUID> keepers = Map.of();

    DispatchPresence(Colony colony) {
        this.colony = colony;
        this.sweep = new Sweep(colony, DispatchContent.ID, 20);
        Reader kept = Reader.of(colony.kept(DispatchContent.ID));
        if (!kept.keys().isEmpty()) {
            networks.load(kept.child(TAG_NETWORKS).orElseThrow());
            mail.load(kept.child(TAG_MAIL).orElseThrow());
            chains.load(kept.child(TAG_CHAINS).orElseThrow());
        }
    }

    boolean take(UUID network) {
        if (!networks.take(network)) {
            return false;
        }
        remember();
        networksChanged = true;
        return true;
    }

    boolean release(UUID network) {
        if (!networks.drop(network)) {
            return false;
        }
        remember();
        networksChanged = true;
        return true;
    }

    public boolean holds(UUID network) {
        return networks.holds(network);
    }

    public List<SupplySources.Source> sources(ItemSpec item) {
        List<SupplySources.Source> rows = new ArrayList<>();
        for (UUID id : networks.all()) {
            NetworkSnapshot.Reach reach = seen.networks().get(id);
            List<Depot> depots = sourceDepots.getOrDefault(id, List.of());
            long count = reach == null ? 0 : reach.supply().stream()
                .filter(lot -> Goods.matches(lot.item(), item)).mapToLong(PackageNetwork.Supply::count).sum();
            Map<WorldPos, Long> shelves = new LinkedHashMap<>();
            depots.stream().flatMap(depot -> depot.shelves().stream())
                .forEach(bin -> shelves.put(bin.at(), bin.heldOf(item)));
            long held = shelves.values().stream().mapToLong(Long::longValue).sum();
            boolean order = reach != null && reach.manned() && reach.flaw().isEmpty()
                && depots.stream().flatMap(depot -> depot.docks().stream())
                    .anyMatch(dock -> dock.sends() && dock.port().addressable());
            Optional<String> reason = reach == null ? Optional.of("not_captured")
                : held > 0 || order ? Optional.empty() : Optional.of("network_unavailable");
            rows.add(new SupplySources.Source("network", id, Optional.empty(), order ? count : Math.min(count, held),
                reason, sourceTick));
        }
        return List.copyOf(rows);
    }

    // What keeps a network taken on from ordering, as last read: the flaw's key, or blank.
    public String flawOf(UUID network) {
        NetworkSnapshot.Reach reach = seen.networks().get(network);
        return reach == null ? "" : reach.flaw().map(flaw -> flaw.kind().translationKey()).orElse("");
    }

    void handOverChain(ServerLevel level, Set<BlockPos> net, boolean take) {
        if (take ? chains.take(level, net) : chains.drop(level, net)) {
            remember();
        }
    }

    boolean holdsAny(ServerLevel level, Set<BlockPos> net) {
        return chains.holdsAny(level, net);
    }

    public boolean holdsChain(ServerLevel level, BlockPos chain) {
        return chains.holdsAny(level, PackageNetworks.get().chainNet(level, chain));
    }

    public void tick(MinecraftServer server) {
        sweep.tick(server, this::refresh, this::goals);
        InventorySnapshot snapshot = colony.inventory().snapshot();
        if (networksChanged || (snapshot != inventoryReadSnapshot && !inventoryRead.equals(inventoryVersions()))) {
            refresh(server);
            sweep.nudge();
        } else {
            inventoryReadSnapshot = snapshot;
        }
    }

    private Map<WorldPos, InventorySnapshot.Version> inventoryVersions() {
        Map<WorldPos, InventorySnapshot.Version> versions = new LinkedHashMap<>();
        endpoints.values().forEach(endpoints -> endpoints.forEach(endpoint -> {
            var store = observation(endpoint.anchor());
            if (store != null) {
                versions.put(store.stash().pos(), store.version());
            }
        }));
        return Map.copyOf(versions);
    }

    void refresh(MinecraftServer server) {
        parcels = new LinkedHashMap<>();
        usedApproaches.clear();
        try {
            read(server);
            standings.retain(usedApproaches);
            inventoryRead = inventoryVersions();
            inventoryReadSnapshot = colony.inventory().snapshot();
            networksChanged = false;
        } finally {
            parcels = null;
        }
    }

    private List<PackageNetwork.Parcel> parcelsAt(ServerLevel level, PackageNetwork network, BlockPos at) {
        return parcels.computeIfAbsent(WorldPos.of(level, at), ignored -> network.parcelsAt(level, at));
    }

    private void read(MinecraftServer server) {
        PackageNetwork network = PackageNetworks.get();
        long now = server.overworld().getGameTime();

        boolean unwired = false;
        for (UUID id : networks.all()) {
            if (!network.exists(server, id)) {
                unwired |= networks.drop(id);
            }
        }
        if (unwired) {
            remember();
        }

        List<ColonyView> views = colony.views(server);
        rewalk(views, network);
        tend(views, now);
        post(views, network);
        readPosts(server, views, network);
        Set<UUID> manned = new LinkedHashSet<>();
        Map<UUID, UUID> seated = new LinkedHashMap<>();
        keeperPosts = desks(views, network, manned, seated);
        keepers = Map.copyOf(seated);
        Map<UUID, NetworkSnapshot.Reach> reach = new LinkedHashMap<>();
        for (UUID id : networks.all()) {
            Optional<DispatchRoutes.Flaw> flaw = Optional.empty();
            for (ColonyView view : views) {
                flaw = flaw.or(() -> DispatchRoutes.flawOf(network, view.level(), id));
            }
            for (ColonyView view : views) {
                flaw = flaw.or(() -> uncarried(view.level(), network, id));
            }
            reach.put(id, new NetworkSnapshot.Reach(network.summaryOf(server, id), manned.contains(id), flaw));
        }

        Map<WorldPos, NetworkSnapshot.Port> read = new LinkedHashMap<>();
        Map<ServerLevel, Map<WorldPos, Set<UUID>>> byLevel = new LinkedHashMap<>();
        Map<ServerLevel, Map<UUID, List<WorldPos>>> stocked = new LinkedHashMap<>();
        Map<ResourceKey<Level>, Set<UUID>> incomplete = new LinkedHashMap<>();
        for (ColonyView view : views) {
            Set<UUID> unresolved = new LinkedHashSet<>();
            for (UUID id : networks.all()) {
                if (!network.containersComplete(view.level(), id)) {
                    unresolved.add(id);
                }
            }
            if (!unresolved.isEmpty()) {
                incomplete.put(view.dimension(), Set.copyOf(unresolved));
            }
            Map<WorldPos, Set<UUID>> found = portsIn(view, network);
            byLevel.put(view.level(), found);
            for (Map.Entry<WorldPos, Set<UUID>> port : found.entrySet()) {
                read.put(port.getKey(), portView(view.level(), network, port.getKey(), port.getValue(), reach, now));
            }
            Map<UUID, List<WorldPos>> bins = containersIn(view, network);
            stocked.put(view.level(), bins);
        }

        Map<ResourceKey<Level>, List<InventoryProviders.Endpoint>> endpoints = new LinkedHashMap<>();
        for (var entry : stocked.entrySet()) {
            Set<WorldPos> physical = new LinkedHashSet<>();
            entry.getValue().values().forEach(physical::addAll);
            // Parcel receptacles belong to Dispatch and are read through its parcel API.
            if (incomplete.containsKey(entry.getKey().dimension())) {
                endpoints(entry.getKey().dimension()).forEach(endpoint -> physical.add(endpoint.anchor()));
            }
            endpoints.put(entry.getKey().dimension(), physical.stream()
                .map(at -> new InventoryProviders.Endpoint(DispatchContent.ID, at)).toList());
        }
        if (!this.endpoints.equals(endpoints) || !incompleteNetworks.equals(incomplete)) {
            this.endpoints = Map.copyOf(endpoints);
            incompleteNetworks = Map.copyOf(incomplete);
            inventoryRevision++;
            colony.inventoryFeedback().providersChanged(DispatchContent.ID);
        }
        NetworkSnapshot taken = new NetworkSnapshot(reach, read);
        seen = taken;
        publish(network, byLevel, stocked, taken, now);
    }

    // Each chain net given to the colony is walked again from what is kept of it, so chains added to it are taken on
    // and chains broken off it are let go.
    private void rewalk(List<ColonyView> views, PackageNetwork network) {
        boolean moved = false;
        List<ChainRow> rows = new ArrayList<>();
        for (ColonyView view : views) {
            ServerLevel level = view.level();
            Set<BlockPos> loaded = new LinkedHashSet<>();
            Set<BlockPos> walked = new LinkedHashSet<>();
            for (BlockPos chain : chains.in(level)) {
                if (!level.isLoaded(chain)) {
                    continue;
                }
                loaded.add(chain);
                if (!walked.contains(chain)) {
                    Set<BlockPos> net = network.chainNet(level, chain);
                    walked.addAll(net);
                    if (!net.isEmpty()) {
                        List<WorldPos> frogports = network.frogportsOn(level, net).stream()
                            .map(port -> WorldPos.of(level, port)).toList();
                        rows.add(new ChainRow(WorldPos.of(level, chain), frogports, net.size(), this));
                    }
                }
            }
            moved |= chains.rewalked(level, loaded, walked);
        }
        chainRows = List.copyOf(rows);
        if (moved) {
            remember();
        }
    }

    // Each postbox given to the colony, and the train each parcel of the colony's in it waits for.
    private void readPosts(MinecraftServer server, List<ColonyView> views, PackageNetwork network) {
        List<PostRow> rows = new ArrayList<>();
        for (ColonyView view : views) {
            ServerLevel level = view.level();
            for (WorldPos at : posts(level)) {
                BlockPos post = at.block(level);
                List<Optional<Component>> waiting = new ArrayList<>();
                for (Mailroom.Consignment held : mail.in(level)) {
                    if (held.from().equals(at)) {
                        waiting.add(held.train().flatMap(train -> network.trainName(server, train)));
                    }
                }
                rows.add(new PostRow(at, network.addressOf(level, post), network.stationOf(level, post),
                    parcelsAt(level, network, post).size(), waiting));
            }
        }
        postRows = List.copyOf(rows);
    }

    // A network's parcels go only by what was given to the colony: the chain net its frogports throw onto, or the
    // postbox beside each of its packagers. Without that it orders nothing, though its containers are still there.
    private Optional<DispatchRoutes.Flaw> uncarried(ServerLevel level, PackageNetwork network, UUID id) {
        Set<WorldPos> posted = posts(level);
        for (BlockPos sender : network.sendersOf(level, id)) {
            if (!carries(level, network, sender, posted)) {
                return Optional.of(new DispatchRoutes.Flaw(NetworkFlaw.NOT_CARRIED, sender));
            }
        }
        return Optional.empty();
    }

    // Whether a port was given to the colony: a frogport on a chain net it holds, or a postbox it holds.
    private boolean carries(ServerLevel level, PackageNetwork network, BlockPos port, Set<WorldPos> posted) {
        if (network.frogport(level, port)) {
            return network.chainAt(level, port).filter(chain -> chains.holds(WorldPos.of(level, chain))).isPresent();
        }
        return posted.contains(WorldPos.of(level, port));
    }

    // A parcel goes by train only aboard a train the colony took on, which its own drivers run.
    private boolean drives(UUID train) {
        return colony.service(RailContent.ID, Object.class).filter(RailPresence.class::isInstance)
            .map(rail -> ((RailPresence) rail).holds(train)).orElse(false);
    }

    // Takes whose goods are out of their containers are let go before the stock is read again, which no longer holds
    // them.
    private void tend(List<ColonyView> views, long now) {
        synchronized (collecting) {
            collecting.values().removeIf(node -> node.expired(now));
            taking.values().removeIf(node -> node.takenAt() >= 0);
        }
        for (ColonyView view : views) {
            for (CollectNode node : List.copyOf(collecting.values())) {
                if (node.port().in(view.level())) {
                    node.tend(view.level());
                }
            }
        }
    }

    // A parcel a network that mails by train packed for one of the colony's orders is handed from its packager into
    // the postbox beside it and waits there, as does one a resident sent by hand: the colony books each onto the
    // train of its own that brings it soonest to its order's postbox, and books it again as the trains run, and
    // Create lets it aboard that train alone. One no train will carry, once its order is let go, goes back to the
    // network; one gone from its postbox is off the books.
    private void post(List<ColonyView> views, PackageNetwork network) {
        boolean moved = false;
        for (ColonyView view : views) {
            ServerLevel level = view.level();
            for (UUID id : networks.all()) {
                DispatchRoutes.post(network, level, id, order -> orderOf(id, order).isPresent());
                for (BlockPos postbox : DispatchRoutes.postsOf(network, level, id).values()) {
                    parcels.remove(WorldPos.of(level, postbox));
                    WorldPos from = WorldPos.of(level, postbox);
                    for (PackageNetwork.Parcel parcel : parcelsAt(level, network, postbox)) {
                        if (parcel.order().isEmpty() || mail.holds(from, parcel.order().getAsInt())) {
                            continue;
                        }
                        Optional<CollectNode> order = orderOf(id, parcel.order().getAsInt());
                        if (order.isPresent()) {
                            mail.take(new Mailroom.Consignment(UUID.randomUUID(), parcel.order().getAsInt(), id,
                                from, order.get().port(), Optional.empty(), ""));
                            moved = true;
                        }
                    }
                }
            }
            for (Mailroom.Consignment held : mail.in(level)) {
                BlockPos from = held.from().block(level);
                if (!level.isLoaded(from)) {
                    continue;
                }
                if (parcelsAt(level, network, from).stream()
                        .noneMatch(parcel -> parcel.order().equals(OptionalInt.of(held.order())))) {
                    moved |= mail.drop(held);
                    continue;
                }
                Optional<DispatchRoutes.Route> route = held.to().equals(held.from()) ? Optional.empty()
                    : DispatchRoutes.route(network, level, from, held.to().block(level), this::drives);
                moved |= mail.replace(held, held.booked(route));
                if (route.isEmpty() && orderOf(held.network(), held.order()).isEmpty()) {
                    boolean returned = network.giveBack(level, held.network(), from, held.order());
                    if (returned) {
                        parcels.remove(held.from());
                    }
                    moved |= returned;
                }
            }
        }
        if (moved) {
            remember();
        }
    }

    // Whether a train may take a parcel of this order from a postbox at that station: only the train it is booked on,
    // and none while an order of the colony's still waits to be booked. Empty when the order is none of the colony's.
    Optional<Boolean> boards(int order, UUID train, String station) {
        List<Mailroom.Consignment> booked = mail.ofOrder(order);
        if (!booked.isEmpty()) {
            return Optional.of(booked.stream().anyMatch(one -> one.boards(train, station)));
        }
        return collecting.values().stream().anyMatch(node -> node.ordered(order)) ? Optional.of(false)
            : Optional.empty();
    }

    // The order still waiting on its parcels that the network packed under this number.
    private Optional<CollectNode> orderOf(UUID network, int order) {
        return collecting.values().stream()
            .filter(node -> node.ordered(order) && node.network().filter(network::equals).isPresent())
            .findFirst();
    }

    // One depot for each network in each level, using ordinary inventory observations of its source shelves.
    private void publish(PackageNetwork network, Map<ServerLevel, Map<WorldPos, Set<UUID>>> byLevel,
                         Map<ServerLevel, Map<UUID, List<WorldPos>>> stocked, NetworkSnapshot taken, long now) {
        int reachTicks = CollectNode.reachTicks();
        Map<UUID, List<Depot>> depots = new LinkedHashMap<>();
        Map<WorldPos, Stances> found = new LinkedHashMap<>();
        Set<ResourceKey<Level>> publishedLevels = new LinkedHashSet<>();
        for (Map.Entry<ServerLevel, Map<WorldPos, Set<UUID>>> here : byLevel.entrySet()) {
            ServerLevel level = here.getKey();
            Map<UUID, List<Depot.Dock>> docks = new LinkedHashMap<>();
            for (Map.Entry<WorldPos, Set<UUID>> entry : here.getValue().entrySet()) {
                WorldPos at = entry.getKey();
                NetworkSnapshot.Port port = taken.ports().get(at);
                Optional<Stances> stances = stancesAt(level, at);
                if (stances.isEmpty() || port == null) {
                    continue;
                }
                if (port.parcels().stream().anyMatch(parcel -> StrayNode.stray(collecting, at, parcel))) {
                    found.put(at, stances.get());
                }
                for (UUID id : entry.getValue()) {
                    NetworkSnapshot.Reach reach = taken.networks().get(id);
                    boolean sends = reach != null && reach.flaw().isEmpty() && port.open() && port.addressable()
                        && !eta.shut(at, id, now);
                    docks.computeIfAbsent(id, key -> new ArrayList<>()).add(new Depot.Dock(at, stances.get(), port,
                        eta.estimate(at, id,
                            DispatchRoutes.transitTicks(network, level, id, at.block(level), this::drives)), sends));
                }
            }
            Map<UUID, List<WorldPos>> bins = stocked.getOrDefault(level, Map.of());
            List<Workshop> workshops = new ArrayList<>();
            for (UUID id : networks.all()) {
                NetworkSnapshot.Reach reach = taken.networks().get(id);
                if (reach == null || incompleteNetworks.getOrDefault(level.dimension(), Set.of()).contains(id)
                    || bins.getOrDefault(id, List.of()).stream()
                    .anyMatch(at -> observation(at) == null
                        || observation(at).state() != InventorySnapshot.State.OBSERVED)) {
                    colony.inventory().ensureObservedProvider(DispatchContent.ID);
                    for (WorldPos at : bins.getOrDefault(id, List.of())) {
                        var observed = observation(at);
                        if (observed == null || observed.state() != InventorySnapshot.State.OBSERVED) {
                            colony.inventory().ensureObserved(Stash.at(at));
                        }
                    }
                    continue;
                }
                List<Depot.Shelf> shelves = new ArrayList<>();
                for (WorldPos at : bins.getOrDefault(id, List.of())) {
                    var observed = observation(at);
                    shelves.add(new Depot.Shelf(at, observed.stash(), stancesAt(level, at), counted(observed(at)),
                        colony.inventoryFeedback(), Optional.of(observed.version())));
                }
                List<Depot.Dock> ours = docks.getOrDefault(id, List.of());
                Optional<WorldPos> site = shelves.stream().map(Depot.Shelf::at).findFirst()
                    .or(() -> ours.stream().map(Depot.Dock::at).findFirst());
                if (site.isEmpty()) {
                    continue;
                }
                workshops.add(new Depot(depotKey(id, level), new WorkSite.AtBlock(site.get()),
                    new Tally(id, reach.supply(), now, reach.manned(), collecting, taking), ours, shelves, eta,
                    reachTicks));
            }
            for (Workshop workshop : workshops) {
                if (workshop instanceof Depot depot) {
                    depots.computeIfAbsent(depot.network(), ignored -> new ArrayList<>()).add(depot);
                }
            }
            Optional<Counter> counter = counter(network, level, now, reachTicks, found);
            counter.ifPresent(one -> workshops.add(one.adrift()));
            colony.publish(DispatchContent.ID, level.dimension(), workshops);
            colony.publishTransport(DispatchContent.ID, level.dimension(), posted(level.dimension(), counter));
            publishedLevels.add(level.dimension());
        }
        for (ResourceKey<Level> gone : transportLevels) {
            if (!publishedLevels.contains(gone)) {
                colony.publishTransport(DispatchContent.ID, gone, posted(gone, Optional.empty()));
            }
        }
        transportLevels.clear();
        transportLevels.addAll(publishedLevels);
        sourceDepots = Map.copyOf(depots);
        sourceTick = now;
        strays = Map.copyOf(found);
    }

    // The postboxes the colony was given in this level.
    private Set<WorldPos> posts(ServerLevel level) {
        Set<WorldPos> found = new LinkedHashSet<>();
        for (Claim holding : colony.claims(DispatchContent.PORT)) {
            if (!(holding.what() instanceof Claimed.Block block)) {
                continue;
            }
            WorldPos cell = block.cell();
            if (cell.in(level) && level.isLoaded(cell.block(level))
                    && PackageNetworks.get().isPostbox(level.getBlockState(cell.block(level)))) {
                found.add(cell);
            }
        }
        return found;
    }

    // Every port the colony was given in this level: the frogports on its chain nets, and its postboxes.
    private List<WorldPos> given(ServerLevel level, PackageNetwork network) {
        List<WorldPos> found = new ArrayList<>();
        for (BlockPos frogport : network.frogportsOn(level, chains.in(level))) {
            found.add(WorldPos.of(level, frogport));
        }
        found.addAll(posts(level));
        return found;
    }

    // The colony's own post in this level: each port it was given that stands by a packager no network packs at
    // sends from there, by hand, to any other port it was given that the parcel would reach. A stray parcel at one
    // of them is tidied away as at any pick-up point.
    private Optional<Counter> counter(PackageNetwork network, ServerLevel level, long now, int reachTicks,
                                      Map<WorldPos, Stances> strays) {
        List<WorldPos> given = given(level, network);
        List<Counter.Desk> desks = new ArrayList<>();
        for (WorldPos port : given) {
            Optional<Stances> standing = stancesAt(level, port);
            if (standing.isPresent() && parcelsAt(level, network, port.block(level)).stream()
                    .anyMatch(parcel -> StrayNode.stray(collecting, port, parcel))) {
                strays.putIfAbsent(port, standing.get());
            }
            Optional<BlockPos> packer = network.packerAt(level, port.block(level));
            Optional<Stances> packing = packer.flatMap(at -> stancesAt(level, WorldPos.of(level, at)));
            if (packing.isEmpty()) {
                continue;
            }
            Counter.Desk desk = new Counter.Desk(WorldPos.of(level, packer.get()), packing.get(), port, List.of());
            List<Depot.Dock> reaches = new ArrayList<>();
            for (BlockPos to : DispatchRoutes.reachedFrom(network, level, port.block(level), this::drives)) {
                WorldPos at = WorldPos.of(level, to);
                Optional<Stances> stances = stancesAt(level, at);
                if (!given.contains(at) || stances.isEmpty()) {
                    continue;
                }
                NetworkSnapshot.Port view = new NetworkSnapshot.Port(network.addressOf(level, to),
                    network.routeOf(level, to), network.portOpen(level, to), parcelsAt(level, network, to),
                    Optional.empty(), 0);
                int guess = eta.estimate(at, desk.route(),
                    DispatchRoutes.handTicks(network, level, port.block(level), to, this::drives));
                reaches.add(new Depot.Dock(at, stances.get(), view, guess,
                    view.open() && view.addressable() && !eta.shut(at, desk.route(), now)));
            }
            if (!reaches.isEmpty()) {
                desks.add(new Counter.Desk(desk.packager(), desk.stances(), port, reaches));
            }
        }
        if (desks.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Counter(UUID.nameUUIDFromBytes(("folkways_create:dispatch/counter/"
                + level.dimension().location()).getBytes(StandardCharsets.UTF_8)),
            new WorkSite.AtBlock(desks.get(0).packager()), desks, collecting, eta, posting, reachTicks));
    }

    // The post as a way of moving goods. The same post is offered again unchanged, so what was quoted from it holds;
    // a post that changed is offered under a new version.
    private List<TransportPublication.Offering> posted(ResourceKey<Level> dimension, Optional<Counter> counter) {
        if (counter.isEmpty()) {
            offered.remove(dimension);
            return List.of();
        }
        TransportPublication.Offering before = offered.get(dimension);
        if (before != null && before.mode().equals(counter.get())) {
            return List.of(before);
        }
        TransportPublication.Offering now = new TransportPublication.Offering(counter.get(),
            new TransportSnapshot(++postVersion, 0, TransportTravel.UNKNOWN, List.of()), true);
        offered.put(dimension, now);
        return List.of(now);
    }

    // A parcel packed by hand goes from its port: thrown onto the chain, or left in the postbox on the colony's books
    // for the train that brings it soonest.
    private boolean send(ServerLevel level, WorldPos from, WorldPos to, ItemStack parcel, CollectNode collect) {
        PackageNetwork network = PackageNetworks.get();
        if (!network.mails(level, from.block(level))) {
            return network.send(level, from.block(level), parcel);
        }
        Optional<DispatchRoutes.Route> route = DispatchRoutes.route(network, level, from.block(level),
            to.block(level), this::drives);
        if (route.isEmpty() || collect.network().isEmpty()) {
            return false;
        }
        Mailroom.Consignment held = new Mailroom.Consignment(UUID.randomUUID(), collect.handOrder(),
            collect.network().get(), from, to, Optional.empty(), "").booked(route);
        mail.take(held);
        if (!network.send(level, from.block(level), parcel)) {
            mail.drop(held);
            return false;
        }
        remember();
        return true;
    }

    Optional<Stances> stancesAt(ServerLevel level, WorldPos at) {
        var observed = observation(at);
        if (observed != null) {
            return observed.approach().state() == InventorySnapshot.State.OBSERVED
                ? Stances.of(observed.approach().stands().stream().map(Stand::cell).toList()) : Optional.empty();
        }
        usedApproaches.add(at);
        return standings.get(level, at);
    }

    private static Map<ItemSpec, Long> counted(List<ItemStack> stacks) {
        Map<ItemSpec, Long> held = new LinkedHashMap<>();
        for (ItemStack stack : stacks) {
            held.merge(Goods.specOf(stack), (long) stack.getCount(), Long::sum);
        }
        return held;
    }

    private static UUID depotKey(UUID network, ServerLevel level) {
        return UUID.nameUUIDFromBytes(("folkways_create:dispatch/depot/" + network + "/" + level.dimension().location())
            .getBytes(StandardCharsets.UTF_8));
    }

    List<Post> keeperPosts(ServerLevel level) {
        return keeperPosts.stream().filter(post -> ((WorkSite.AtBlock) post.site()).pos().in(level)).toList();
    }

    public List<Grown> goals(ColonyView view) {
        List<Grown> goals = new ArrayList<>();
        int reachTicks = CollectNode.reachTicks();
        strays.forEach((at, stances) -> {
            if (at.in(view.level())) {
                goals.add(Grown.of(new StrayNode(at, stances, reachTicks, collecting)));
            }
        });
        return goals;
    }

    private List<Post> desks(List<ColonyView> views, PackageNetwork network,
            Set<UUID> manned, Map<UUID, UUID> seated) {
        Map<PostKey, Post> previous = new LinkedHashMap<>();
        keeperPosts.forEach(post -> previous.put(post.key(), post));
        Map<PostKey, Post> found = new LinkedHashMap<>();
        Set<WorldPos> seats = new LinkedHashSet<>();
        var posts = Posts.of(colony);
        for (ColonyView view : views) {
            ServerLevel level = view.level();
            for (UUID id : networks.all()) {
                for (BlockPos desk : network.desksOf(level, id)) {
                    for (BlockPos seat : KeeperPosts.seatsBeside(network, level, desk)) {
                        WorldPos at = WorldPos.of(level, seat);
                        PostKey key = KeeperPosts.key(id, at);
                        seats.add(at);
                        deskApproaches.get(level, at).map(cells -> Optional.ofNullable(previous.get(key))
                            .filter(post -> post.stance().equals(cells))
                            .orElseGet(() -> KeeperPosts.post(key, at, cells, network, sweep::nudge)))
                            .ifPresent(post -> {
                                found.putIfAbsent(key, post);
                                posts.flatMap(service -> service.occupant(level, post)).ifPresent(worker -> {
                                    manned.add(id);
                                    seated.put(worker.resident().id(), id);
                                });
                            });
                    }
                }
            }
        }
        deskApproaches.retain(seats);
        return List.copyOf(found.values());
    }

    long inventoryRevision() {
        return inventoryRevision;
    }

    List<InventoryProviders.Endpoint> endpoints(ResourceKey<Level> dimension) {
        return endpoints.getOrDefault(dimension, List.of());
    }

    boolean inventoryComplete(ResourceKey<Level> dimension) {
        return incompleteNetworks.getOrDefault(dimension, Set.of()).isEmpty();
    }

    private InventorySnapshot.Store observation(WorldPos at) {
        InventorySnapshot snapshot = colony.inventory().snapshot();
        if (inventory != snapshot) {
            Map<WorldPos, InventorySnapshot.Store> aliases = new LinkedHashMap<>();
            snapshot.stores().values().forEach(store -> store.aliases().forEach(alias -> aliases.put(alias, store)));
            observations = Map.copyOf(aliases);
            inventory = snapshot;
        }
        return observations.get(at);
    }

    private List<ItemStack> observed(WorldPos at) {
        var store = observation(at);
        return store == null || !store.usability().usable() ? List.of()
            : store.slots().stream().map(SlotSnapshot::stackCopy)
            .filter(stack -> !stack.isEmpty()).toList();
    }

    // The containers of every network taken on, by network.
    private Map<UUID, List<WorldPos>> containersIn(ColonyView view, PackageNetwork network) {
        ServerLevel level = view.level();
        Map<UUID, List<WorldPos>> found = new LinkedHashMap<>();
        for (UUID id : networks.all()) {
            for (BlockPos pos : network.containersOf(level, id)) {
                found.computeIfAbsent(id, key -> new ArrayList<>()).add(WorldPos.of(level, pos));
            }
        }
        return found;
    }

    // Every network taken on reaches the ports along its chains, or its trains' postboxes, that were given to the
    // colony: each port with the networks that reach it.
    private Map<WorldPos, Set<UUID>> portsIn(ColonyView view, PackageNetwork network) {
        ServerLevel level = view.level();
        Set<WorldPos> posted = posts(level);
        Map<WorldPos, Set<UUID>> found = new LinkedHashMap<>();
        for (UUID id : networks.all()) {
            for (BlockPos pos : DispatchRoutes.portsOf(network, level, id, this::drives)) {
                if (level.isLoaded(pos) && network.isPort(level.getBlockState(pos))
                        && carries(level, network, pos, posted)) {
                    found.computeIfAbsent(WorldPos.of(level, pos), at -> new LinkedHashSet<>()).add(id);
                }
            }
        }
        return found;
    }

    private static Optional<Attempt> report(ServerPlayer player, Attempt result, String key, ChatFormatting colour) {
        if (result instanceof Attempt.Went) {
            player.displayClientMessage(Component.translatable(key).withStyle(colour), true);
        }
        return Optional.of(result);
    }

    // A stock link or stock ticker hands over its network, a frogport or chain conveyor its chain net. A postbox is
    // given on its own, as a member.
    @Override
    public Optional<Attempt> pointedAt(BlockPos at, ColonyView view, ServerPlayer by) {
        PackageNetwork network = PackageNetworks.get();
        ServerLevel level = view.level();
        Optional<UUID> linked = network.linkerAt(level, at);
        if (linked.isPresent()) {
            UUID id = linked.get();
            return holds(id)
                ? report(by, NetworkHandover.release(colony, id, by), "folkways.dispatch.given_back", ChatFormatting.WHITE)
                : report(by, NetworkHandover.take(colony, id, by), "folkways.dispatch.taken_on", ChatFormatting.GREEN);
        }
        Optional<BlockPos> chain = network.chainAt(level, at);
        if (chain.isPresent()) {
            return holdsChain(level, chain.get())
                ? report(by, NetworkHandover.releaseChain(colony, level, at), "folkways.dispatch.chain_given_back",
                    ChatFormatting.WHITE)
                : report(by, NetworkHandover.takeChain(colony, level, at), "folkways.dispatch.chain_taken_on",
                    ChatFormatting.GREEN);
        }
        if (network.frogport(level, at)) {
            return Optional.of(Attempt.refused(DispatchRefusal.OFF_CHAIN));
        }
        return Optional.empty();
    }

    // The port is sent to from whichever manned network that reaches it lands an order there soonest, save a route shut
    // after an order of its went missing.
    private NetworkSnapshot.Port portView(ServerLevel level, PackageNetwork network, WorldPos at, Set<UUID> reaching,
                                          Map<UUID, NetworkSnapshot.Reach> reach, long now) {
        List<PackageNetwork.Parcel> parcels = parcelsAt(level, network, at.block(level));
        Optional<UUID> from = Optional.empty();
        int best = Integer.MAX_VALUE;
        for (Map.Entry<UUID, NetworkSnapshot.Reach> entry : reach.entrySet()) {
            if (!entry.getValue().manned() || !reaching.contains(entry.getKey())
                || eta.shut(at, entry.getKey(), now)) {
                continue;
            }
            int guess = eta.estimate(at, entry.getKey(),
                DispatchRoutes.transitTicks(network, level, entry.getKey(), at.block(level), this::drives));
            if (guess < best) {
                best = guess;
                from = Optional.of(entry.getKey());
            }
        }
        return new NetworkSnapshot.Port(network.addressOf(level, at.block(level)),
            network.routeOf(level, at.block(level)), network.portOpen(level, at.block(level)), parcels, from,
            from.isEmpty() ? Integer.MAX_VALUE : best);
    }

    // A keeper at the desk shows the latest order on its way through that network, as a walk shows where it is going.
    @Override
    public List<Line> doingLines(UUID resident, ColonyView view) {
        UUID network = keepers.get(resident);
        if (network == null) {
            return List.of();
        }
        return collecting.values().stream()
            .filter(CollectNode::waiting)
            .filter(request -> request.network().filter(network::equals).isPresent())
            .max(Comparator.comparingLong(CollectNode::placedAt))
            .flatMap(this::sending)
            .map(List::of)
            .orElseGet(List::of);
    }

    // The goods and how many, an arrow, and the pick-up point they are bound for; in words where the goods have no item.
    private Optional<Line> sending(CollectNode request) {
        Optional<ResourceLocation> item = Doings.item(request.goods());
        if (item.isPresent()) {
            return Optional.of(Line.told(Sentence.of(
                Sentence.word(new Notice("folkways.vocation.folkways_vanilla.dispatching", List.of())),
                Sentence.ware(item.get(), request.count()), Sentence.YIELDS).then(bound(request.port()))));
        }
        return Doings.about(request.goods()).map(goods -> Line.of(DispatchNotice.SENDING,
            Notice.count(request.count()), Notice.named(goods)));
    }

    private Sentence bound(WorldPos at) {
        NetworkSnapshot.Port port = seen.ports().get(at);
        return port == null || port.address().isBlank()
            ? Sentence.of(Sentence.glyph(PORT))
            : Sentence.of(Sentence.glyph(PORT), word(port.address()));
    }

    private static Sentence.Token word(String text) {
        return Sentence.word(Notice.text(text));
    }

    public void closed(Closing why) {
        keeperPosts = List.of();
        keepers = Map.of();
        chainRows = List.of();
        postRows = List.of();
        standings.close();
        deskApproaches.close();
        strays = Map.of();
        seen = NetworkSnapshot.empty();
        endpoints = Map.of();
        incompleteNetworks = Map.of();
        inventoryRevision++;
        inventory = null;
        inventoryReadSnapshot = null;
        observations = Map.of();
        inventoryRead = Map.of();
        offered.clear();
        if (why == Closing.RAZED) {
            networks.clear();
            collecting.clear();
            taking.clear();
            mail.clear();
            chains.clear();
            remember();
        }
    }

    static boolean hasNetworkWork(CompoundTag tag) {
        return !tag.getCompound(TAG_NETWORKS).getList("networks", net.minecraft.nbt.Tag.TAG_INT_ARRAY).isEmpty()
            || !tag.getCompound(TAG_MAIL).getList("held", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty()
            || !tag.getCompound(TAG_CHAINS).getList("chains", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty();
    }

    private void remember() {
        colony.keep(DispatchContent.ID, Writer.of()
            .blob(TAG_NETWORKS, networks.save())
            .blob(TAG_MAIL, mail.save())
            .blob(TAG_CHAINS, chains.save())
            .tag());
    }

    Optional<ListedFacility> operation(UUID id) {
        if (holds(id)) {
            return Optional.of(new NetworkFacility(id, this));
        }
        return chainRows.stream().filter(net -> net.id().equals(id)).<ListedFacility>map(net -> net).findFirst();
    }

    List<ListedFacility> operations() {
        List<ListedFacility> listed = new ArrayList<>();
        networks.all().forEach(id -> listed.add(new NetworkFacility(id, this)));
        listed.addAll(chainRows);
        return List.copyOf(listed);
    }

    private record NetworkFacility(UUID id, DispatchPresence presence) implements ListedFacility {

        @Override
        public ResourceLocation kind() {
            return DispatchContent.ID;
        }

        @Override
        public Component title() {
            return Component.literal(shortId(id));
        }

        @Override
        public Optional<ResourceLocation> icon() {
            return Optional.of(PlatformIds.vanilla("chest_minecart"));
        }

        @Override
        public List<Line> lines(ServerLevel level, Map<String, Value> readings) {
            NetworkSnapshot taken = presence.seen;
            NetworkSnapshot.Reach reach = taken.networks().get(id);
            long total = taken.totals().getOrDefault(id, 0L);
            if (reach != null && reach.flaw().isPresent()) {
                DispatchRoutes.Flaw flaw = reach.flaw().get();
                return List.of(Line.text(Component.translatable("folkways.page.dispatch.paused",
                    Component.translatable(flaw.kind().translationKey(), flaw.at().toShortString()))),
                    Line.told(networkTold(reach, total)));
            }
            return List.of(Line.text(Component.translatable(reach != null && reach.manned()
                ? "folkways.page.dispatch.manned" : "folkways.page.dispatch.unmanned", total)),
                Line.told(networkTold(reach, total)));
        }
    }

    @Override
    public List<Line> lines(Held held, ColonyView view) {
        WorldPos at = held.site();
        List<Line> lines = new ArrayList<>();
        postRows.stream().filter(box -> box.at().equals(at)).findFirst().ifPresent(box -> {
            if (!box.address().isBlank()) {
                lines.add(Line.literal(box.address()));
            }
            lines.add(Line.text(postDetail(box)));
        });
        NetworkSnapshot.Port port = seen.ports().get(at);
        if (port != null) {
            if (lines.isEmpty() && !port.address().isBlank()) {
                lines.add(Line.literal(port.address()));
            }
            lines.add(Line.text(portDetail(port)));
        }
        return List.copyOf(lines);
    }

    private static Component portDetail(NetworkSnapshot.Port port) {
        return Component.translatable("folkways.page.dispatch.port", port.parcels().size());
    }

    @Override
    public List<Card.Row> rows(Page page, ColonyView view) {
        if (page != Page.STOCK) {
            return List.of();
        }
        long now = view.level().getGameTime();
        List<Card.Row> rows = new ArrayList<>();
        for (CollectNode request : collecting.values()) {
            if (!request.waiting()) {
                continue;
            }
            Optional<ResourceLocation> item = Doings.item(request.goods());
            long ago = (now - request.placedAt()) / 20L;
            WorldPos port = request.port();
            boolean here = port.in(view.level());
            BlockPos at = here ? port.block(view.level()) : port.cell();
            Line title = Doings.about(request.goods()).<Line>map(key -> Line.text(Component.translatable(key)))
                .orElseGet(() -> Line.literal(request.goods().describe()));
            List<Line> details = new ArrayList<>();
            details.add(Line.text(Component.translatable("folkways.page.dispatch.ordered", request.count(),
                ago, at.toShortString())));
            item.ifPresent(id -> details.add(Line.told(Sentence.of(Sentence.ware(id, request.count()),
                Sentence.YIELDS).then(bound(request.port())).then(Sentence.glyph("remaining"),
                    Sentence.word(new Notice("folkways.page.dispatch.ago", List.of(Notice.count(ago))))))));
            Card.Row row = Card.Row.of(item.map(id -> new ItemStack(BuiltInRegistries.ITEM.get(id)))
                .filter(stack -> !stack.isEmpty()).orElseGet(() -> new ItemStack(Items.PAPER)), title, details);
            rows.add(here ? row.at(at) : row);
        }
        return List.copyOf(rows);
    }

    // The station a postbox sends from, and for each parcel of the colony's waiting in it the train booked to take
    // it, or that none of the colony's trains will.
    private static Component postDetail(PostRow box) {
        if (box.station().isEmpty()) {
            return Component.translatable("folkways.page.dispatch.post_unstationed", box.parcels());
        }
        for (Optional<Component> train : box.waiting()) {
            if (train.isEmpty()) {
                return Component.translatable("folkways.page.dispatch.post_unbooked", box.station().get());
            }
        }
        return box.waiting().isEmpty()
            ? Component.translatable("folkways.page.dispatch.post", box.station().get(), box.parcels())
            : Component.translatable("folkways.page.dispatch.post_booked", box.station().get(),
                box.waiting().get(0).get());
    }

    // Who is at the desk and what is in stock, or what the network lacks while it orders nothing.
    private static Sentence networkTold(NetworkSnapshot.Reach reach, long stock) {
        if (reach != null && reach.flaw().isPresent()) {
            return reach.flaw().get().kind().lacking()
                .map(block -> Sentence.of(Sentence.glyph("lacks"), Sentence.ware(block, 0)))
                .orElse(Sentence.EMPTY);
        }
        Sentence counted = Sentence.of(Sentence.doing(DispatchContent.KEEPING_POST), Sentence.glyph("stock"),
            word(Long.toString(stock)));
        return reach != null && reach.manned() ? counted : Sentence.of(Sentence.glyph("lacks")).then(counted);
    }

    private static String shortId(UUID network) {
        return network.toString().substring(0, 8);
    }
}
