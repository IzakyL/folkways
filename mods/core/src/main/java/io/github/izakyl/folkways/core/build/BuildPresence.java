package io.github.izakyl.folkways.core.build;

import io.github.izakyl.folkways.core.build.district.DistrictPlan.Cell;
import io.github.izakyl.folkways.core.build.district.Districts;
import io.github.izakyl.folkways.core.build.district.DistrictReach;
import io.github.izakyl.folkways.core.facility.api.FacilityDeclarations;
import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.api.notice.Line;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.card.api.notice.Sentence;
import io.github.izakyl.folkways.core.colony.api.Cadence;
import io.github.izakyl.folkways.core.colony.api.Closing;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.facility.api.DefinedFacilities;
import io.github.izakyl.folkways.core.facility.api.control.Value;
import io.github.izakyl.folkways.core.front.api.Ghost;
import io.github.izakyl.folkways.core.front.api.operation.Commissioning;
import io.github.izakyl.folkways.core.front.api.GhostSource;
import io.github.izakyl.folkways.core.front.api.Placard;
import io.github.izakyl.folkways.core.colony.api.LooseGoods;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemSpec;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.work.api.StructureCompat;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.Shipyards;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import io.github.izakyl.folkways.core.facility.api.ListedFacility;
import io.github.izakyl.folkways.core.build.draft.Hint;
import io.github.izakyl.folkways.core.build.ship.AssemblyDrawing;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class BuildPresence implements GhostSource {

    // How often the board's count of what an order still owes is read again, while its cells are being met.
    private static final int TALLY_TICKS = 20;

    private static final int TOLD_WARES = 4;

    static final int RETRY_TICKS = 200;

    private static final String TAG_BOOK = "book";

    private static final String TAG_TEMPORARY = "temporary";

    private static final String TAG_ORDER = "order";

    private static final String TAG_CANCELLED = "cancelled";

    private static final String TAG_DRAFTED = "drafted";

    private static final String TAG_MET = "met";

    private static final String TAG_CELLS = "cells";

    private static final String TAG_NUMBERED = "numbered";

    private final Colony colony;

    private final BuildSite.Asks asks;
    private final MinecraftServer server;
    private final BlueprintBook book = new BlueprintBook();
    final Map<UUID, DistrictGrowth> generations = new HashMap<>();
    private final Map<UUID, Boolean> deferredGrowth = new HashMap<>();
    private final Map<UUID, Map<BlockPos, BlockState>> demolitionStates = new HashMap<>();
    private final Set<UUID> pausedDistricts = new HashSet<>();
    /** Ships this colony laid for its drawings, held still until launched or no longer built in. */
    private final Set<UUID> moored = new LinkedHashSet<>();
    /** Ships laid this session whose drawing is still being filed or printed, so nothing stands in them yet. */
    private final Set<UUID> laying = new HashSet<>();
    private final Set<UUID> printingAssemblyEdits = new HashSet<>();
    private final Map<UUID, TemporaryScaffolds> temporary = new LinkedHashMap<>();
    private final Set<UUID> cancelled = new LinkedHashSet<>();
    private final Map<UUID, Carving.Cache> caches = new LinkedHashMap<>();
    private final Map<UUID, BuildSite> sites = new LinkedHashMap<>();
    private final Map<UUID, BuildSite> opening = new LinkedHashMap<>();
    private record Preparation(Blueprint source, CompletableFuture<Blueprint> future) {
    }

    private final Map<UUID, Preparation> preparing = new LinkedHashMap<>();
    private final Map<UUID, Component> payloadFailures = new LinkedHashMap<>();
    private final Map<UUID, Long> payloadRetryAt = new LinkedHashMap<>();
    private final Map<UUID, Drafted> drafted = new LinkedHashMap<>();
    private final Map<UUID, Map<ItemSpec, Long>> owed = new ConcurrentHashMap<>();
    private final Map<UUID, Set<BlockPos>> met = new LinkedHashMap<>();
    private final Map<UUID, Set<Joint>> joined = new LinkedHashMap<>();
    private final Set<UUID> untallied = new LinkedHashSet<>();
    // How many sites have been numbered for want of a name, so the next unnamed one is #numbered+1.
    private int numbered;
    private boolean unkept;
    // When sites are tallied within each period, spread against every other cron; see Cadence.
    private final Cadence.Cron tallying;

    BuildPresence(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.tallying = Cadence.claim(colony, TALLY_TICKS);
        this.asks = new BuildSite.Asks() {
            @Override
            public Optional<Colony> colony() {
                return Optional.of(colony);
            }

            @Override
            public boolean hasFacility(UUID order) {
                return operation(order).isPresent();
            }

            @Override
            public void submit(ResourceKey<Level> dimension, Grown work, BiConsumer<UUID, Ending> ended) {
                colony.submit(BuildContent.ID, dimension, work, ended);
            }

            @Override
            public void withdraw(UUID node) {
                colony.withdraw(BuildContent.ID, node);
            }
        };
        this.server = server;
        book.reportChangesTo(this::keep);
        Reader saved = Reader.of(colony.kept(BuildContent.ID));
        if (saved.keys().isEmpty()) {
            return;
        }
        book.loadInto(saved.child(TAG_BOOK).orElseThrow(), server.registryAccess());
        saved.children("deferredGrowth").forEach(entry ->
            deferredGrowth.put(entry.uuid("id").orElseThrow(), entry.flag("maintenance").orElse(true)));
        for (Reader entry : saved.children("demolitionStates")) {
            Map<BlockPos, BlockState> expected = new HashMap<>();
            for (Reader cell : entry.children("cells")) {
                expected.put(cell.blockPos("pos").orElseThrow(), NbtUtils.readBlockState(
                    server.registryAccess().lookupOrThrow(Registries.BLOCK), cell.blob("state").orElseThrow()));
            }
            demolitionStates.put(entry.uuid("id").orElseThrow(), expected);
        }
        saved.children("pausedDistricts").forEach(entry -> pausedDistricts.add(entry.uuid("id").orElseThrow()));
        saved.children("moored").forEach(entry -> moored.add(entry.uuid("ship").orElseThrow()));
        numbered = Math.max(0, saved.integer(TAG_NUMBERED).orElseThrow());
        for (Reader entry : saved.requiredChildren(TAG_TEMPORARY)) {
            UUID order = entry.uuid(TAG_ORDER).orElseThrow();
            scaffoldsOf(order).load(entry);
            if (entry.flag(TAG_CANCELLED).orElseThrow()) {
                cancelled.add(order);
            }
        }
        for (Reader entry : saved.requiredChildren(TAG_DRAFTED)) {
            Drafted.load(entry).ifPresent(one -> drafted.put(one.order(), one));
        }
        for (Reader entry : saved.requiredChildren(TAG_MET)) {
            UUID order = entry.uuid(TAG_ORDER).orElseThrow();
            met.put(order, cells(entry.intArray(TAG_CELLS).orElseThrow()));
            Set<Joint> metJoints = new LinkedHashSet<>();
            for (Reader joint : entry.requiredChildren("joints")) {
                metJoints.add(new Joint(joint.blockPos("from").orElseThrow(), joint.blockPos("to").orElseThrow()));
            }
            joined.put(order, metJoints);
        }
        for (Reader entry : saved.requiredChildren("carvingCaches")) {
            cacheOf(entry.uuid(TAG_ORDER).orElseThrow()).load(entry);
        }
        temporary.values().forEach(scaffolds -> scaffolds.observe(server));
    }

    boolean buildingAt(ServerLevel level, WorldPos at) {
        return sites.values().stream().anyMatch(site -> site.target().realm().equals(at.realm())
            && site.target().in(level).cells().containsKey(at.block(level)));
    }

    /**
     * Lays a ship with room for the drawing at {@code corner}, moored for this colony: the storage cell to set the
     * drawing down from, in place of the corner, or nothing when no yard can lay one.
     */
    Optional<BlockPos> hull(ServerLevel level, BlockPos corner, Blueprint drawing) {
        // The keel is the drawing's lowest solid block, laid at once and met from the start.
        Optional<BlueprintBlock> keel = drawing.blocks().stream()
            .filter(block -> !block.state().isAir() && block.state().getFluidState().isEmpty()
                && !block.state().hasBlockEntity())
            .min(Comparator.comparingInt((BlueprintBlock block) -> block.offset().getY())
                .thenComparingInt(block -> block.offset().getX()).thenComparingInt(block -> block.offset().getZ()));
        if (keel.isEmpty()) {
            return Optional.empty();
        }
        return Shipyards.lay(level, corner, drawing.volume().size(), keel.get().offset(), keel.get().state())
            .flatMap(ship -> {
                moored.add(ship);
                laying.add(ship);
                keep();
                return WorldSpaces.frame(level, ship).map(frame -> frame.storage(BlockPos.ZERO));
            });
    }

    /**
     * The stored cell to set a drawing at {@code corner} down from, as the hull asks: there, in a new ship laid
     * there, or there in the ship it was drawn on, with room made in that ship for it. Nothing when it cannot be.
     */
    Optional<BlockPos> lay(ServerLevel level, Hull hull, BlockPos corner, Blueprint drawing) {
        return switch (hull) {
            case Hull.Ground ground -> Optional.of(corner);
            case Hull.New fresh -> hull(level, corner, drawing);
            case Hull.Into into -> WorldPos.of(level, corner).realm().equals(new Realm.Frame(into.frame()))
                && Shipyards.reserve(level, into.frame(), corner, drawing.volume().size())
                ? Optional.of(corner) : Optional.empty();
        };
    }

    /** Lets a ship this colony moored go; false when it holds no such ship. */
    boolean launch(UUID ship) {
        if (!moored.remove(ship)) {
            return false;
        }
        Shipyards.release(server, ship);
        keep();
        return true;
    }

    boolean moored(UUID ship) {
        return moored.contains(ship);
    }

    /** The drawing laid in a ship has been filed or printed, or given up: from here on it stands or goes by itself. */
    void laid(BlockPos stored, ServerLevel level) {
        if (WorldPos.of(level, stored).realm() instanceof Realm.Frame(UUID ship)) {
            laying.remove(ship);
        }
    }

    // A ship no order or building of the colony stands in any more, its order cancelled or its record deleted, is
    // let go rather than held in the air forever.
    private void unmoorForsaken() {
        Set<Realm> standing = new HashSet<>();
        book.allBuildOrders().forEach(order -> standing.add(order.anchor().realm()));
        Buildings.all(colony).forEach(building -> standing.add(building.anchor().realm()));
        for (UUID ship : List.copyOf(moored)) {
            if (!laying.contains(ship) && !standing.contains(new Realm.Frame(ship))) {
                launch(ship);
            }
        }
    }

    // The name the player typed, or the next number when they typed none; the number is spent once the site is filed.
    private String siteName(String typed) {
        String kept = SiteNames.typed(typed);
        return kept.isEmpty() ? SiteNames.numbered(numbered + 1) : kept;
    }

    boolean assemblyEditing(UUID building) {
        return printingAssemblyEdits.contains(building) || book.allBuildOrders().stream()
            .anyMatch(order -> order.source().equals(ShipConstruction.EDIT + building));
    }

    void printingAssemblyEdit(UUID building, boolean printing) {
        if (printing) {
            printingAssemblyEdits.add(building);
        } else {
            printingAssemblyEdits.remove(building);
        }
    }

    boolean fileAssemblyEdit(ServerLevel level, Blueprint patch, WorldPos anchor, Building building,
            Optional<UUID> player) {
        if (book.full()) {
            return false;
        }
        String playerName = player.map(server.getPlayerList()::getPlayer)
            .map(owner -> owner.getGameProfile().getName()).orElse("");
        BlueprintBuildOrder filed = book.placeOnce(patch, building.name(), anchor, player, playerName,
            level.getGameTime());
        book.source(filed.id(), ShipConstruction.EDIT + building.id(), Direction.NORTH);
        book.maintaining(filed.id(), false);
        keep();
        return true;
    }

    private static CompoundTag placedSettings(CompoundTag settings, Blueprint blueprint) {
        CompoundTag placed = DistrictDemolition.placed(settings, blueprint);
        blueprint.assembly().ifPresent(drawing -> placed.put(AssemblyDrawing.TAG, drawing.save()));
        return placed;
    }

    void raised(ServerLevel level, Blueprint blueprint, BlockPos anchor, String source, CompoundTag settings,
            Direction facing, Marks marks, Optional<UUID> playerId) {
        // Raising the same filed blueprint fulfills its original order; do not register a second building.
        Optional<BlueprintBuildOrder> filed = book.allBuildOrders().stream()
            .filter(order -> !cancelled.contains(order.id()) && order.anchor().equals(WorldPos.of(level, anchor))
                && order.source().equals(source) && order.facing() == facing)
            .filter(order -> book.blueprint(order.blueprintId()).filter(saved ->
                saved.blocks().equals(blueprint.blocks()) && saved.joints().equals(blueprint.joints())).isPresent())
            .findFirst();
        if (filed.isPresent()) {
            BuildSite site = sites.get(filed.get().id());
            if (site != null) {
                site.recheckRaised();
            }
            return;
        }
        if (ShipConstruction.completed(colony, level, source, blueprint, WorldPos.of(level, anchor).cell())) {
            return;
        }
        // A record keeps its cells as its realm has them: a ship's own cells, wherever the ship has gone.
        WorldPos at = WorldPos.of(level, anchor);
        Building building = new Building(UUID.randomUUID(), source, placedSettings(settings, blueprint), siteName(""),
            at, facing, blueprint.blocks().stream().map(block -> at.cell().offset(block.offset())).toList(),
            blueprint.assembly().map(drawing -> drawing.marks()).orElse(marks).moved(at.cell()), level.getGameTime());
        spend("");
        Building completed = Buildings.completed(colony, building);
        if (!settings.contains("autoDamageControl") || settings.getBoolean("autoDamageControl")) {
            Buildings.maintain(colony, level, blueprint, anchor, completed);
        }
        keep();
        playerId.map(server.getPlayerList()::getPlayer).ifPresent(player ->
            notifyBuilt(player, completed));
    }

    private void notifyBuilt(ServerPlayer player, Building building) {
        player.sendSystemMessage(Component.translatable("folkways.building.completed", building.name(),
            building.ledger().size(), building.problems().size()));
        if (building.anchor().realm() instanceof Realm.Frame(UUID ship) && moored(ship)) {
            player.sendSystemMessage(Component.translatable("folkways.building.moored", building.name()));
        }
        AutomaticMaintenance.find(colony, building.id()).ifPresent(status ->
            player.sendSystemMessage(status.message()));
        if (!building.problems().isEmpty()) {
            var message = Component.empty();
            for (String problem : building.problems().stream().limit(3).toList()) {
                if (!message.getSiblings().isEmpty()) {
                    message.append("; ");
                }
                message.append(problem.equals(BuildingScripts.SNAPSHOT_SIZE)
                    ? Component.translatable(problem) : Component.literal(problem));
            }
            player.sendSystemMessage(message);
        }
    }

    private void spend(String typed) {
        if (SiteNames.typed(typed).isEmpty()) {
            numbered++;
        }
    }

    private void keep() {
        CompoundTag saved = Writer.of()
            .blob(TAG_BOOK, book.save(server.registryAccess()))
            .integer(TAG_NUMBERED, numbered)
            .children("deferredGrowth", deferredGrowth.entrySet(), entry ->
                Writer.of().uuid("id", entry.getKey()).flag("maintenance", entry.getValue()).tag())
            .children("demolitionStates", demolitionStates.entrySet(), entry -> Writer.of()
                .uuid("id", entry.getKey()).children("cells", entry.getValue().entrySet(), cell -> Writer.of()
                    .blockPos("pos", cell.getKey()).blob("state", NbtUtils.writeBlockState(cell.getValue())).tag())
                .tag())
            .children("pausedDistricts", pausedDistricts, id -> Writer.of().uuid("id", id).tag())
            .children("moored", moored, id -> Writer.of().uuid("ship", id).tag())
            .children("carvingCaches", caches.entrySet(), entry -> Writer.of(entry.getValue().save())
                .uuid(TAG_ORDER, entry.getKey()).tag())
            .children(TAG_TEMPORARY, temporary.entrySet(), entry -> Writer.of(entry.getValue().save())
                .uuid(TAG_ORDER, entry.getKey())
                .flag(TAG_CANCELLED, cancelled.contains(entry.getKey()))
                .tag())
            .children(TAG_DRAFTED, drafted.values(), Drafted::save)
            .children(TAG_MET, metNow().entrySet(), entry -> Writer.of()
                .uuid(TAG_ORDER, entry.getKey())
                .intArray(TAG_CELLS, packed(entry.getValue()))
                .children("joints", joinedNow(entry.getKey()), joint -> Writer.of()
                    .blockPos("from", joint.from()).blockPos("to", joint.to()).tag())
                .tag())
            .tag();
        colony.keep(BuildContent.ID, saved);
    }

    // The cells each order has met, as the realm holds them: from its site while it has one, else as last kept.
    private Map<UUID, Set<BlockPos>> metNow() {
        Map<UUID, Set<BlockPos>> now = new LinkedHashMap<>(met);
        sites.forEach((order, site) -> now.put(order, site.met()));
        now.keySet().removeIf(order -> !filed(order));
        now.values().removeIf(Set::isEmpty);
        return now;
    }

    private Set<Joint> joinedNow(UUID order) {
        BuildSite site = sites.get(order);
        return site == null ? joined.getOrDefault(order, Set.of()) : site.joined();
    }

    private static int[] packed(Set<BlockPos> cells) {
        int[] packed = new int[cells.size() * 3];
        int at = 0;
        for (BlockPos cell : cells) {
            packed[at++] = cell.getX();
            packed[at++] = cell.getY();
            packed[at++] = cell.getZ();
        }
        return packed;
    }

    private static Set<BlockPos> cells(int[] packed) {
        Set<BlockPos> cells = new LinkedHashSet<>();
        for (int at = 0; at + 2 < packed.length; at += 3) {
            cells.add(new BlockPos(packed[at], packed[at + 1], packed[at + 2]));
        }
        return cells;
    }

    /** Files the blueprint as a site called what the player typed, or numbered when they typed nothing. */
    Optional<BlueprintBuildOrder> file(ServerLevel level, Blueprint blueprint, BlockPos anchor, String typed,
            Optional<UUID> playerId, String playerName) {
        Optional<BlueprintBuildOrder> filed = place(level, blueprint, anchor, siteName(typed), playerId, playerName);
        filed.ifPresent(order -> {
            spend(typed);
            keep();
        });
        return filed;
    }

    Optional<BlueprintBuildOrder> file(ServerLevel level, Blueprint blueprint, BlockPos anchor, String typed,
            Optional<UUID> playerId, String playerName, String source, Direction facing) {
        return file(level, blueprint, anchor, typed, playerId, playerName, source, facing, true);
    }

    Optional<BlueprintBuildOrder> file(ServerLevel level, Blueprint blueprint, BlockPos anchor, String typed,
            Optional<UUID> playerId, String playerName, String source, Direction facing, boolean autoDamageControl) {
        return place(level, blueprint, anchor, siteName(typed), playerId, playerName).map(order -> {
            book.maintaining(order.id(), autoDamageControl);
            BlueprintBuildOrder updated = book.source(order.id(), source, facing);
            spend(typed);
            keep();
            return updated;
        });
    }

    Optional<BlueprintBuildOrder> fileOnce(ServerLevel level, Blueprint blueprint, BlockPos anchor) {
        return fileOnce(level, blueprint, anchor, "");
    }

    Optional<BlueprintBuildOrder> fileOnce(ServerLevel level, Blueprint blueprint, BlockPos anchor, String source) {
        if (!blueprint.confirmed() || book.full()) {
            return Optional.empty();
        }
        book.singleUse(blueprint.id());
        book.addConfirmed(blueprint);
        Optional<BlueprintBuildOrder> filed = book.place(level, blueprint.id(), siteName(""), anchor,
            Optional.empty(), "", level.getGameTime());
        filed.ifPresent(order -> {
            if (!source.isEmpty()) {
                book.source(order.id(), source, Direction.NORTH);
            }
            spend("");
            keep();
        });
        return filed;
    }

    Optional<BlueprintBuildOrder> file(ServerLevel level, Blueprint blueprint, BlockPos anchor, String typed,
            Optional<UUID> playerId, String playerName, ResourceLocation pattern, Hint hint, CompoundTag settings,
            Direction facing, Optional<String> source, Marks marks) {
        Optional<BlueprintBuildOrder> filed = place(level, blueprint, anchor, siteName(typed), playerId, playerName);
        filed.ifPresent(order -> {
            drafted.put(order.id(), new Drafted(order.id(), pattern, hint, settings.copy(), facing, source, marks));
            book.maintaining(order.id(),
                !settings.contains("autoDamageControl") || settings.getBoolean("autoDamageControl"));
            spend(typed);
            keep();
        });
        return filed;
    }

    /** The order waits until every one of {@code after} is built or given up. */
    void follow(UUID order, Set<UUID> after) {
        if (!after.isEmpty()) {
            book.following(order, after);
            keep();
        }
    }

    void expectDemolition(UUID order, Map<BlockPos, BlockState> expected) {
        demolitionStates.put(order, Map.copyOf(expected));
        keep();
    }

    public static boolean deferForDemolition(Colony colony, ServerLevel level, UUID district, boolean maintenance) {
        return colony.service(BuildContent.ID, BuildPresence.class).map(presence -> {
            if (!presence.demolishing(level)) {
                return false;
            }
            presence.deferredGrowth.put(district, maintenance);
            presence.keep();
            return true;
        }).orElse(false);
    }

    private boolean demolishing(ServerLevel level) {
        return book.allBuildOrders().stream().anyMatch(order -> order.anchor().in(level)
            && order.source().startsWith("demolition:"));
    }

    // Whether an order for a drawing of that name is still out with its anchor inside the box.
    boolean openWithin(ServerLevel level, String name, BoundingBox box) {
        return book.allBuildOrders().stream().filter(order -> !cancelled.contains(order.id())
                && order.anchor().in(level) && box.isInside(order.anchor().block(level)))
            .anyMatch(order -> book.blueprint(order.blueprintId()).filter(drawing -> drawing.name().equals(name))
                .isPresent());
    }

    Set<Cell> districtOrders(UUID district) {
        return book.allBuildOrders().stream().filter(order -> !cancelled.contains(order.id())
                && order.source().equals("district:" + district) && drafted.containsKey(order.id()))
            .flatMap(order -> drafted.get(order.id()).marks().moved(order.anchor().cell()).cells()
                .getOrDefault("district:ground", List.of()).stream())
            .map(at -> new Cell(at.getX(), at.getZ()))
            .collect(java.util.stream.Collectors.toSet());
    }

    Set<Cell> districtOrders(ServerLevel level) {
        return districtOrderPositions(level).stream().map(at -> new Cell(at.getX(), at.getZ()))
            .collect(java.util.stream.Collectors.toSet());
    }

    Set<BlockPos> districtOrderPositions(ServerLevel level) {
        return book.allBuildOrders().stream().filter(order -> !cancelled.contains(order.id())
                && order.source().startsWith("district:") && order.anchor().in(level) && drafted.containsKey(order.id()))
            .flatMap(order -> drafted.get(order.id()).marks().moved(order.anchor().block(level)).cells()
                .getOrDefault("district:ground", List.of()).stream()).collect(java.util.stream.Collectors.toSet());
    }

    Optional<BlueprintBuildOrder> grow(ServerLevel level, UUID district, Rounds.Once.Drafted drawing,
            ResourceLocation pattern, Hint hint, CompoundTag settings, Direction facing, Marks marks,
            Set<UUID> after) {
        Blueprint blueprint = drawing.blueprint().confirm(level);
        BlueprintBuildOrder order = book.placeDistrict(blueprint, siteName(""),
            WorldPos.of(level, drawing.corner()), level.getGameTime());
        drafted.put(order.id(), new Drafted(order.id(), pattern, hint, settings, facing, Optional.empty(), marks));
        book.maintaining(order.id(),
            !settings.contains("autoDamageControl") || settings.getBoolean("autoDamageControl"));
        book.source(order.id(), "district:" + district, facing);
        BlueprintBuildOrder updated = book.following(order.id(), after);
        spend("");
        keep();
        return Optional.of(updated);
    }

    public static boolean districtPaused(Colony colony, UUID id) {
        return colony.service(BuildContent.ID, BuildPresence.class)
            .map(presence -> presence.pausedDistricts.contains(id)).orElse(false);
    }

    public static void pauseDistrict(Colony colony, UUID id, boolean pause) {
        colony.service(BuildContent.ID, BuildPresence.class).ifPresent(presence -> {
            if (pause) {
                presence.pausedDistricts.add(id);
                for (var order : presence.book.allBuildOrders()) {
                    if (!order.source().equals("district:" + id)) {
                        continue;
                    }
                    BuildSite site = presence.sites.remove(order.id());
                    if (site != null) {
                        presence.met.put(order.id(), site.met());
                        presence.joined.put(order.id(), site.metJoints());
                        site.close();
                    }
                    BuildSite opening = presence.opening.remove(order.id());
                    if (opening != null) {
                        opening.close();
                    }
                }
            } else {
                presence.pausedDistricts.remove(id);
            }
            presence.keep();
        });
    }

    public static Set<UUID> unstarted(Colony colony, Set<UUID> orders) {
        return colony.service(BuildContent.ID, BuildPresence.class).map(presence ->
            presence.book.allBuildOrders().stream().map(BlueprintBuildOrder::id).filter(orders::contains)
                .filter(id -> !presence.sites.containsKey(id) && !presence.met.containsKey(id))
                .collect(java.util.stream.Collectors.toSet())).orElse(Set.of());
    }

    public static Set<UUID> outstandingDistrictOrders(Colony colony, Set<UUID> orders) {
        return colony.service(BuildContent.ID, BuildPresence.class).map(presence -> orders.stream()
            .filter(presence::filed).filter(id -> !presence.cancelled.contains(id))
            .collect(java.util.stream.Collectors.toSet())).orElse(Set.of());
    }

    public static void cancelDistrictOrders(Colony colony, Set<UUID> orders) {
        colony.service(BuildContent.ID, BuildPresence.class).ifPresent(presence -> {
            for (UUID id : orders) {
                presence.cancelOrder(id);
            }
        });
    }

    public static void clearDeferredGrowth(Colony colony, UUID district) {
        colony.service(BuildContent.ID, BuildPresence.class).ifPresent(presence -> {
            if (presence.deferredGrowth.remove(district) != null) {
                presence.keep();
            }
        });
    }

    public static void cancelUnstarted(Colony colony, Set<UUID> orders) {
        colony.service(BuildContent.ID, BuildPresence.class).ifPresent(presence -> {
            for (UUID id : orders) {
                if (!presence.sites.containsKey(id) && !presence.met.containsKey(id)) {
                    presence.cancelOrder(id);
                }
            }
        });
    }

    boolean waitingForDependency(UUID order) {
        return book.allBuildOrders().stream().filter(candidate -> candidate.id().equals(order))
            .anyMatch(candidate -> candidate.after().stream().anyMatch(this::filed));
    }

    private boolean districtPlanning(BlueprintBuildOrder order) {
        return order.source().startsWith("district:")
            && generations.containsKey(UUID.fromString(order.source().substring("district:".length())));
    }

    private boolean districtAccess(ServerLevel level, BlueprintBuildOrder order) {
        if (!order.source().startsWith("district:")) {
            return true;
        }
        Drafted drawing = drafted.get(order.id());
        return drawing == null || drawing.marks().moved(order.anchor().block(level)).cells()
            .getOrDefault("district:start", List.of()).stream().allMatch(at -> DistrictReach.walkable(level, colony, at));
    }

    private Optional<BlueprintBuildOrder> place(ServerLevel level, Blueprint blueprint, BlockPos anchor, String name,
            Optional<UUID> playerId, String playerName) {
        book.add(level, blueprint);
        return book.place(level, blueprint.id(), name, anchor, playerId, playerName, level.getGameTime());
    }

    // An order called off keeps its site only to take down what scaffolding it left; its work is withdrawn now.
    private void cancel(UUID order) {
        refund(order);
        cancelled.add(order);
        Districts.unfile(colony, order);
        BuildSite staged = opening.remove(order);
        if (staged != null) {
            staged.close();
        }
        scaffoldsOf(order);
        met.remove(order);
        joined.remove(order);
        BuildSite site = sites.remove(order);
        if (site != null) {
            site.close();
        }
    }

    public void tick(MinecraftServer server) {
        FacilityDeclarations.refresh(colony, server);
        Buildings.retryMaintenance(colony, server);
        // Sable keeps no joint across a reload: a moored ship is held again whenever it is loaded.
        moored.forEach(ship -> Shipyards.moor(server, ship));
        settle(server);
        Buildings.survey(colony, server);
        if (tallying.due(server)) {
            tally(server);
            unmoorForsaken();
        }
        if (unkept) {
            unkept = false;
            keep();
        }
    }

    /**
     * Brings every order up to what has been heard: a site opened, and its work asked for, for an order that has
     * none yet; what each site heard taken in; an order whose every cell is met finished. Nothing
     * here looks at an order's cells again unless something was heard of them.
     */
    void settle(MinecraftServer server) {
        Set<UUID> standing = new HashSet<>();
        boolean opened = false;
        for (ColonyView view : colony.views(server)) {
            ServerLevel level = view.level();
            for (BlueprintBuildOrder order : List.copyOf(book.allBuildOrders())) {
                if (!order.anchor().in(level)) {
                    continue;
                }
                standing.add(order.id());
                BuildSite site = sites.get(order.id());
                if (!cancelled.contains(order.id()) && order.source().startsWith("district:")
                        && pausedDistricts.contains(UUID.fromString(order.source().substring("district:".length())))) {
                    continue;
                }
                if (site == null) {
                    if (!cancelled.contains(order.id()) && (order.after().stream().anyMatch(this::filed)
                            || districtPlanning(order) || !districtAccess(level, order))) {
                        continue;
                    }
                    // Planning an order is the one sizeable thing done here: one a tick, so a load with many
                    // orders standing spreads them out.
                    if (opened) {
                        continue;
                    }
                    opened = true;
                    site = open(level, order);
                    if (site == null) {
                        continue;
                    }
                    opened = true;
                }
                if (site.tick(level)) {
                    untallied.add(order.id());
                    unkept = true;
                }
                if (site.complete()) {
                    finish(order.id());
                }
            }
        }
        for (ColonyView view : colony.views(server)) {
            ServerLevel level = view.level();
            if (!demolishing(level)) {
                for (var district : Districts.all(colony)) {
                    if (district.dimension().equals(level.dimension().location())
                            && deferredGrowth.containsKey(district.id())) {
                        deferredGrowth.remove(district.id());
                        keep();
                        DistrictGrowth.generate(level, colony, district, district.print(), district.maintenance(), reason -> {});
                    }
                }
            }
        }
        for (UUID order : List.copyOf(sites.keySet())) {
            if (!standing.contains(order) && !filed(order)) {
                retire(order);
            }
        }
    }

    // An order is planned once, so only when all the ground it covers is loaded: planned before, the cells not yet
    // loaded would stay refused for good. Until then it is tried again each tick.
    @Nullable
    private BuildSite open(ServerLevel level, BlueprintBuildOrder order) {
        if (!cancelled.contains(order.id()) && level.getGameTime() < payloadRetryAt.getOrDefault(order.id(), 0L)) {
            return null;
        }
        try {
            Blueprint source = book.blueprint(order.blueprintId()).orElse(null);
            if (source != null && !cancelled.contains(order.id())) {
                Preparation preparation = preparing.get(order.blueprintId());
                if (preparation == null || preparation.source() != source) {
                    preparation = new Preparation(source, source.prepare());
                    preparing.put(order.blueprintId(), preparation);
                }
                var future = preparation.future();
                if (!future.isDone()) {
                    return null;
                }
                try {
                    Blueprint ready = future.join();
                    book.prepared(source, ready);
                    preparing.put(order.blueprintId(), new Preparation(ready,
                        CompletableFuture.completedFuture(ready)));
                } catch (CompletionException failed) {
                    if (failed.getCause() instanceof StructureCompat.Failure invalid) {
                        throw invalid;
                    }
                    throw StructureCompat.invalid();
                }
            }
            BuildSite opened = openCompatible(level, order);
            payloadFailures.remove(order.id());
            payloadRetryAt.remove(order.id());
            return opened;
        } catch (StructureCompat.Failure failed) {
            BuildSite staged = opening.remove(order.id());
            if (staged != null) {
                staged.close();
            }
            preparing.remove(order.blueprintId());
            BuildSite partial = sites.remove(order.id());
            if (partial != null) {
                partial.close();
            }
            untallied.remove(order.id());
            owed.remove(order.id());
            payloadFailures.put(order.id(), failed.component());
            payloadRetryAt.put(order.id(), level.getGameTime() + RETRY_TICKS);
            return null;
        }
    }

    @Nullable
    private BuildSite openCompatible(ServerLevel level, BlueprintBuildOrder order) {
        try (var processing = StructureCompat.processing()) {
            BuildSite site = opening.get(order.id());
            if (site == null) {
                Optional<Blueprint> drawing = cancelled.contains(order.id())
                    ? Optional.empty() : book.confirmTarget(level, order.blueprintId());
                BuildTarget target = cancelled.contains(order.id()) || drawing.isEmpty()
                    ? new BuildTarget(order.anchor().realm(), Map.of())
                    : BuildTarget.of(order, drawing.get()).in(level);
                if (!loaded(level, target)) {
                    return null;
                }
                site = new BuildSite(order.id(), asks, target, scaffoldsOf(order.id()));
                var districtDrawing = drafted.get(order.id());
                if (districtDrawing != null) {
                    districtDrawing.marks().moved(order.anchor().block(level)).cells()
                        .getOrDefault("district:access", List.of()).stream().findFirst().ifPresent(site::accessFrom);
                }
                // Single-use all-air drawings are explicit Groundwork Clear orders.
                if (drawing.isPresent() && book.isSingleUse(order.blueprintId())) {
                    Blueprint blueprint = drawing.get();
                    if (blueprint.unloaded().isEmpty() && blueprint.blocks().stream().allMatch(block ->
                            block.state().isAir())) {
                        BlockPos anchor = order.anchor().block(level);
                        site.demolition(blueprint.blocks().stream().map(block -> anchor.offset(block.offset()))
                            .collect(java.util.stream.Collectors.toUnmodifiableSet()));
                    }
                }
                site.expectDemolition(demolitionStates.getOrDefault(order.id(), Map.of()));
                site.cache = cacheOf(order.id());
                site.begin(level, met.getOrDefault(order.id(), Set.of()), joined.getOrDefault(order.id(), Set.of()));
                opening.put(order.id(), site);
            }
            if (!loaded(level, site.target())) {
                return null;
            }
            // Small orders finish in this call; large ones retain their staged opener for the next tick.
            long until = System.nanoTime() + 8_000_000L;
            while (!site.advanceStart(level)) {
                if (System.nanoTime() >= until) {
                    return null;
                }
            }
            opening.remove(order.id());
            sites.put(order.id(), site);
            untallied.add(order.id());
            tallyOne(level, order, site);
            return site;
        }
    }

    private static boolean loaded(ServerLevel level, BuildTarget target) {
        Set<Long> chunks = new HashSet<>();
        for (BlockPos cell : target.cells().keySet()) {
            if (chunks.add(ChunkPos.asLong(cell)) && !level.hasChunkAt(cell)) {
                return false;
            }
        }
        return true;
    }

    // The board's reading of each order its residents have been at lately: how far along, and what it still owes.
    private void tally(MinecraftServer server) {
        if (untallied.isEmpty()) {
            return;
        }
        for (ColonyView view : colony.views(server)) {
            for (BlueprintBuildOrder order : book.allBuildOrders()) {
                BuildSite site = sites.get(order.id());
                if (site != null && untallied.contains(order.id()) && order.anchor().in(view.level())) {
                    tallyOne(view.level(), order, site);
                }
            }
        }
        untallied.clear();
    }

    private void tallyOne(ServerLevel level, BlueprintBuildOrder order, BuildSite site) {
        Optional<Blueprint> drawing = book.blueprint(order.blueprintId());
        site.progress(BuildOrderView.of(order.id(), site.target(), site.metCells(), site.metJoints()));
        if (cancelled.contains(order.id()) || drawing.isEmpty()) {
            owed.remove(order.id());
        } else {
            owed.put(order.id(), site.owed());
        }
    }

    private TemporaryScaffolds scaffoldsOf(UUID order) {
        return temporary.computeIfAbsent(order, id -> {
            TemporaryScaffolds scaffolds = new TemporaryScaffolds(() -> {
                keep();
                BuildSite site = sites.get(order);
                if (site != null) {
                    site.scaffoldsChanged();
                }
            });
            scaffolds.observe(server);
            return scaffolds;
        });
    }

    boolean openOrder(UUID order) {
        return filed(order) && !cancelled.contains(order);
    }

    boolean filed(UUID order) {
        return book.allBuildOrders().stream().anyMatch(found -> found.id().equals(order));
    }

    // The pieces of an order's work still out; read by the game tests.
    List<BuildSite.Piece> pieces(UUID order) {
        BuildSite site = sites.get(order);
        return site == null ? List.of() : site.pieces();
    }

    // The site an order is built by, once it has one; read by the game tests.
    Optional<BuildSite> site(UUID order) {
        return Optional.ofNullable(sites.get(order));
    }

    private Carving.Cache cacheOf(UUID order) {
        return caches.computeIfAbsent(order, id -> new Carving.Cache(() -> unkept = true));
    }

    private void refund(UUID order) {
        Carving.Cache cache = caches.get(order);
        if (cache == null) {
            return;
        }
        BlueprintBuildOrder filed = book.allBuildOrders().stream().filter(one -> one.id().equals(order))
            .findFirst().orElse(null);
        if (filed == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (!filed.anchor().in(level)) {
                continue;
            }
            BlockPos at = filed.anchor().block(level);
            level.getChunk(at);
            for (var amount : cache.drain()) {
                long left = amount.count();
                while (left > 0) {
                    ItemStack stack = Goods.display(amount.spec());
                    int count = (int) Math.min(left, stack.getMaxStackSize());
                    stack.setCount(count);
                    ItemEntity drop = new ItemEntity(level, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, stack);
                    // What the site kept goes back to the stores the way anything a resident spilled does.
                    if (level.addFreshEntity(drop)) {
                        LooseGoods.left(colony.id(), drop);
                    }
                    left -= count;
                }
            }
            caches.remove(order);
            return;
        }
    }

    private void finish(UUID order) {
        book.allBuildOrders().stream().filter(filed -> filed.id().equals(order)).findFirst()
            .filter(filed -> !cancelled.contains(order)
                && (!book.isSingleUse(filed.blueprintId()) || drafted.containsKey(order)
                    || filed.source().startsWith(ShipConstruction.EDIT)))
            .ifPresent(filed -> {
                if (filed.source().startsWith(ShipConstruction.EDIT)) {
                    book.blueprint(filed.blueprintId()).ifPresent(blueprint -> ShipConstruction.completed(colony,
                        filed.anchor().level(server).orElseThrow(), filed.source(), blueprint, filed.anchor().cell()));
                    return;
                }
                Drafted recipe = drafted.get(order);
                CompoundTag settings = recipe == null ? new CompoundTag() : recipe.settings();
                CompoundTag placed = book.blueprint(filed.blueprintId())
                    .map(blueprint -> placedSettings(settings, blueprint)).orElse(settings);
                Building building = new Building(order,
                    recipe == null ? filed.source() : "pattern:" + recipe.pattern(), placed, filed.name(), filed.anchor(),
                    recipe == null ? filed.facing() : recipe.facing(), List.copyOf(sites.get(order).met()),
                    recipe == null ? book.blueprint(filed.blueprintId()).flatMap(Blueprint::assembly)
                        .map(drawing -> drawing.marks().moved(filed.anchor().cell())).orElse(Marks.EMPTY)
                        : recipe.marks().moved(filed.anchor().cell()),
                    filed.anchor().level(server).orElseThrow().getGameTime());
                Building completed = Buildings.completed(colony, building,
                    recipe == null ? Optional.empty() : recipe.source());
                if (filed.autoDamageControl()) {
                    filed.anchor().level(server).ifPresent(level -> book.blueprint(filed.blueprintId())
                        .ifPresent(blueprint -> Buildings.maintain(colony, level, blueprint,
                            filed.anchor().block(level), completed, true)));
                }
                filed.playerId().map(server.getPlayerList()::getPlayer).ifPresent(player ->
                    notifyBuilt(player, completed));
            });
        refund(order);
        TemporaryScaffolds scaffolds = temporary.remove(order);
        if (scaffolds != null) {
            scaffolds.close();
        }
        cancelled.remove(order);
        book.removeBuildOrder(order);
        retire(order);
        keep();
    }

    private void retire(UUID order) {
        if (Buildings.all(colony).stream().noneMatch(building -> building.id().equals(order))) {
            Districts.unfile(colony, order);
        }
        BuildSite staged = opening.remove(order);
        if (staged != null) {
            staged.close();
        }
        boolean expected = demolitionStates.remove(order) != null;
        payloadFailures.remove(order);
        payloadRetryAt.remove(order);
        owed.remove(order);
        met.remove(order);
        joined.remove(order);
        untallied.remove(order);
        if (drafted.remove(order) != null || expected) {
            keep();
        }
        BuildSite site = sites.remove(order);
        if (site != null) {
            site.close();
        }
    }

    public void closed(Closing why) {
        temporary.values().forEach(TemporaryScaffolds::close);
        Buildings.unload(colony, server);
        FacilityDeclarations.unload(colony, server);
        opening.values().forEach(BuildSite::forget);
        opening.clear();
        preparing.clear();
        sites.values().forEach(BuildSite::forget);
        sites.clear();
    }

    @Override
    public List<Ghost> ghosts(ColonyView view) {
        return ghosts(view, 2048, BlockPos.ZERO);
    }

    @Override
    public List<Ghost> ghosts(ColonyView view, int most, BlockPos near) {
        ServerLevel level = view.level();
        List<Ghost> owed = new ArrayList<>();
        int payloadBytes = 256 * 1024;
        try (var processing = StructureCompat.processing()) {
            for (BlueprintBuildOrder order : book.allBuildOrders()) {
                if (owed.size() >= most) {
                    break;
                }
                if (cancelled.contains(order.id()) || !order.anchor().in(level)) {
                    continue;
                }
                BuildSite site = sites.get(order.id());
                if (site != null) {
                    Drafted recipe = drafted.get(order.id());
                    if (recipe != null && recipe.canPreview()) {
                        owed.addAll(BuildOrderView.recipePending(level, site.target(), site.metCells(),
                            site.metJoints(), most - owed.size(), near, order.id()));
                        continue;
                    }
                    var nearby = BuildOrderView.pending(level, site.target(), site.metCells(), site.metJoints(),
                        most - owed.size(), near, payloadBytes);
                    for (Ghost ghost : nearby) {
                        payloadBytes -= ghost.payload().bytes();
                    }
                    owed.addAll(nearby);
                }
            }
        } catch (StructureCompat.Failure limited) {
            // A preview never restarts the budget to finish farther-away orders.
        }
        return List.copyOf(owed);
    }

    @Override
    public List<Ghost> payloadGhosts(ColonyView view, Set<UUID> orders, int most, BlockPos near) {
        List<Ghost> ghosts = new ArrayList<>();
        int bytes = StructurePayload.MAX_PREVIEW_BYTES;
        try (var processing = StructureCompat.processing()) {
            for (BlueprintBuildOrder order : book.allBuildOrders()) {
                BuildSite site = sites.get(order.id());
                Drafted recipe = drafted.get(order.id());
                if (!orders.contains(order.id()) || recipe == null || !recipe.canPreview()
                        || cancelled.contains(order.id()) || site == null
                        || !order.anchor().in(view.level()) || ghosts.size() >= most) {
                    continue;
                }
                var nearby = BuildOrderView.pending(view.level(), site.target(), site.metCells(), site.metJoints(),
                    most - ghosts.size(), near, bytes);
                for (Ghost ghost : nearby) {
                    bytes -= ghost.payload().bytes();
                }
                ghosts.addAll(nearby);
            }
        } catch (StructureCompat.Failure limited) {
            // Keep the same payload and processing budget as the ordinary preview.
        }
        return List.copyOf(ghosts);
    }

    @Override
    public List<CompoundTag> previewRecipes(ColonyView view) {
        return book.allBuildOrders().stream()
            .filter(order -> !cancelled.contains(order.id()) && order.anchor().in(view.level()))
            .map(order -> drafted.get(order.id()))
            .filter(recipe -> recipe != null && recipe.canPreview())
            .map(Drafted::save).toList();
    }

    @Override
    public List<Placard> placards(ColonyView view) {
        ServerLevel level = view.level();
        List<Placard> placards = new ArrayList<>();
        for (BlueprintBuildOrder order : book.allBuildOrders()) {
            if (cancelled.contains(order.id()) || !order.anchor().in(level)) {
                continue;
            }
            BuildSite site = sites.get(order.id());
            Optional<BuildOrderView> seen = site == null ? Optional.empty() : site.progress();
            Drafted drawn = drafted.get(order.id());
            Optional<Placard.Outline> outline = drawn != null
                ? Optional.of(BuildPlacards.outline(drawn.hint()))
                : seen.map(seenView -> new Placard.Outline.Box(seenView.min(), seenView.max()));
            if (outline.isEmpty()) {
                continue;
            }
            placards.add(
                new Placard(
                order.id(),
                outline.get(),
                BuildPlacards.building(
                Line.literal(order.name()),
                seen,
                owed.getOrDefault(order.id(), Map.of()),
                level.registryAccess())));
        }
        // Each ship the colony has modules on carries a card of what its modules lack.
        return List.copyOf(placards);
    }

    List<Set<BlockPos>> excavations(ServerLevel level) {
        return book.allBuildOrders().stream()
            .filter(order -> !cancelled.contains(order.id()) && order.anchor().in(level))
            .flatMap(order -> book.blueprint(order.blueprintId()).stream().map(drawing -> drawing.blocks().stream()
                .filter(block -> block.state().isAir())
                .map(block -> order.anchor().block(level).offset(block.offset()))
                .collect(java.util.stream.Collectors.toSet())))
            .filter(cells -> !cells.isEmpty()).toList();
    }

    List<Commissioning.Order> orders() {
        return book.allBuildOrders().stream().map(order -> {
            Drafted drawing = drafted.get(order.id());
            List<BlockPos> marks = drawing == null ? List.of() : switch (drawing.hint()) {
                case Hint.Zone zone -> List.of(zone.min(), zone.max());
                case Hint.Path path -> path.points();
            };
            String pattern = drawing == null ? "blueprint"
                : drawing.source().isPresent() ? "inline" : drawing.pattern().toString();
            Optional<Commissioning.Progress> progress = Optional.ofNullable(sites.get(order.id()))
                .flatMap(BuildSite::progress).map(view -> new Commissioning.Progress(view.placed(), view.total()));
            return new Commissioning.Order(order.id(), order.name(), order.anchor(), pattern, marks,
                drawing != null && drawing.hint() instanceof Hint.Path, cancelled.contains(order.id()), progress);
        }).toList();
    }

    boolean cancelOrder(UUID id) {
        if (!filed(id) || cancelled.contains(id)) {
            return false;
        }
        cancel(id);
        keep();
        return true;
    }

    Optional<OrderFacility> operation(UUID id) {
        return book.allBuildOrders().stream().filter(order -> order.id().equals(id))
            .findFirst().map(OrderFacility::new).or(() -> AutomaticMaintenance.find(colony, id)
                .filter(AutomaticMaintenance.Status::orderCard).map(OrderFacility::new));
    }

    List<OrderFacility> operations() {
        return java.util.stream.Stream.concat(book.allBuildOrders().stream().map(OrderFacility::new),
            AutomaticMaintenance.all(colony).stream().filter(AutomaticMaintenance.Status::orderCard)
                .map(OrderFacility::new)).toList();
    }

    final class OrderFacility implements ListedFacility {

        @Override
        public ResourceLocation kind() {
            return BuildContent.ID;
        }
        static final String CANCEL = "cancel";
        static final String ACKNOWLEDGE = "acknowledge";
        private final UUID id;
        private final WorldPos anchor;
        private final String name;

        OrderFacility(BlueprintBuildOrder order) {
            this(order.id(), order.anchor(), order.name());
        }

        OrderFacility(AutomaticMaintenance.Status status) {
            this(status.id(), status.anchor(), status.name());
        }

        private OrderFacility(UUID id, WorldPos anchor, String name) {
            this.id = id;
            this.anchor = anchor;
            this.name = name;
        }

        @Override
        public UUID id() {
            return id;
        }

        @Override
        public WorldPos site() {
            return anchor;
        }

        @Override
        public boolean covers(ServerLevel level, WorldPos pos) {
            BuildSite site = sites.get(id());
            return site().equals(pos) || site != null && site.target().realm().equals(pos.realm())
                && site.target().in(level).cells().containsKey(pos.block(level));
        }

        @Override
        public Component title() {
            return Component.literal(name);
        }

        @Override
        public Optional<ResourceLocation> icon() {
            return Optional.of(ResourceLocation.withDefaultNamespace("bricks"));
        }

        @Override
        public Card card() {
            if (AutomaticMaintenance.find(colony, id()).filter(AutomaticMaintenance.Status::orderCard).isPresent()) {
                return new Card(List.of(new Card.Element.Lines(),
                    new Card.Element.Button(ACKNOWLEDGE, Optional.of(ResourceLocation.withDefaultNamespace("paper")),
                        Map.of(), Optional.of(new Card.Label("folkways.action.close", true)))),
                    List.of(), List.of(), Card.Places.ON_TOP);
            }
            if (cancelled.contains(id())) {
                return ListedFacility.super.card();
            }
            return new Card(List.of(new Card.Element.Lines(),
                new Card.Element.Button(CANCEL, Optional.of(ResourceLocation.withDefaultNamespace("barrier")),
                    Map.of(), Optional.of(new Card.Label("folkways.action.cancel", true)))),
                List.of(), List.of(), Card.Places.ON_TOP);
        }

        @Override
        public List<Line> lines(ServerLevel level, Map<String, Value> readings) {
            var warning = AutomaticMaintenance.find(colony, id()).filter(AutomaticMaintenance.Status::orderCard);
            if (warning.isPresent()) {
                return List.of(Line.text(warning.get().message()));
            }
            if (cancelled.contains(id())) {
                return List.of(Line.text(Component.translatable("folkways.page.build.cleanup")));
            }
            List<Line> lines = new ArrayList<>();
            BuildSite site = sites.get(id());
            Optional<BuildOrderView> progress = site == null ? Optional.empty() : site.progress();
            lines.add(Line.text(progress.<Component>map(seen -> Component.translatable("folkways.page.build.progress",
                seen.placed(), seen.total())).orElseGet(() -> Component.translatable("folkways.page.build.unseen"))));
            Component payloadFailure = payloadFailures.get(id());
            if (payloadFailure != null) {
                lines.add(Line.text(payloadFailure));
            }
            if (site != null && !site.refusals().isEmpty()) {
                Map<BuildRefusal, Integer> counts = new LinkedHashMap<>();
                site.refusals().values().forEach(why -> counts.merge(why, 1, Integer::sum));
                counts.forEach((why, count) -> lines.add(Line.blocked(new Notice(why.translationKey(), List.of()),
                    Sentence.of(Sentence.glyph("refuses"), Sentence.word(Notice.count(count)),
                        Sentence.word(new Notice(why.translationKey(), List.of()))))));
            }
            Map<ItemSpec, Long> missing = owed.getOrDefault(id(), Map.of());
            if (!missing.isEmpty()) {
                lines.add(Line.told(BuildPlacards.needs(missing, TOLD_WARES, level.registryAccess())));
            }
            return List.copyOf(lines);
        }

        @Override
        public List<DefinedFacilities.Problem> run(ServerPlayer by, String routine, Map<String, Value> arguments) {
            if (routine.equals(ACKNOWLEDGE) && AutomaticMaintenance.dismiss(colony, id())) {
                return List.of();
            }
            if (!routine.equals(CANCEL)) {
                return ListedFacility.super.run(by, routine, arguments);
            }
            if (!cancelOrder(id())) {
                return List.of(new DefinedFacilities.Problem("routine", BuildRefusal.NO_SUCH_ORDER.translationKey(),
                    ""));
            }
            return List.of();
        }
    }
}
