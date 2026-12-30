package io.github.izakyl.folkways.core.command.client;

import io.github.izakyl.folkways.core.base.GameBounds;
import io.github.izakyl.folkways.core.base.client.ClientFrames;
import io.github.izakyl.folkways.core.card.api.Card;
import io.github.izakyl.folkways.core.card.client.ClientCards;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.command.combat.net.ClientUnits;
import io.github.izakyl.folkways.core.command.combat.net.CombatControlPacket;
import io.github.izakyl.folkways.core.command.combat.net.CombatPackets;
import io.github.izakyl.folkways.core.command.combat.net.CombatWaypointReply;
import io.github.izakyl.folkways.core.facility.api.Operating;
import io.github.izakyl.folkways.core.command.combat.net.UnitSnapshot;
import io.github.izakyl.folkways.core.command.combat.ui.CombatContent;
import io.github.izakyl.folkways.core.front.api.ui.Cue;
import io.github.izakyl.folkways.core.front.api.ui.Dock;
import io.github.izakyl.folkways.core.front.api.ui.ModeOverlays;
import io.github.izakyl.folkways.core.front.api.ui.OverheadTools;
import io.github.izakyl.folkways.core.front.client.ControlMenus;
import io.github.izakyl.folkways.core.front.client.KeyHints;
import io.github.izakyl.folkways.core.front.client.Overhead;
import io.github.izakyl.folkways.core.front.client.OverlayShapes;
import io.github.izakyl.folkways.core.colony.charter.CurrentColony;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.facility.api.FacilityExtent;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Pointer feedback is local; selection, shortcut membership and every waypoint are server-authoritative. */
final class CombatController implements OverheadTools.Handler, UnitWindow.Host {
    private static final int SELECTED = 0xFF8FEAC3;
    private static final int DRAFT = 0xFFFFDC7A;
    private static final int PATH = 0xFFFF776E;
    private static final int RING_STEPS = 72;
    private static final int CLOSE_RADIUS = 12;
    private static final int MAX_ROUTE_SEGMENTS = 512;
    /** Between the group dock and the command card beside it. */
    private static final int DOCK_CLEARANCE = 4;
    /** How far right the command card must leave room for the dock to stand beside it: a few group cells. */
    private static final int DOCK_ROOM = 100;
    /** The dock keeps this far from the bottom it stands on. */
    private static final int DOCK_MARGIN = 6;
    private static final long FAILURE_DURATION_MS = 3000;
    private final CombatCards cards = new CombatCards();
    private final LinkedHashSet<UUID> selected = new LinkedHashSet<>();
    // The server selection contains both resident and vehicle UUIDs.
    private final LinkedHashSet<UUID> vehicles = new LinkedHashSet<>();
    private final UnitWindow window = new UnitWindow(this);
    private static final Map<UUID, Entity> SEEN = new HashMap<>();
    private int unitsIn;
    private final Map<Integer, List<UUID>> shortcuts = new HashMap<>();
    private final PlayerWalk playerWalk = new PlayerWalk();
    private boolean playerSelected;
    private boolean recallingPlayer;
    private final Map<UUID, LivingEntity> residents = new LinkedHashMap<>();
    private final List<WorldPos> route = new ArrayList<>();
    private Context context;
    private int requestIn;
    private int heartbeatIn;
    private long controlRevision = -1, routeRevision = -1;
    private int cycleStart = -1;
    private boolean routeOpen;
    private boolean routeAttackMove;
    private UUID routeCommandId;
    // What a plain right-click on ground does, set by right-clicking the card's Move or Attack button.
    private boolean attackMoveMode;
    private Command armed = Command.NONE;
    private FacilityPick facilityPick;

    private record FacilityPick(UUID facility, int index, Card.Element.Target target) {
    }
    // A box pick's first corner, once clicked; the second click completes the box.
    private BlockPos boxCorner;
    private PendingRoute pendingReplacement;
    private boolean dragging;
    private boolean additiveSelection;
    private double startX, startY, endX, endY;
    private WorldPos moveMarker;
    private long markerUntil;
    private Component failureMessage;
    private long failureUntil;

    private record Context(UUID player, UUID colony, Realm realm) {
    }

    /** A command button waiting for a target in the world. */
    enum Command {
        NONE,
        MOVE,
        ATTACK,
        BOARD,
        LOOT,
        FOLLOW
    }

    /** Input-only route context while a replacement is waiting for its authoritative reply. */
    private static final class PendingRoute {
        final boolean attackMove;
        final CombatWaypointReply.Intent initialIntent;
        final List<WorldPos> points = new ArrayList<>();
        final ArrayDeque<WorldPos> additions = new ArrayDeque<>();
        int cycleStart = -1;
        long initialRequest;
        long additionRequest;
        boolean awaitingInitialAck = true;
        boolean awaitingAdditionAck;

        PendingRoute(
            WorldPos first,
            boolean attackMove,
            CombatWaypointReply.Intent initialIntent,
            long initialRequest) {
            this.points.add(first);
            this.attackMove = attackMove;
            this.initialIntent = initialIntent;
            this.initialRequest = initialRequest;
        }
    }

    private boolean active() {
        return Overhead.activeScreen()
            && OverheadTools.selected().filter(tool -> tool.id().equals(CombatContent.ID)).isPresent();
    }

    void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || minecraft.getConnection() == null) {
            reset();
            return;
        }
        Context now =
            CurrentColony.id(minecraft.player)
            .map(
            colony ->
                new Context(
                    minecraft.player.getUUID(),
                    colony,
                    WorldSpaces.at(minecraft.player).realm()))
            .orElse(null);
        if (!Objects.equals(context, now)) {
            reset();
            context = now;
        }
        if (context == null) {
            return;
        }
        synchronizeControl();
        boolean retained = !selected.isEmpty() || !vehicles.isEmpty() || shortcuts.values().stream().anyMatch(group -> !group.isEmpty());
        if (!active()) {
            if (retained && heartbeatIn-- <= 0) {
                CombatPackets.heartbeat();
                heartbeatIn = 40;
            }
            refreshResidents(minecraft);
            window.tick();
            return;
        }
        if (requestIn-- <= 0) {
            CombatPackets.requestRoster();
            requestIn = 20;
        }
        if (unitsIn-- <= 0) {
            ClientUnits.refresh(context.colony());
            unitsIn = 20;
        }
        see(minecraft);
        window.tick();
        if (retained && heartbeatIn-- <= 0) {
            CombatPackets.heartbeat();
            heartbeatIn = 40;
        }
        refreshResidents(minecraft);
        synchronizeRoute();
    }

    private void refreshResidents(Minecraft minecraft) {
        residents.clear();
        if (!rosterReady()) {
            return;
        }
        Set<UUID> roster = CombatPackets.roster();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof LivingEntity resident
                && resident.isAlive()
                && !resident.isRemoved()
                && roster.contains(resident.getUUID())) {
                residents.put(resident.getUUID(), resident);
                SEEN.putIfAbsent(resident.getUUID(), resident);
            }
        }
    }

    /** Client bodies of every listed unit, crew member and squad member, for faces and world picking. */
    private void see(Minecraft minecraft) {
        SEEN.clear();
        Set<UUID> wanted = new HashSet<>();
        for (UnitSnapshot.Unit unit : ClientUnits.units()) {
            wanted.add(unit.id());
            wanted.addAll(unit.members());
            unit.seats().forEach(seat -> seat.occupant().ifPresent(wanted::add));
        }
        if (!wanted.isEmpty()) {
            for (Entity entity : minecraft.level.entitiesForRendering()) {
                if (wanted.contains(entity.getUUID()) && entity.isAlive() && !entity.isRemoved()) {
                    SEEN.put(entity.getUUID(), entity);
                }
            }
        }
        if (ClientUnits.snapshot().isPresent()) {
            vehicles.removeIf(id -> unit(id).filter(unit -> unit.kind() == UnitSnapshot.Kind.VEHICLE).isEmpty());
        }
    }

    static Entity seen(UUID id) {
        return SEEN.get(id);
    }

    /** Whether the client already shows this body riding that vehicle, ahead of the next unit snapshot. */
    static boolean riding(UUID resident, UUID vehicle) {
        Entity body = SEEN.get(resident);
        return body != null && body.getVehicle() != null && body.getVehicle().getUUID().equals(vehicle);
    }

    static Map<UUID, UUID> aboard(Set<UUID> residents) {
        Map<UUID, UUID> result = new HashMap<>();
        for (UUID id : residents) {
            Entity body = SEEN.get(id);
            if (body != null && body.getVehicle() != null) {
                result.put(id, body.getVehicle().getUUID());
            }
        }
        return result;
    }

    private static Optional<UnitSnapshot.Unit> unit(UUID id) {
        return ClientUnits.unit(id);
    }

    @Override
    public Optional<UnitSnapshot.Unit> focus() {
        if (!active() || context == null) {
            return Optional.empty();
        }
        if (vehicles.size() == 1 && selected.isEmpty()) {
            return unit(vehicles.iterator().next());
        }
        if (vehicles.isEmpty() && !selected.isEmpty()) {
            return ClientUnits.units().stream()
                .filter(unit -> unit.kind() == UnitSnapshot.Kind.SQUAD && unit.members().containsAll(selected))
                .findFirst();
        }
        return Optional.empty();
    }

    @Override
    public void failed(Component reason) {
        if (active()) {
            failureMessage = reason;
            failureUntil = Util.getMillis() + FAILURE_DURATION_MS;
        }
    }

    @Override
    public void selectResidents(Set<UUID> residents) {
        if (ready()) {
            vehicles.clear();
            replaceSelection(residents);
        }
    }

    @Override
    public Set<UUID> selectedResidents() {
        // The card belongs to the RTS tool: another book tool keeps the selection but not its card.
        return active() ? Set.copyOf(selected) : Set.of();
    }

    @Override
    public Set<UUID> selectedVehicles() {
        return active() ? Set.copyOf(vehicles) : Set.of();
    }

    /**
     * The facilities whose menus are open from above, the one worked last at the end: their keys, picks and overlays
     * are the command view's while no residents or vehicles are selected.
     */
    private Set<UUID> facilities() {
        Set<UUID> open = new LinkedHashSet<>();
        if (active()) {
            ControlMenus.opened().stream().filter(id -> unit(id).filter(unit -> unit.kind()
                == UnitSnapshot.Kind.FACILITY).isPresent()).forEach(open::add);
        }
        return open;
    }

    void install() {
        OverheadTools.registerHandler(CombatContent.ID, this);
        // A facility shown from the book or a card has its menu opened here, beside its mark.
        Dock.commander(facility -> {
            if (!Overhead.activeScreen() || ClientUnits.unit(facility)
                    .filter(unit -> unit.kind() == UnitSnapshot.Kind.FACILITY).isEmpty()
                    || !OverheadTools.select(CombatContent.ID)) {
                return false;
            }
            return openFacility(facility);
        });
    }

    void disconnected() {
        reset();
        ClientUnits.clear();
    }

    /** Opens a facility's menu beside its mark. */
    public boolean openFacility(UUID facility) {
        return ready() && ControlMenus.open(facility);
    }

    @Override
    public void selectVehicle(UUID vehicle) {
        if (ready()) {
            replaceSelection(Set.of());
            selectVehicles(Set.of(vehicle), false);
        }
    }

    @Override
    public Command armed() {
        return armed;
    }

    @Override
    public void arm(Command command) {
        facilityPick = null;
        boxCorner = null;
        armed = command;
    }

    @Override
    public boolean attackMoveDefault() {
        return attackMoveMode;
    }

    @Override
    public void attackMoveDefault(boolean attack) {
        attackMoveMode = attack;
    }

    @Override
    public void stop() {
        command(CombatKeys.STOP);
    }

    @Override
    public void follow() {
        follow(Optional.empty());
    }

    private void follow(Optional<UUID> target) {
        if (selected.isEmpty()) {
            fail("folkways.rts.select_first");
            return;
        }
        if (sendRouteRequest(() -> CombatPackets.follow(List.copyOf(selected), target)) >= 0) {
            cancelPendingRoute();
        }
    }

    UnitWindow window() {
        return window;
    }

    private boolean listedVehicle(Entity entity) {
        return unit(entity.getUUID()).filter(unit -> unit.kind() == UnitSnapshot.Kind.VEHICLE).isPresent();
    }

    /** Vehicles the colony crews or has reserved seats in: the ones box selection and the unit strip offer. */
    private boolean ownVehicle(UnitSnapshot.Unit unit) {
        return unit.kind() == UnitSnapshot.Kind.VEHICLE && (context != null
            && unit.owner().filter(context.colony()::equals).isPresent()
            || unit.seats().stream().anyMatch(seat -> seat.occupant().isPresent()));
    }

    /** The listed vehicle under the pointer, nearest first; blocks in front hide it. */
    private Optional<UUID> vehicleAt(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        return Overhead.screenRay(x, y).flatMap(ray -> {
            Vec3 end = ray.origin().add(ray.direction().scale(512));
            BlockHitResult obstruction = minecraft.level.clip(new ClipContext(ray.origin(), end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, minecraft.player));
            double nearest = obstruction.getLocation().distanceToSqr(ray.origin()) + 4;
            UUID found = null;
            for (UnitSnapshot.Unit unit : ClientUnits.units()) {
                Entity entity = SEEN.get(unit.id());
                if (unit.kind() != UnitSnapshot.Kind.VEHICLE || entity == null) {
                    continue;
                }
                Optional<Vec3> hit = entity.getBoundingBox().inflate(.15).clip(ray.origin(), end);
                if (hit.isPresent() && hit.get().distanceToSqr(ray.origin()) < nearest) {
                    nearest = hit.get().distanceToSqr(ray.origin());
                    found = unit.id();
                }
            }
            return Optional.ofNullable(found);
        });
    }

    private record FacilityBox(AABB local, Optional<WorldSpaces.Frame> frame, float partialTick) {

        Vec3 world(Vec3 point) {
            return frame.map(space -> space.toWorld(point, partialTick)).orElse(point);
        }

        Vec3 relative(Vec3 point) {
            return frame.map(space -> space.toLocal(point, partialTick)).orElse(point);
        }

        Optional<Vec3> clip(Vec3 origin, Vec3 end) {
            Vec3 start = relative(origin);
            return local.contains(start) ? Optional.of(origin) : local.clip(start, relative(end)).map(this::world);
        }

        Optional<CombatProjection.Rect> bounds(CombatProjection projection) {
            return projection.bounds(local, this::world);
        }
    }

    private static Optional<FacilityBox> facilityBox(UnitSnapshot.Unit unit, float partialTick) {
        var level = Minecraft.getInstance().level;
        return unit.facility().flatMap(facility -> facility.extent().bounds(unit.position().realm()).or(() ->
            facility.extent().elements().stream().anyMatch(FacilityExtent.Entity.class::isInstance)
                ? Optional.of(new FacilityExtent.Box(unit.position().realm(), unit.position().cell(),
                    unit.position().cell())) : Optional.empty())).flatMap(extent -> {
            AABB box = new AABB(Vec3.atLowerCornerOf(extent.min()),
                Vec3.atLowerCornerOf(extent.max().offset(1, 1, 1)));
            if (extent.realm() instanceof Realm.Frame structure) {
                return WorldSpaces.frame(level, structure.structure())
                    .map(frame -> new FacilityBox(box, Optional.of(frame), partialTick));
            }
            return extent.realm().isDimension(level.dimension())
                ? Optional.of(new FacilityBox(box, Optional.empty(), partialTick)) : Optional.empty();
        });
    }

    private List<UnitSnapshot.Unit> listedFacilities() {
        Minecraft minecraft = Minecraft.getInstance();
        return ClientUnits.units().stream().filter(unit -> context != null && unit.kind() == UnitSnapshot.Kind.FACILITY
            && facilityBox(unit, ClientFrames.partialTick(minecraft)).isPresent()).toList();
    }

    /** A visible block facility takes precedence over the selection box of its enclosing hull. */
    private Optional<UUID> facilityAt(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        return Overhead.screenRay(x, y).flatMap(ray -> {
            Vec3 end = ray.origin().add(ray.direction().scale(512));
            BlockHitResult obstruction = minecraft.level.clip(new ClipContext(ray.origin(), end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, minecraft.player));
            double limit = obstruction.getLocation().distanceToSqr(ray.origin()) + .05;
            double nearest = limit;
            UUID found = null;
            FacilityBox selected = null;
            float partialTick = ClientFrames.partialTick(minecraft);
            for (UnitSnapshot.Unit unit : listedFacilities()) {
                var candidate = facilityBox(unit, partialTick);
                if (candidate.isEmpty()) continue;
                var box = candidate.get();
                var hit = box.clip(ray.origin(), end);
                if (hit.isEmpty()) continue;
                double distance = hit.get().distanceToSqr(ray.origin());
                if (distance > limit) continue;
                if (selected != null && selected.frame().isPresent()
                        && selected.frame().map(WorldSpaces.Frame::id).equals(box.frame().map(WorldSpaces.Frame::id))) {
                    if (encloses(box.local(), selected.local())) continue;
                    if (!encloses(selected.local(), box.local()) && distance > nearest) continue;
                } else if (distance > nearest) {
                    continue;
                }
                nearest = distance;
                found = unit.id();
                selected = box;
            }
            return Optional.ofNullable(found);
        });
    }

    private static boolean encloses(AABB outer, AABB inner) {
        return outer.minX <= inner.minX && outer.minY <= inner.minY && outer.minZ <= inner.minZ
            && outer.maxX >= inner.maxX && outer.maxY >= inner.maxY && outer.maxZ >= inner.maxZ;
    }

    private void selectVehicles(Set<UUID> next, boolean additive) {
        if (!additive) {
            vehicles.clear();
        }
        for (UUID id : next) {
            if (additive && next.size() == 1 && vehicles.contains(id)) {
                vehicles.remove(id);
            } else {
                vehicles.add(id);
            }
        }
        replaceSelection(Set.copyOf(selected));
    }

    private void board(UUID vehicle) {
        if (ClientUnits.snapshot().isEmpty()) {
            fail("folkways.rts.syncing");
            return;
        }
        window.track(ClientUnits.board(vehicle, List.copyOf(selected)), vehicle);
        // Seated residents leave the RTS roster as crew; follow them into the vehicle's window.
        replaceSelection(Set.of());
        selectVehicles(Set.of(vehicle), false);
    }

    private void synchronizeControl() {
        if (CombatPackets.controlPending() || controlRevision == CombatPackets.controlRevision()) {
            return;
        }
        CombatPackets.controls()
            .filter(
            state ->
                state.colonyId().equals(context.colony()) && state.at().realm().equals(context.realm()))
            .ifPresent(
            state -> {
                boolean userOperation = switch (state.operation()) {
                    case SELECT, BIND, RECALL, RELEASE -> true;
                    default -> false;
                };
                if (!state.accepted() && userOperation) {
                    fail("folkways.combat.error.rejected");
                }
                if (state.operation() == CombatControlPacket.Operation.RECALL) {
                    playerSelected = state.accepted() && recallingPlayer;
                    recallingPlayer = false;
                }
                Set<UUID> nextVehicles = state.selection().stream()
                    .filter(id -> unit(id).filter(value -> value.kind() == UnitSnapshot.Kind.VEHICLE).isPresent())
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
                vehicles.clear();
                vehicles.addAll(nextVehicles);
                Set<UUID> nextFacilities = state.selection().stream()
                    .filter(id -> unit(id).filter(value -> value.kind() == UnitSnapshot.Kind.FACILITY).isPresent())
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
                Set<UUID> next = new LinkedHashSet<>(state.selection());
                next.removeAll(nextVehicles);
                next.removeAll(nextFacilities);
                boolean selectionChanged = !selected.equals(next);
                if (selectionChanged) {
                    clearRoute();
                    cards.reset();
                }
                selected.clear();
                selected.addAll(next);
                shortcuts.clear();
                for (int slot = 1; slot <= 9; slot++) {
                    shortcuts.put(slot, state.groups().get(slot - 1));
                }
                shortcuts.put(0, state.groups().get(state.groups().size() - 1));
                boolean stableHeartbeat =
                    state.accepted()
                    && state.operation() == CombatControlPacket.Operation.HEARTBEAT
                    && pendingReplacement == null
                    && !CombatPackets.routePending();
                boolean routeSnapshot =
                    selectionChanged
                    || state.accepted()
                    && (state.operation() == CombatControlPacket.Operation.SELECT
                    || state.operation() == CombatControlPacket.Operation.RECALL
                    || state.operation()
                    == CombatControlPacket.Operation.RELEASE
                    || state.operation()
                    == CombatControlPacket.Operation.SUSPEND)
                    || stableHeartbeat;
                if (routeSnapshot) {
                    route.clear();
                    route.addAll(state.points());
                    cycleStart = state.cycleStart();
                    routeOpen = state.open();
                    routeAttackMove = state.attackMove();
                    routeCommandId = state.state().commandId();
                }
            });
        controlRevision = CombatPackets.controlRevision();
    }

    private void synchronizeRoute() {
        if (routeRevision == CombatPackets.routeRevision()) {
            return;
        }
        CombatPackets.route()
            .filter(
            state ->
                state.colonyId().equals(context.colony())
                    && state.at().realm().equals(context.realm())
                    && Set.copyOf(state.residents()).equals(selected))
            .ifPresent(
            state -> {
                route.clear();
                route.addAll(state.points());
                cycleStart = state.cycleStart();
                routeOpen = state.open();
                routeAttackMove = state.state().attackMove();
                routeCommandId = state.state().commandId();
                resolvePendingRoute(state);
                if (!state.accepted()) {
                    moveMarker = null;
                    fail("folkways.combat.error.rejected");
                }
            });
        routeRevision = CombatPackets.routeRevision();
    }

    private void resolvePendingRoute(CombatWaypointReply reply) {
        PendingRoute pending = pendingReplacement;
        if (pending == null) {
            return;
        }
        if (pending.awaitingInitialAck
            && reply.request() == pending.initialRequest
            && reply.intent() == pending.initialIntent) {
            pending.awaitingInitialAck = false;
            if (!reply.accepted()) {
                pendingReplacement = null;
                return;
            }
            sendNextPendingAddition(pending);
            return;
        }
        if (pending.awaitingAdditionAck
            && reply.request() == pending.additionRequest
            && reply.intent() == CombatWaypointReply.Intent.WAYPOINT) {
            pending.awaitingAdditionAck = false;
            if (!reply.accepted()) {
                pendingReplacement = null;
                return;
            }
            if (reply.cycleStart() >= 0) {
                pending.cycleStart = reply.cycleStart();
            }
            pending.additions.removeFirst();
            sendNextPendingAddition(pending);
        }
    }

    private void sendNextPendingAddition(PendingRoute pending) {
        if (pendingReplacement != pending || pending.awaitingInitialAck || pending.awaitingAdditionAck) {
            return;
        }
        if (pending.additions.isEmpty()) {
            pendingReplacement = null;
            return;
        }
        WorldPos point = pending.additions.peekFirst();
        long request = sendRouteRequest(() -> CombatPackets.append(List.copyOf(selected), point, pending.attackMove));
        if (request < 0) {
            pendingReplacement = null;
            return;
        }
        pending.additionRequest = request;
        pending.awaitingAdditionAck = true;
    }

    private long sendRouteRequest(BooleanSupplier submit) {
        if (!submit.getAsBoolean()) {
            fail("folkways.rts.syncing");
            return -1;
        }
        return CombatPackets.lastRouteRequest();
    }

    private boolean rosterReady() {
        return context != null
            && CombatPackets.rosterColony().filter(context.colony()::equals).isPresent()
            && CombatPackets.rosterAt().filter(at -> at.realm().equals(context.realm())).isPresent();
    }

    @Override
    public List<Cue> cues() {
        if (armed != Command.NONE) {
            return List.of(
                Cue.of("folkways.rts.armed." + armed.name().toLowerCase(java.util.Locale.ROOT), Cue.Key.CLICK),
                Cue.of("folkways.rts.armed.cancel", Cue.Key.ALT_CLICK));
        }
        Cue camera = Overhead.edgeScroll() ? Cue.of("folkways.keys.overhead.edge")
            : Cue.of("folkways.keys.overhead.fly", Cue.Key.WALK);
        if (!facilities().isEmpty() && selected.isEmpty() && vehicles.isEmpty() && !playerSelected && active()) {
            // A facility has a menu of its own, whose buttons wear their keys, and no orders on the ground.
            return List.of(
                Cue.of("folkways.rts.facility.hint.menu", Cue.Key.CLICK),
                Cue.of("folkways.rts.facility.hint.close", Cue.Key.ESCAPE),
                camera);
        }
        return List.of(
            Cue.of("folkways.keys.combat.select", Cue.Key.CLICK),
            Cue.of("folkways.rts.move_options", Cue.Key.ALT_CLICK),
            Cue.of("folkways.keys.combat.route", Cue.Key.MODIFIER, Cue.Key.ALT_CLICK),
            Cue.bound("folkways.rts.release_control.tooltip", CombatKeys.RELEASE.getName()),
            camera);
    }

    @Override
    public boolean compactHints() {
        return true;
    }

    @Override
    public int bottomInset() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight() - cards.visibleTop();
    }

    @Override
    public List<ScreenRectangle> reserved() {
        List<ScreenRectangle> reserved = new ArrayList<>(cards.covered());
        reserved.addAll(window.covered());
        return reserved;
    }

    @Override
    public boolean blocksCameraDescent() {
        return dragging;
    }

    @Override
    public void pickFacilityTarget(UUID facility, int index, Card.Element.Target target) {
        armed = Command.NONE;
        dragging = false;
        facilityPick = new FacilityPick(facility, index, target);
        boxCorner = null;
    }

    @Override
    public boolean picking(Card.Element element) {
        return facilityPick != null && facilityPick.target().equals(element) && vehicles.contains(facilityPick.facility());
    }

    private boolean pickingFacilityTarget() {
        if (facilityPick != null) {
            FacilityPick pick = facilityPick;
            var card = unit(pick.facility()).flatMap(UnitSnapshot.Unit::facility)
                .map(facility -> facility.card().elements()).orElse(List.of());
            if (!facilities().contains(pick.facility()) && !vehicles.contains(pick.facility()) || pick.index() >= card.size()
                || !pick.target().equals(card.get(pick.index()))) {
                facilityPick = null;
            }
        }
        return facilityPick != null;
    }

    private boolean sendFacilityTarget(FacilityPick pick, double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        Card.Pick kind = pick.target().pick();
        Optional<UUID> entity = aimedEntity(x, y, candidate -> candidate != minecraft.player
            && kind.acceptsEntity(candidate instanceof ItemEntity), true, liquids(pick.target())).map(Entity::getUUID);
        Optional<WorldPos> position = !kind.acceptsPosition() || entity.isPresent() ? Optional.empty()
            : kind == Card.Pick.GROUND || vehicles.contains(pick.facility()) ? facilityGround(x, y, pick.target())
                : blockHit(x, y, liquids(pick.target())).map(hit -> WorldPos.of(minecraft.level, hit.getBlockPos()));
        if (entity.isEmpty() && position.isEmpty()) {
            fail("folkways.rts.facility.error.pick");
            return false;
        }
        // The marker under the pointer, rather than the ground seen through it.
        sendFacilityTarget(pick, entity, Screen.hasShiftDown() && vehicles.contains(pick.facility())
            ? vehicles.stream().flatMap(vehicle -> closing(vehicle, x, y).stream()).findFirst().or(() -> position)
            : position);
        return true;
    }

    /** A box is two clicked blocks, its opposite corners; true once the second is clicked and the box sent. */
    private boolean pickBoxCorner(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        Optional<BlockPos> hit = boxHit(x, y);
        if (hit.isEmpty()) {
            fail("folkways.rts.facility.error.pick");
            return false;
        }
        if (boxCorner == null) {
            boxCorner = hit.get();
            return false;
        }
        var corners = List.of(WorldPos.of(minecraft.level, boxCorner), WorldPos.of(minecraft.level, hit.get()));
        if (armed == Command.LOOT) {
            if (selected.isEmpty()) {
                fail("folkways.rts.select_first");
            } else {
                window.track(ClientUnits.loot(List.copyOf(selected), corners), selected.iterator().next());
            }
        } else {
            var pick = facilityPick;
            window.track(ClientUnits.targetFacility(pick.facility(), pick.index(), pick.target().routine(),
                Optional.empty(), corners), pick.facility());
        }
        boxCorner = null;
        return true;
    }

    // A box is of world cells: a corner clicked on a moving structure is the world cell the structure stands in there.
    private static BlockPos worldCell(BlockHitResult hit) {
        Minecraft minecraft = Minecraft.getInstance();
        return WorldSpaces.containing(minecraft.level, hit.getBlockPos())
            .map(frame -> BlockPos.containing(frame.toWorld(hit.getLocation()
                .subtract(Vec3.atLowerCornerOf(frame.storageOrigin())).add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(-.01)))))
            .orElse(hit.getBlockPos());
    }

    // The box being picked, from its first corner to the block under the pointer, drawn by its twelve edges.
    private void drawPickedBox(GuiGraphics graphics, CombatProjection projection, BlockPos to) {
        BlockPos min = GameBounds.min(boxCorner, to);
        BlockPos max = GameBounds.max(boxCorner, to).offset(1, 1, 1);
        double[] xs = {min.getX(), max.getX()};
        double[] ys = {min.getY(), max.getY()};
        double[] zs = {min.getZ(), max.getZ()};
        int[] budget = {MAX_ROUTE_SEGMENTS * 4};
        for (int axis = 0; axis < 3; axis++) {
            for (int a = 0; a < 2; a++) {
                for (int b = 0; b < 2; b++) {
                    Vec3 from = switch (axis) {
                        case 0 -> new Vec3(xs[0], ys[a], zs[b]);
                        case 1 -> new Vec3(xs[a], ys[0], zs[b]);
                        default -> new Vec3(xs[a], ys[b], zs[0]);
                    };
                    Vec3 end = switch (axis) {
                        case 0 -> new Vec3(xs[1], ys[a], zs[b]);
                        case 1 -> new Vec3(xs[a], ys[1], zs[b]);
                        default -> new Vec3(xs[a], ys[b], zs[1]);
                    };
                    var p = projection.point(from);
                    var q = projection.point(end);
                    if (p.isPresent() && q.isPresent()) {
                        segment(graphics, p.get().x(), p.get().y(), q.get().x(), q.get().y(), DRAFT, budget);
                    }
                }
            }
        }
    }

    private void sendFacilityTarget(FacilityPick pick, Optional<UUID> entity, Optional<WorldPos> position) {
        if (vehicles.contains(pick.facility())) {
            // One pick orders every selected hull whose card has the same command.
            for (UUID vehicle : vehicles) {
                int index = unit(vehicle).map(UnitPanel::card).orElse(List.of()).indexOf(pick.target());
                if (index >= 0) {
                    window.track(ClientUnits.targetFacility(vehicle, index, pick.target().routine(), entity, position,
                        Screen.hasShiftDown()), vehicle);
                }
            }
            mark(position);
            return;
        }
        window.track(ClientUnits.targetFacility(pick.facility(), pick.index(), pick.target().routine(), entity, position,
            Screen.hasShiftDown()), pick.facility());
    }

    private void mark(Optional<WorldPos> position) {
        position.ifPresent(point -> {
            moveMarker = point;
            markerUntil = Util.getMillis() + 3000;
        });
    }

    /** A plain right-click runs each selected hull's own default command: on a hostile, or on the ground. */
    private void defaultVehicleTargets(double x, double y) {
        Optional<UUID> hostile = target(x, y).map(Entity::getUUID);
        for (UUID vehicle : vehicles) {
            var card = unit(vehicle).map(UnitPanel::card).orElse(List.of());
            for (int index = 0; index < card.size(); index++) {
                if (!(card.get(index) instanceof Card.Element.Target target) || !target.defaultCommand()
                        || !(hostile.isPresent() ? target.pick().acceptsEntity(false) : target.pick().acceptsPosition())) {
                    continue;
                }
                Optional<WorldPos> point = hostile.isPresent() ? Optional.empty() : facilityGround(x, y, target);
                if (hostile.isEmpty() && point.isEmpty()) {
                    fail("folkways.rts.ground_required");
                    return;
                }
                window.track(ClientUnits.targetFacility(vehicle, index, target.routine(), hostile,
                    hostile.isEmpty() && Screen.hasShiftDown() ? closing(vehicle, x, y).or(() -> point) : point,
                    Screen.hasShiftDown()), vehicle);
                mark(point);
                break;
            }
        }
    }

    private void defaultFacilityTarget(double x, double y) {
        UUID id = List.copyOf(facilities()).get(List.copyOf(facilities()).size() - 1);
        var card = unit(id).flatMap(UnitSnapshot.Unit::facility).map(facility -> facility.card().elements()).orElse(List.of());
        var minecraft = Minecraft.getInstance();
        for (int index = 0; index < card.size(); index++) {
            if (!(card.get(index) instanceof Card.Element.Target target) || !target.defaultCommand()) {
                continue;
            }
            var pick = new FacilityPick(id, index, target);
            var entity = aimedEntity(x, y, candidate -> candidate != minecraft.player, true, liquids(target));
            var block = blockHit(x, y, liquids(target));
            boolean attachment = block.filter(hit -> hit.getDirection() != Direction.UP
                || minecraft.level.getBlockEntity(hit.getBlockPos()) != null).isPresent();
            if (entity.isPresent()) {
                if (target.pick().acceptsEntity(entity.get() instanceof ItemEntity)) {
                    sendFacilityTarget(pick, entity.map(Entity::getUUID), Optional.empty());
                    return;
                }
                continue;
            }
            Optional<WorldPos> point = switch (target.pick()) {
                case GROUND -> facilityGround(x, y, target);
                case BLOCK, POS, ENTITY_OR_POS -> block.map(hit -> WorldPos.of(minecraft.level, hit.getBlockPos()));
                case ENTITY_OR_BLOCK -> block.filter(hit -> attachment)
                    .map(hit -> WorldPos.of(minecraft.level, hit.getBlockPos()));
                case SURFACE_POSITION -> block.filter(hit -> !attachment)
                    .map(hit -> WorldPos.of(minecraft.level, hit.getBlockPos()));
                case ITEM, ENTITY, BOX -> Optional.empty();
            };
            if (point.isPresent()) {
                sendFacilityTarget(pick, Optional.empty(), point);
                return;
            }
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (unmodified()) {
            for (KeyMapping mapping : CombatKeys.ALL) {
                if (mapping.matchesMouse(button) && CombatKeyContext.active(mapping)) {
                    command(mapping);
                    return true;
                }
            }
        }
        if (cards.covers(x, y)) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT && ready()) {
                cards.pressed(x, y).ifPresent(press -> shortcut(press.slot(), press.bind() || Screen.hasControlDown()));
            }
            return true;
        }
        if (armed == Command.LOOT || pickingFacilityTarget()) {
            boolean box = armed == Command.LOOT || facilityPick.target().pick() == Card.Pick.BOX;
            if (button == InputConstants.MOUSE_BUTTON_RIGHT
                || button == InputConstants.MOUSE_BUTTON_LEFT && ready()
                    && (box ? pickBoxCorner(x, y) : sendFacilityTarget(facilityPick, x, y))) {
                // Shift queues the place and keeps picking.
                if (box || button == InputConstants.MOUSE_BUTTON_RIGHT || !Screen.hasShiftDown()) {
                    arm(Command.NONE);
                }
            }
            return true;
        }
        if (armed != Command.NONE) {
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                armed = Command.NONE;
                return true;
            }
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                Command command = armed;
                // Shift keeps the command armed for another target, as it queues in other RTS games.
                if (!Screen.hasShiftDown()) {
                    armed = Command.NONE;
                }
                if (ready()) {
                    execute(command, x, y);
                }
                return true;
            }
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            additiveSelection = Screen.hasShiftDown();
            dragging = true;
            startX = endX = x;
            startY = endY = y;
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_RIGHT) {
            return false;
        }
        if (dragging) {
            dragging = false;
            return true;
        }
        // Always consume RMB here: even an invalid command must not fall through to opening the
        // book.
        if (!ready()) {
            return true;
        }
        order(x, y, null, true);
        return true;
    }

    private void execute(Command command, double x, double y) {
        switch (command) {
            case MOVE -> order(x, y, false, false);
            case ATTACK -> order(x, y, true, false);
            case BOARD -> {
                if (selected.isEmpty()) {
                    fail("folkways.rts.select_first");
                    return;
                }
                vehicleAt(x, y).ifPresentOrElse(this::board, () -> fail("folkways.rts.board_pick"));
            }
            case FOLLOW -> aimedEntity(x, y, this::followable).map(Entity::getUUID).ifPresentOrElse(
                target -> follow(Optional.of(target)), () -> fail("folkways.rts.follow_pick"));
            case NONE -> {
            }
        }
    }

    /**
     * Issues an order at a screen point. A plain right-click is smart: a vehicle boards, a hostile is attacked,
     * ground is moved to. The Move button only moves; the Attack button attacks a target or attack-moves to ground.
     */
    private void order(double x, double y, Boolean forced, boolean smart) {
        boolean persistent = attackMoveMode;
        if (forced != null) {
            attackMoveMode = forced;
        }
        try {
            order(x, y, smart);
        } finally {
            attackMoveMode = persistent;
        }
    }

    private void order(double x, double y, boolean smart) {
        boolean attack = attackMoveMode;
        if (playerSelected) {
            Optional<WorldPos> point = ground(x, y);
            if (point.isEmpty() || !playerWalk.start(Minecraft.getInstance().player, point.get())) {
                fail("folkways.rts.ground_required");
            } else {
                moveMarker = point.get();
                markerUntil = Util.getMillis() + 3000;
            }
            return;
        }
        if (selected.isEmpty() && vehicles.isEmpty() && !facilities().isEmpty()) {
            if (smart) {
                defaultFacilityTarget(x, y);
            }
            return;
        }
        if (selected.isEmpty() && vehicles.isEmpty()) {
            fail("folkways.rts.select_first");
            return;
        }
        if (smart && !selected.isEmpty() && !Screen.hasControlDown()) {
            Optional<UUID> ride = vehicleAt(x, y);
            if (ride.isPresent()) {
                board(ride.get());
                return;
            }
        }
        if (smart && !vehicles.isEmpty()) {
            defaultVehicleTargets(x, y);
        }
        if (selected.isEmpty()) {
            return;
        }
        PendingRoute pending = pendingReplacement;
        List<WorldPos> inputRoute = pending == null ? route : pending.points;
        int inputCycleStart = pending == null ? cycleStart : pending.cycleStart;
        boolean inputAttackMove = pending == null ? routeAttackMove : pending.attackMove;
        if (Screen.hasControlDown() && !inputRoute.isEmpty() && attackMoveMode != inputAttackMove) {
            fail("folkways.rts.route_mode_mismatch");
            return;
        }
        if (Screen.hasControlDown() && inputCycleStart >= 0) {
            fail("folkways.rts.route_closed");
            return;
        }
        int closing = Screen.hasControlDown() && pending == null ? nearWaypoint(x, y, route, routeOpen) : -1;
        if (closing >= 0) {
            if (closing >= inputRoute.size() - 1) {
                fail("folkways.rts.cycle_too_short");
                return;
            }
            sendRouteRequest(
                () -> CombatPackets.append(List.copyOf(selected), inputRoute.get(closing), routeAttackMove));
            return;
        }
        if ((smart || attack) && !Screen.hasControlDown()) {
            Optional<Entity> target = target(x, y);
            if (target.isPresent()) {
                if (sendRouteRequest(() -> CombatPackets.attack(List.copyOf(selected), target.get().getUUID())) >= 0) {
                    cancelPendingRoute();
                }
                return;
            }
        }
        Optional<WorldPos> point = ground(x, y);
        if (point.isEmpty()) {
            fail("folkways.rts.ground_required");
            return;
        }
        if (Screen.hasControlDown()) {
            if (pending != null) {
                if (pending.cycleStart >= 0) {
                    fail("folkways.rts.route_closed");
                    return;
                }
                int existing = pending.points.indexOf(point.get());
                if (existing >= 0) {
                    if (existing >= pending.points.size() - 1) {
                        fail("folkways.rts.cycle_too_short");
                        return;
                    }
                    pending.cycleStart = existing;
                    pending.additions.addLast(point.get());
                    sendNextPendingAddition(pending);
                    return;
                }
                if (pending.points.size() >= CombatPackets.MAX_POINTS) {
                    fail("folkways.rts.route_full", CombatPackets.MAX_POINTS);
                    return;
                }
                pending.points.add(point.get());
                pending.additions.addLast(point.get());
                sendNextPendingAddition(pending);
                return;
            }
            if (route.size() >= CombatPackets.MAX_POINTS && !route.contains(point.get())) {
                fail("folkways.rts.route_full", CombatPackets.MAX_POINTS);
                return;
            }
            boolean mode = attackMoveMode;
            long request = sendRouteRequest(() -> CombatPackets.append(List.copyOf(selected), point.get(), mode));
            if (request >= 0 && route.isEmpty()) {
                pendingReplacement =
                    new PendingRoute(
                    point.get(),
                    mode,
                    CombatWaypointReply.Intent.WAYPOINT,
                    request);
            }
        } else {
            boolean mode = attackMoveMode;
            long request =
                sendRouteRequest(() -> CombatPackets.submit(List.copyOf(selected), List.of(point.get()), -1, mode));
            if (request >= 0) {
                pendingReplacement =
                    new PendingRoute(
                    point.get(), mode, CombatWaypointReply.Intent.MOVE, request);
                moveMarker = point.get();
                markerUntil = Util.getMillis() + 3000;
            }
        }
    }

    private boolean ready() {
        tick();
        if (!rosterReady()) {
            fail("folkways.rts.syncing");
            return false;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (window.attachedTo(Minecraft.getInstance().screen) && window.dragged(x, y, button, dx, dy)) {
            return true;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT || !dragging) {
            return false;
        }
        endX = x;
        endY = y;
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT || !dragging) {
            return button == InputConstants.MOUSE_BUTTON_RIGHT;
        }
        dragging = false;
        endX = x;
        endY = y;
        if (!ready()) {
            return true;
        }
        Minecraft minecraft = Minecraft.getInstance();
        CombatProjection projection = new CombatProjection(minecraft);
        Set<UUID> next = new LinkedHashSet<>();
        Set<UUID> nextVehicles = new LinkedHashSet<>();
        Set<UUID> nextFacilities = new LinkedHashSet<>();
        CombatProjection.Rect area = CombatProjection.Rect.between(startX, startY, endX, endY);
        boolean click = Math.hypot(endX - startX, endY - startY) < 4;
        // A facility's own marks are the screen's, which opens their menus before a click reaches here.
        if (click) {
            double nearest = Double.POSITIVE_INFINITY;
            UUID pointed = null;
            for (LivingEntity resident : residents.values()) {
                Optional<CombatProjection.Rect> bounds = projection.bounds(resident.getBoundingBox());
                if (bounds.isPresent() && bounds.get().contains(endX, endY)) {
                    double distance = resident.distanceToSqr(minecraft.gameRenderer.getMainCamera().getPosition());
                    if (distance < nearest) {
                        nearest = distance;
                        pointed = resident.getUUID();
                    }
                }
            }
            if (projection.bounds(minecraft.player.getBoundingBox())
                    .filter(bounds -> bounds.contains(endX, endY)).isPresent()
                    && minecraft.player.distanceToSqr(minecraft.gameRenderer.getMainCamera().getPosition()) < nearest) {
                shortcut(0, false);
                return true;
            }
            if (pointed != null) {
                next.add(pointed);
            } else {
                vehicleAt(endX, endY).ifPresentOrElse(nextVehicles::add,
                    () -> facilityAt(endX, endY).ifPresent(nextFacilities::add));
            }
        } else if (!click) {
            for (LivingEntity resident : residents.values()) {
                projection
                    .bounds(resident.getBoundingBox())
                    .filter(area::intersects)
                    .ifPresent(bounds -> next.add(resident.getUUID()));
            }
            for (UnitSnapshot.Unit unit : ClientUnits.units()) {
                Entity vehicle = SEEN.get(unit.id());
                if (vehicle != null && ownVehicle(unit)) {
                    // Keep a box around selectable riders focused on their squad.
                    if (unit.seats().stream().anyMatch(seat -> seat.occupant().filter(next::contains).isPresent())) {
                        continue;
                    }
                    projection.bounds(vehicle.getBoundingBox()).filter(area::intersects)
                        .ifPresent(bounds -> nextVehicles.add(unit.id()));
                }
            }
        }
        // A click on a facility opens its menu beside its mark, as a click on the mark does; what is selected stays.
        if (!nextFacilities.isEmpty()) {
            ControlMenus.open(nextFacilities.iterator().next());
            return true;
        }
        if (additiveSelection) {
            Set<UUID> combined = new LinkedHashSet<>(selected);
            if (Math.hypot(endX - startX, endY - startY) < 4
                && next.size() == 1
                && combined.contains(next.iterator().next())) {
                combined.remove(next.iterator().next());
            } else {
                combined.addAll(next);
            }
            replaceSelection(combined);
            if (click) {
                selectVehicles(nextVehicles, true);
            } else {
                vehicles.addAll(nextVehicles);
                replaceSelection(Set.copyOf(selected));
            }
        } else {
            replaceSelection(next);
            selectVehicles(nextVehicles, false);
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && pickingFacilityTarget()) {
            facilityPick = null;
            return true;
        }
        if (unmodified() && (modifiers & (GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_CONTROL
            | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) == 0) {
            for (KeyMapping mapping : CombatKeys.ALL) {
                if (mapping.matches(keyCode, scanCode) && CombatKeyContext.active(mapping)) {
                    // A facility slot is only a key while a facility's menu or a hull's card is open: otherwise, in
                    // edge-scroll mode, W and the rest stay plain keys.
                    if (CombatKeys.facilitySlot(mapping) >= 0 && facilities().isEmpty() && vehicles.isEmpty()) {
                        continue;
                    }
                    command(mapping);
                    return true;
                }
            }
        }
        int slot =
            keyCode >= GLFW.GLFW_KEY_0 && keyCode <= GLFW.GLFW_KEY_9
            ? keyCode - GLFW.GLFW_KEY_0
            : keyCode >= GLFW.GLFW_KEY_KP_0 && keyCode <= GLFW.GLFW_KEY_KP_9
            ? keyCode - GLFW.GLFW_KEY_KP_0
            : -1;
        if (slot >= 0) {
            if (!ready()) {
                return true;
            }
            boolean control =
                (modifiers & GLFW.GLFW_MOD_CONTROL) != 0
                || Minecraft.ON_OSX && (modifiers & GLFW.GLFW_MOD_SUPER) != 0
                || Screen.hasControlDown();
            shortcut(slot, control);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && window.closePopup()) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && armed != Command.NONE) {
            arm(Command.NONE);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && (playerSelected || !selected.isEmpty() || !vehicles.isEmpty())) {
            vehicles.clear();
            replaceSelection(Set.of());
            return true;
        }
        // With nothing selected, Escape closes the menu worked last, one at a time.
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && ControlMenus.escape()) {
            return true;
        }
        return false;
    }

    private static boolean unmodified() {
        return !Screen.hasShiftDown() && !Screen.hasControlDown() && !Screen.hasAltDown();
    }

    private void command(KeyMapping mapping) {
        dragging = false;
        if (!ready()) {
            return;
        }
        if (playerSelected) {
            if (mapping == CombatKeys.MOVE) {
                arm(Command.MOVE);
            } else if (mapping == CombatKeys.STOP) {
                playerWalk.clear();
            } else if (mapping == CombatKeys.RELEASE) {
                replaceSelection(Set.of());
            }
            return;
        }
        if (selected.isEmpty() && vehicles.isEmpty() && facilities().isEmpty()) {
            fail("folkways.rts.select_first");
            return;
        }
        if (mapping != CombatKeys.STOP && mapping != CombatKeys.RELEASE) {
            // A command-card key presses its button, so the key and the click do exactly the same thing; a key
            // whose button the card does not show does nothing.
            int slot = CombatKeys.facilitySlot(mapping);
            if (slot >= 0) {
                window.press(CombatKeys.facility(slot));
                return;
            }
            CombatKeys.CARD.entrySet().stream().filter(entry -> entry.getValue() == mapping).findFirst()
                .ifPresent(entry -> window.press(entry.getKey()));
            return;
        }
        if (mapping == CombatKeys.STOP) {
            if (!selected.isEmpty() && sendRouteRequest(() -> CombatPackets.stop(List.copyOf(selected))) >= 0) {
                cancelPendingRoute();
            }
            if (!vehicles.isEmpty()) {
                window.press("stop");
            }
        } else {
            Set<UUID> all = new LinkedHashSet<>(selected);
            all.addAll(vehicles);
            if (!CombatPackets.release(List.copyOf(all))) {
                fail("folkways.rts.syncing");
            }
        }
    }

    private void replaceSelection(Set<UUID> next) {
        if (next.size() > CombatPackets.MAX_MEMBERS) {
            fail("folkways.rts.selection_limit", CombatPackets.MAX_MEMBERS);
            return;
        }
        Set<UUID> all = new LinkedHashSet<>(next);
        all.addAll(vehicles);
        if (all.size() > CombatPackets.MAX_MEMBERS || !CombatPackets.select(List.copyOf(all))) {
            fail("folkways.rts.syncing");
            return;
        }
        playerSelected = false;
        recallingPlayer = false;
        playerWalk.clear();
        if (!selected.equals(next)) {
            clearRoute();
        }
        selected.clear();
        selected.addAll(next);
        cards.reset();
        heartbeatIn = 40;
    }

    private void shortcut(int slot, boolean bind) {
        boolean sent = bind ? CombatPackets.bind(slot) : CombatPackets.recall(slot);
        if (!sent) {
            fail("folkways.rts.syncing");
            return;
        }
        if (!bind) {
            recallingPlayer = slot == 0;
            playerWalk.clear();
            clearRoute();
            vehicles.clear();
        }
        heartbeatIn = 40;
    }

    /** The server decides; this only keeps the pointer from catching what nobody can follow. */
    private boolean followable(Entity entity) {
        return !selected.contains(entity.getUUID())
            && (entity instanceof Player || Bodies.of(entity).isPresent() || listedVehicle(entity));
    }

    private Optional<Entity> target(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        return aimedEntity(x, y, entity -> (entity instanceof Mob || Vehicles.of(entity).isPresent())
            && !listedVehicle(entity) && !CombatPackets.roster().contains(entity.getUUID())
            && !entity.isAlliedTo(minecraft.player) && !minecraft.player.isAlliedTo(entity)
            && selected.stream().map(residents::get).filter(Objects::nonNull)
                .noneMatch(friend -> entity.isAlliedTo(friend) || friend.isAlliedTo(entity))
            && !(entity instanceof TamableAnimal pet && pet.isOwnedBy(minecraft.player)));
    }

    private Optional<Entity> aimedEntity(double x, double y, Predicate<Entity> eligible) {
        return aimedEntity(x, y, eligible, false, ClipContext.Fluid.NONE);
    }

    private Optional<Entity> aimedEntity(double x, double y, Predicate<Entity> eligible, boolean includeItems,
                                         ClipContext.Fluid liquids) {
        Minecraft minecraft = Minecraft.getInstance();
        return Overhead.screenRay(x, y)
            .flatMap(
            ray -> {
                Vec3 end = ray.origin().add(ray.direction().scale(512));
                BlockHitResult obstruction =
                    minecraft.level.clip(
                    new ClipContext(
                    ray.origin(),
                    end,
                    ClipContext.Block.COLLIDER,
                    liquids,
                    minecraft.player));
                double nearest = obstruction.getLocation().distanceToSqr(ray.origin());
                Entity aimed = null;
                for (Entity entity : minecraft.level.entitiesForRendering()) {
                    if (!entity.isAlive() || entity.isRemoved() || !eligible.test(entity)
                            || !entity.isPickable() && !(includeItems && entity instanceof ItemEntity)) {
                        continue;
                    }
                    Optional<Vec3> hit = entity.getBoundingBox().inflate(.15).clip(ray.origin(), end);
                    if (hit.isPresent() && hit.get().distanceToSqr(ray.origin()) < nearest) {
                        nearest = hit.get().distanceToSqr(ray.origin());
                        aimed = entity;
                    }
                }
                return Optional.ofNullable(aimed);
            });
    }

    private static ClipContext.Fluid liquids(Card.Element.Target target) {
        return target.throughLiquids() ? ClipContext.Fluid.NONE : ClipContext.Fluid.ANY;
    }

    /** The world cell under the pointer while a box is being picked, for looting or for a facility. */
    private Optional<BlockPos> boxHit(double x, double y) {
        return blockHit(x, y, armed == Command.LOOT || facilityPick == null ? ClipContext.Fluid.NONE
            : liquids(facilityPick.target())).map(CombatController::worldCell);
    }

    private Optional<BlockHitResult> blockHit(double x, double y) {
        return blockHit(x, y, ClipContext.Fluid.NONE);
    }

    private Optional<BlockHitResult> blockHit(double x, double y, ClipContext.Fluid liquids) {
        Minecraft minecraft = Minecraft.getInstance();
        return Overhead.screenRay(x, y).map(ray -> minecraft.level.clip(new ClipContext(
            ray.origin(), ray.origin().add(ray.direction().scale(512)), ClipContext.Block.COLLIDER,
            liquids, minecraft.player))).filter(hit -> hit.getType() == HitResult.Type.BLOCK);
    }

    private Optional<WorldPos> ground(double x, double y) {
        return footing(x, y).filter(point -> context != null && point.realm().equals(context.realm()));
    }

    // Facility target requests carry world coordinates, even when the player stands on a moving structure.
    private Optional<WorldPos> facilityGround(double x, double y, Card.Element.Target target) {
        Optional<WorldPos> surface = target.throughLiquids() ? Optional.empty() : liquidSurface(x, y);
        return surface.or(() -> footing(x, y)).filter(point -> point.realm() instanceof Realm.Dimension);
    }

    // The open cell above the liquid under the pointer, when liquid is what the pointer meets first.
    private Optional<WorldPos> liquidSurface(double x, double y) {
        var level = Minecraft.getInstance().level;
        return blockHit(x, y, ClipContext.Fluid.ANY).map(BlockHitResult::getBlockPos)
            .filter(cell -> !level.getFluidState(cell).isEmpty())
            .map(cell -> {
                BlockPos above = cell.above();
                while (!level.getFluidState(above).isEmpty()) {
                    above = above.above();
                }
                return WorldPos.of(level, above);
            });
    }

    private Optional<WorldPos> footing(double x, double y) {
        var level = Minecraft.getInstance().level;
        return blockHit(x, y).map(hit -> hit.getBlockPos().above())
            .filter(feet -> level.hasChunkAt(feet) && Footing.withFeetAt(level, feet)
                && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty())
            .map(feet -> WorldPos.of(level, feet));
    }

    private int nearWaypoint(double x, double y, List<WorldPos> points, boolean open) {
        if (y >= cards.visibleTop() || !open || points.size() < 2) {
            return -1;
        }
        Minecraft minecraft = Minecraft.getInstance();
        CombatProjection projection = new CombatProjection(minecraft);
        double nearest = CLOSE_RADIUS;
        int found = -1;
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        for (int index = 0; index < points.size(); index++) {
            Optional<CombatProjection.Pixel> pixel =
                WorldSpaces.world(minecraft.level, points.get(index))
                .flatMap(world -> projection.point(world.add(0, .12, 0)));
            if (pixel.isPresent()) {
                if (pixel.get().x() < -7
                    || pixel.get().x() > width + 7
                    || pixel.get().y() < -7
                    || pixel.get().y() > height + 7) {
                    continue;
                }
                double distance = Math.hypot(pixel.get().x() - x, pixel.get().y() - y);
                if (distance <= nearest) {
                    nearest = distance;
                    found = index;
                }
            }
        }
        return found;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        CombatProjection projection = new CombatProjection(minecraft);
        if (dragging) {
            CombatProjection.Rect area = CombatProjection.Rect.between(startX, startY, endX, endY);
            graphics.fill((int) area.left(), (int) area.top(), (int) area.right(), (int) area.bottom(), 0x2849D2A6);
            outline(graphics, area, SELECTED);
        }
        drawRoute(graphics, projection, mouseX, mouseY, partialTick);
        drawVehicleRoutes(graphics, projection, mouseX, mouseY);
        drawFocusMarks(graphics, projection, partialTick);
        drawFacilityOverlays(graphics, projection);
        if (moveMarker != null && Util.getMillis() <= markerUntil) {
            WorldSpaces.world(minecraft.level, moveMarker)
                .flatMap(projection::point)
                .ifPresent(
                pixel -> {
                    if (pixel.x() >= -6
                        && pixel.x() <= minecraft.getWindow().getGuiScaledWidth() + 6
                        && pixel.y() >= -6
                        && pixel.y() <= minecraft.getWindow().getGuiScaledHeight() + 6) {
                        outline(
                            graphics,
                            new CombatProjection.Rect(
                            pixel.x() - 5, pixel.y() - 5, pixel.x() + 5, pixel.y() + 5),
                            SELECTED);
                    }
                });
        }
        Set<UUID> chosen = new LinkedHashSet<>(selected);
        chosen.addAll(facilities());
        // The dock keeps left of the selection's command card, which stands on the bottom at the right; when the card
        // leaves it no room there, as in a narrow window, the dock stands on the card's top instead.
        List<ScreenRectangle> windows = window.covered();
        int screenWidth = minecraft.getWindow().getGuiScaledWidth();
        int limit = windows.stream().mapToInt(ScreenRectangle::left).min().orElse(screenWidth) - DOCK_CLEARANCE;
        int floor = minecraft.getWindow().getGuiScaledHeight();
        if (limit < DOCK_ROOM) {
            limit = screenWidth;
            floor = windows.stream().mapToInt(ScreenRectangle::top).min().orElse(floor) - DOCK_CLEARANCE + DOCK_MARGIN;
        }
        if (playerSelected) {
            chosen.add(minecraft.player.getUUID());
        }
        cards.render(graphics, mouseX, mouseY, chosen, residents, listedFacilities().stream().map(UnitSnapshot.Unit::id)
            .collect(java.util.stream.Collectors.toSet()), shortcuts, visibleFailure(), limit, floor);
        boolean picking = pickingFacilityTarget();
        boolean cornered = boxCorner != null && (armed == Command.LOOT || picking);
        if (cornered) {
            BlockPos to = boxHit(mouseX, mouseY).orElse(boxCorner);
            drawPickedBox(graphics, projection, to);
        }
        if (picking || armed != Command.NONE) {
            // The armed command rides the pointer until a click completes or cancels it.
            Component label;
            if (cornered) {
                BlockPos to = boxHit(mouseX, mouseY).orElse(boxCorner);
                label = Component.translatable("folkways.rts.facility.target.pick.box.second",
                    Math.abs(to.getX() - boxCorner.getX()) + 1, Math.abs(to.getY() - boxCorner.getY()) + 1,
                    Math.abs(to.getZ() - boxCorner.getZ()) + 1);
            } else {
                label = picking
                    ? Component.translatable("folkways.rts.facility.target.pick." + facilityPick.target().pick().key()
                        + (facilityPick.target().pick() == Card.Pick.GROUND && !facilityPick.target().throughLiquids()
                            ? ".liquid" : ""))
                    : Component.translatable("folkways.rts.armed." + armed.name().toLowerCase(java.util.Locale.ROOT));
            }
            if (picking || armed == Command.LOOT) {
                List<Cue> keys = new ArrayList<>();
                if (picking && ClientUnits.facilityStatus(facilityPick.facility()).filter(status -> status.queues()
                        .contains(Card.Element.Target.statusKey(facilityPick.index()))).isPresent()
                        && unit(facilityPick.facility()).filter(unit -> unit.status().route().cycleStart() >= 0).isEmpty()) {
                    boolean loop = vehicles.contains(facilityPick.facility())
                        && closing(facilityPick.facility(), mouseX, mouseY).isPresent();
                    keys.add(Cue.of(loop ? "folkways.rts.facility.target.loop" : "folkways.rts.facility.target.queue",
                        Cue.Key.SHIFT));
                }
                keys.add(Cue.of("folkways.rts.armed.cancel", Cue.Key.ESCAPE));
                KeyHints.beside(graphics, label, 0xFFFFE29A, keys, mouseX, mouseY);
                return;
            }
            int width = minecraft.font.width(label);
            graphics.fill(mouseX + 10, mouseY + 8, mouseX + 14 + width, mouseY + 20, 0xB0000000);
            graphics.drawString(minecraft.font, label, mouseX + 12, mouseY + 10,
                armed == Command.ATTACK ? 0xFFFF776E : 0xFFFFE29A, false);
        }
    }

    @Override
    public void renderOverlay(GuiGraphics graphics, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || context == null
            || CurrentColony.id(minecraft.player).filter(context.colony()::equals).isEmpty()) {
            return;
        }
        CombatProjection projection = new CombatProjection(minecraft);
        drawSelectedHealth(graphics, projection, partialTick);
        if (!active()) {
            drawRoute(graphics, projection, -1000, -1000, partialTick);
            drawVehicleRoutes(graphics, projection, -1000, -1000);
            drawFacilityOverlays(graphics, projection);
        }
    }

    // A selected facility's range rings and paths, as its selector's status last described them.
    private void drawFacilityOverlays(GuiGraphics graphics, CombatProjection projection) {
        Minecraft minecraft = Minecraft.getInstance();
        int[] budget = {MAX_ROUTE_SEGMENTS * 4};
        for (UUID id : facilities()) {
            var status = ClientUnits.facilityStatus(id);
            if (status.isEmpty()) {
                continue;
            }
            var card = status.get();
            int firstMarker = card.overlays().size() - card.markers().size();
            for (int i = 0; i < card.overlays().size(); i++) {
                var overlay = card.overlays().get(i);
                if (overlay instanceof Operating.Overlay.Ring ring) {
                    CombatProjection.Pixel previous = null;
                    for (int step = 0; step <= RING_STEPS; step++) {
                        double angle = Math.PI * 2 * step / RING_STEPS;
                        double x = ring.center().x + Math.cos(angle) * ring.radius();
                        double z = ring.center().z + Math.sin(angle) * ring.radius();
                        var pixel = projection.point(new Vec3(x, ground(minecraft, x, z, ring.center().y), z))
                            .orElse(null);
                        if (previous != null && pixel != null) {
                            segment(graphics, previous.x(), previous.y(), pixel.x(), pixel.y(), DRAFT, budget);
                        }
                        previous = pixel;
                    }
                } else if (overlay instanceof Operating.Overlay.Path line) {
                    CombatProjection.Pixel previous = null;
                    for (Vec3 point : line.points()) {
                        var pixel = projection.point(point).orElse(null);
                        if (previous != null && pixel != null) {
                            segment(graphics, previous.x(), previous.y(), pixel.x(), pixel.y(), PATH, budget);
                        }
                        previous = pixel;
                    }
                    if (line.endsAtMark()) {
                        Vec3 end = line.points().get(line.points().size() - 1);
                        if (i >= firstMarker && line.points().size() == 1) {
                            end = ClientCards.marker(card, card.markers().get(i - firstMarker), end);
                        }
                        projection.point(end).ifPresent(at -> {
                            // Moved by the pose, so a marker in motion does not step from one GUI pixel to the next.
                            graphics.pose().pushPose();
                            graphics.pose().translate((float) at.x(), (float) at.y(), 0);
                            outline(graphics, new CombatProjection.Rect(-5, -5, 5, 5), PATH);
                            outline(graphics, new CombatProjection.Rect(-1, -1, 1, 1), PATH);
                            graphics.pose().popPose();
                        });
                    }
                }
            }
        }
    }

    // The ring lies on the terrain where it is loaded, else level with the facility.
    private static double ground(Minecraft minecraft, double x, double z, double fallback) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (minecraft.level == null || !minecraft.level.hasChunk(bx >> 4, bz >> 4)) {
            return fallback;
        }
        int top = minecraft.level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
            bx, bz);
        return top <= minecraft.level.getMinBuildHeight() ? fallback : top + .1;
    }

    private void drawSelectedHealth(GuiGraphics graphics, CombatProjection projection, float partialTick) {
        int screenWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        int screenHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        for (UUID id : vehicles) {
            Entity vehicle = SEEN.get(id);
            Optional<UnitSnapshot.Unit> unit = unit(id);
            if (vehicle == null || unit.isEmpty()) {
                continue;
            }
            projection.bounds(vehicle.getBoundingBox()).ifPresent(bounds -> corners(graphics, bounds));
            Vec3 top = vehicle.getPosition(partialTick).add(0, vehicle.getBbHeight() + 0.3, 0);
            projection.point(top).ifPresent(pixel -> {
                int centerX = Mth.floor(pixel.x()), y = Mth.floor(pixel.y());
                if (centerX < -20 || centerX > screenWidth + 20 || y < -6 || y > screenHeight + 6) {
                    return;
                }
                var status = unit.get().status();
                float ratio = status.maxHealth() <= 0 ? 0 : (float) Mth.clamp(status.health() / status.maxHealth(), 0, 1);
                int left = centerX - 15;
                int color = ratio > .5F ? SELECTED : 0xFFFF776E;
                graphics.fill(left - 1, y - 1, left + 31, y + 4, ModeOverlays.color(CombatContent.MODE, 0xB0000000));
                graphics.fill(left, y, left + 30, y + 3, ModeOverlays.color(CombatContent.MODE, 0xFF592F2D));
                graphics.fill(left, y, left + Math.round(30 * ratio), y + 3,
                    ModeOverlays.color(CombatContent.MODE, color));
                if (status.maxEnergy() > 0) {
                    float energy = (float) Mth.clamp((double) status.energy() / status.maxEnergy(), 0, 1);
                    graphics.fill(left - 1, y + 4, left + 31, y + 7, ModeOverlays.color(CombatContent.MODE, 0xB0000000));
                    graphics.fill(left, y + 4, left + 30, y + 6, ModeOverlays.color(CombatContent.MODE, 0xFF243848));
                    graphics.fill(left, y + 4, left + Math.round(30 * energy), y + 6,
                        ModeOverlays.color(CombatContent.MODE, 0xFF6FB7E8));
                }
            });
        }
        for (UUID id : facilities()) {
            unit(id).flatMap(unit -> facilityBox(unit, partialTick)).flatMap(box -> box.bounds(projection))
                .ifPresent(bounds -> corners(graphics, bounds));
        }
        for (UUID id : selected) {
            LivingEntity resident = residents.get(id);
            if (resident == null) {
                continue;
            }
            Vec3 head = resident.getPosition(partialTick).add(0, resident.getBbHeight() + 0.18, 0);
            Optional<CombatProjection.Pixel> projected = projection.point(head);
            if (projected.isEmpty()) {
                continue;
            }
            int centerX = Mth.floor(projected.get().x()), y = Mth.floor(projected.get().y());
            if (centerX < -12 || centerX > screenWidth + 12 || y < -6 || y > screenHeight + 6) {
                continue;
            }
            int left = centerX - 9;
            int fill = Math.round(18 * Mth.clamp(resident.getHealth() / Math.max(1, resident.getMaxHealth()), 0, 1));
            int color = resident.getHealth() / Math.max(1, resident.getMaxHealth()) > .5F ? SELECTED : 0xFFFF776E;
            graphics.fill(left - 1, y - 1, left + 19, y + 4, ModeOverlays.color(CombatContent.MODE, 0xB0000000));
            graphics.fill(left, y, left + 18, y + 3, ModeOverlays.color(CombatContent.MODE, 0xFF592F2D));
            graphics.fill(left, y, left + fill, y + 3, ModeOverlays.color(CombatContent.MODE, color));
        }
    }

    private void drawFocusMarks(GuiGraphics graphics, CombatProjection projection, float partialTick) {
        Set<UUID> marked = ClientUnits.focusMarks();
        if (marked.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity.isAlive() && marked.contains(entity.getUUID())) {
                Vec3 head = entity.getPosition(partialTick).add(0, entity.getBbHeight() + .3, 0);
                projection.point(head).ifPresent(pixel -> outline(graphics,
                    new CombatProjection.Rect(pixel.x() - 4, pixel.y() - 4, pixel.x() + 4, pixel.y() + 4),
                    0xFFFF776E));
            }
        }
    }

    private void drawVehicleRoutes(GuiGraphics graphics, CombatProjection projection, int mouseX, int mouseY) {
        var minecraft = Minecraft.getInstance();
        int[] budget = {MAX_ROUTE_SEGMENTS};
        for (UUID id : vehicles) {
            var unit = unit(id);
            if (unit.isEmpty()) {
                continue;
            }
            var route = unit.get().status().route();
            // Shift queues places, and closes a loop at one already on the route, visited or not.
            boolean reviewing = active() && (Screen.hasControlDown() || Screen.hasShiftDown());
            if (route.current() < 0 && !reviewing) {
                continue;
            }
            CombatProjection.Pixel hull = WorldSpaces.world(minecraft.level, unit.get().position())
                .flatMap(projection::point).orElse(null);
            CombatProjection.Pixel previous = null;
            int first = Math.max(0, route.current());
            if (reviewing) {
                first = 0;
            } else if (route.cycleStart() >= 0) {
                first = Math.min(first, route.cycleStart());
            }
            int closing = reviewing ? nearWaypoint(mouseX, mouseY, route.points(), route.cycleStart() < 0) : -1;
            for (int index = first; index < route.points().size(); index++) {
                var pixel = WorldSpaces.world(minecraft.level, route.points().get(index))
                    .flatMap(at -> projection.point(at.add(0, .12, 0)));
                if (pixel.isEmpty()) {
                    previous = null;
                    continue;
                }
                var at = pixel.get();
                if (previous != null) {
                    segment(graphics, previous.x(), previous.y(), at.x(), at.y(), SELECTED, budget);
                }
                if (hull != null && index == route.current()) {
                    segment(graphics, hull.x(), hull.y(), at.x(), at.y(), SELECTED, budget);
                }
                outline(graphics, new CombatProjection.Rect(at.x() - 6, at.y() - 6, at.x() + 6, at.y() + 6),
                    closing == index ? DRAFT : SELECTED);
                graphics.drawString(minecraft.font, Integer.toString(index + 1), (int) at.x() + 6,
                    (int) at.y() - 4, SELECTED, true);
                previous = at;
            }
            if (previous != null && route.cycleStart() >= 0) {
                var start = WorldSpaces.world(minecraft.level, route.points().get(route.cycleStart()))
                    .flatMap(at -> projection.point(at.add(0, .12, 0)));
                if (start.isPresent()) {
                    segment(graphics, previous.x(), previous.y(), start.get().x(), start.get().y(), SELECTED, budget);
                }
            }
        }
    }

    /** The earlier place on a hull's route under the pointer, where queueing closes the loop. */
    private Optional<WorldPos> closing(UUID vehicle, double x, double y) {
        return unit(vehicle).map(unit -> unit.status().route()).flatMap(route -> {
            int index = nearWaypoint(x, y, route.points(), route.cycleStart() < 0);
            return index >= 0 && index < route.points().size() - 1 ? Optional.of(route.points().get(index))
                : Optional.empty();
        });
    }

    private void drawRoute(
        GuiGraphics graphics, CombatProjection projection, int mouseX, int mouseY, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (route.isEmpty()) {
            return;
        }
        var state = CombatPackets.state();
        boolean matchingCommand = routeCommandId != null && routeCommandId.equals(state.commandId());
        boolean complete = matchingCommand && state.routeComplete();
        boolean reviewing = active() && Screen.hasControlDown() && pendingReplacement == null;
        if (complete && !reviewing) {
            return;
        }
        int currentStop = matchingCommand && state.stop() >= 0 ? Mth.clamp(state.stop(), 0, route.size() - 1) : 0;
        int firstStop = reviewing ? 0 : currentStop;
        int[] segmentBudget = {MAX_ROUTE_SEGMENTS};
        int screenWidth = minecraft.getWindow().getGuiScaledWidth();
        int screenHeight = minecraft.getWindow().getGuiScaledHeight();
        CombatProjection.Pixel squadCenter = selectedCenter(projection, partialTick).orElse(null);
        CombatProjection.Pixel previous = reviewing ? null : squadCenter;
        int closing = reviewing ? nearWaypoint(mouseX, mouseY, route, routeOpen) : -1;
        if (!reviewing && previous == null) {
            previous =
                WorldSpaces.world(minecraft.level, route.get(currentStop))
                .flatMap(world -> projection.point(world.add(0, 0.12, 0)))
                .orElse(null);
        }
        if (reviewing && !complete && squadCenter != null) {
            WorldSpaces.world(minecraft.level, route.get(currentStop))
                .flatMap(world -> projection.point(world.add(0, 0.12, 0)))
                .ifPresent(
                target ->
                    segment(
                        graphics,
                        squadCenter.x(),
                        squadCenter.y(),
                        target.x(),
                        target.y(),
                        SELECTED,
                        segmentBudget));
        }
        int ghost = 0x638FEAC3;
        for (int index = firstStop; index < route.size(); index++) {
            Optional<Vec3> world = WorldSpaces.world(minecraft.level, route.get(index));
            Optional<CombatProjection.Pixel> point = world.flatMap(at -> projection.point(at.add(0, 0.12, 0)));
            if (point.isEmpty()) {
                previous = null;
                continue;
            }
            CombatProjection.Pixel at = point.get();
            boolean oldSegment = reviewing && (complete || index < currentStop);
            int pathColor = oldSegment ? ghost : SELECTED;
            if (previous != null) {
                segment(graphics, previous.x(), previous.y(), at.x(), at.y(), pathColor, segmentBudget);
            }
            if (at.x() >= -7 && at.x() <= screenWidth + 7 && at.y() >= -7 && at.y() <= screenHeight + 7) {
                int radius = 6;
                int color =
                    closing == index && index < route.size() - 1
                    ? DRAFT
                    : reviewing && (complete || index < currentStop) ? ghost : SELECTED;
                outline(
                    graphics,
                    new CombatProjection.Rect(at.x() - radius, at.y() - radius, at.x() + radius, at.y() + radius),
                    color);
                graphics.drawString(
                    minecraft.font, Integer.toString(index + 1), (int) at.x() + 6, (int) at.y() - 4,
                    ModeOverlays.color(CombatContent.MODE, color), true);
            }
            previous = at;
        }
        if (previous != null && cycleStart >= 0 && cycleStart < route.size()) {
            CombatProjection.Pixel last = previous;
            WorldSpaces.world(minecraft.level, route.get(cycleStart))
                .flatMap(world -> projection.point(world.add(0, .12, 0)))
                .ifPresent(
                first ->
                    segment(
                        graphics,
                        last.x(),
                        last.y(),
                        first.x(),
                        first.y(),
                        reviewing && complete ? ghost : SELECTED,
                        segmentBudget));
            for (int index = cycleStart + 1; index <= currentStop && index < route.size(); index++) {
                int nextIndex = index;
                WorldSpaces.world(minecraft.level, route.get(nextIndex - 1))
                    .flatMap(world -> projection.point(world.add(0, .12, 0)))
                    .ifPresent(
                    from ->
                        WorldSpaces.world(minecraft.level, route.get(nextIndex))
                            .flatMap(world -> projection.point(world.add(0, .12, 0)))
                            .ifPresent(
                            to ->
                                segment(
                                    graphics,
                                    from.x(),
                                    from.y(),
                                    to.x(),
                                    to.y(),
                                    SELECTED,
                                    segmentBudget)));
            }
        }
    }

    private Optional<CombatProjection.Pixel> selectedCenter(CombatProjection projection, float partialTick) {
        Vec3 center = Vec3.ZERO;
        int count = 0;
        for (UUID id : selected) {
            LivingEntity resident = residents.get(id);
            if (resident == null) {
                continue;
            }
            center = center.add(resident.getPosition(partialTick));
            count++;
        }
        return count == 0 ? Optional.empty() : projection.point(center.scale(1.0 / count).add(0, 0.12, 0));
    }

    /** Corner brackets around a selected vehicle's screen bounds. */
    private static void corners(GuiGraphics graphics, CombatProjection.Rect rect) {
        int color = ModeOverlays.color(CombatContent.MODE, SELECTED);
        int left = (int) rect.left(), top = (int) rect.top();
        int right = (int) Math.ceil(rect.right()), bottom = (int) Math.ceil(rect.bottom());
        int arm = Math.max(3, Math.min(10, Math.min(right - left, bottom - top) / 4));
        graphics.fill(left, top, left + arm, top + 1, color);
        graphics.fill(left, top, left + 1, top + arm, color);
        graphics.fill(right - arm, top, right + 1, top + 1, color);
        graphics.fill(right, top, right + 1, top + arm, color);
        graphics.fill(left, bottom, left + arm, bottom + 1, color);
        graphics.fill(left, bottom - arm, left + 1, bottom + 1, color);
        graphics.fill(right - arm, bottom, right + 1, bottom + 1, color);
        graphics.fill(right, bottom - arm, right + 1, bottom + 1, color);
    }

    private static void outline(GuiGraphics graphics, CombatProjection.Rect rect, int color) {
        color = ModeOverlays.color(CombatContent.MODE, color);
        int left = (int) rect.left(),
            top = (int) rect.top(),
            right = (int) Math.ceil(rect.right()),
            bottom = (int) Math.ceil(rect.bottom());
        graphics.fill(left, top, right + 1, top + 1, color);
        graphics.fill(left, bottom, right + 1, bottom + 1, color);
        graphics.fill(left, top, left + 1, bottom + 1, color);
        graphics.fill(right, top, right + 1, bottom + 1, color);
    }

    private static void segment(
        GuiGraphics graphics, double x1, double y1, double x2, double y2, int color, int[] segmentBudget) {
        if (segmentBudget[0] <= 0) {
            return;
        }
        double[] clipped = clipSegment(x1, y1, x2, y2, graphics.guiWidth(), graphics.guiHeight());
        if (clipped == null) {
            return;
        }
        segmentBudget[0]--;
        OverlayShapes.line(graphics, clipped[0], clipped[1], clipped[2], clipped[3], 2,
            ModeOverlays.color(CombatContent.MODE, color));
    }

    /** Liang-Barsky clip: invisible off-screen legs consume no segment budget. */
    private static double[] clipSegment(double x1, double y1, double x2, double y2, int width, int height) {
        double dx = x2 - x1, dy = y2 - y1;
        double[] t = {0.0, 1.0};
        if (!clip(-dx, x1, t)
            || !clip(dx, width - 1.0 - x1, t)
            || !clip(-dy, y1, t)
            || !clip(dy, height - 1.0 - y1, t)) {
            return null;
        }
        return new double[] {x1 + t[0] * dx, y1 + t[0] * dy, x1 + t[1] * dx, y1 + t[1] * dy};
    }

    private static boolean clip(double p, double q, double[] t) {
        if (p == 0.0) {
            return q >= 0.0;
        }
        double ratio = q / p;
        if (p < 0.0) {
            if (ratio > t[1]) {
                return false;
            }
            if (ratio > t[0]) {
                t[0] = ratio;
            }
        } else {
            if (ratio < t[0]) {
                return false;
            }
            if (ratio < t[1]) {
                t[1] = ratio;
            }
        }
        return true;
    }

    private void fail(String key, Object... args) {
        if (active()) {
            failureMessage = Component.translatable(key, args);
            failureUntil = Util.getMillis() + FAILURE_DURATION_MS;
        }
    }

    private Component visibleFailure() {
        return Util.getMillis() < failureUntil ? failureMessage : null;
    }

    private void clearFailure() {
        failureMessage = null;
        failureUntil = 0;
    }

    private void cancelPendingRoute() {
        pendingReplacement = null;
    }

    @Override
    public Component orders() {
        var state = CombatPackets.state();
        Component command = Component.translatable("folkways.rts.command." + state.command());
        Component phase = Component.translatable("folkways.rts.phase." + state.phase());
        if ("none".equals(state.result())) {
            return Component.translatable("folkways.rts.status", command, phase);
        }
        Component result = Component.translatable("folkways.rts.result." + state.result());
        return Component.translatable("folkways.rts.status_result", command, phase, result);
    }

    @Override
    public void cancel() {
        playerWalk.clear();
        playerSelected = false;
        dragging = false;
        clearFailure();
        attackMoveMode = false;
        armed = Command.NONE;
        facilityPick = null;
        cancelPendingRoute();
        CombatPackets.clearRoute();
        moveMarker = null;
        markerUntil = 0;
        requestIn = 0;
        if (Minecraft.getInstance().getConnection() != null) {
            CombatPackets.suspendControl();
        }
    }

    @Override
    public void cancelPointer() {
        dragging = false;
    }

    private void clearRoute() {
        route.clear();
        cycleStart = -1;
        routeOpen = false;
        routeAttackMove = false;
        routeCommandId = null;
        cancelPendingRoute();
        CombatPackets.clearRoute();
    }

    void movePlayer(net.minecraft.client.player.Input input) {
        if (Overhead.sendsPlayerPosition(Minecraft.getInstance().player)) {
            // The view's keyboard belongs to its camera. Only click-to-walk supplies body input.
            input.forwardImpulse = input.leftImpulse = 0;
            input.up = input.down = input.left = input.right = input.jumping = false;
        }
        if (active() && playerSelected && Minecraft.getInstance().player != null) {
            playerWalk.input(Minecraft.getInstance().player, input);
        } else {
            playerWalk.clear();
        }
    }

    void reset() {
        playerWalk.clear();
        playerSelected = false;
        recallingPlayer = false;
        SEEN.clear();
        clearFailure();
        if (Minecraft.getInstance().getConnection() != null) {
            CombatPackets.releaseControl();
        }
        dragging = false;
        clearRoute();
        selected.clear();
        vehicles.clear();
        shortcuts.clear();
        residents.clear();
        cards.reset();
        context = null;
        requestIn = 0;
        heartbeatIn = 0;
        controlRevision = -1;
        routeRevision = -1;
        CombatPackets.clearRoster();
        moveMarker = null;
        markerUntil = 0;
        attackMoveMode = false;
        armed = Command.NONE;
        facilityPick = null;
        routeAttackMove = false;
    }
}
