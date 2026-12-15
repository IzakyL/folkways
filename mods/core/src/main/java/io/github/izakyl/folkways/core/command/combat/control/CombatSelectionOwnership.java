package io.github.izakyl.folkways.core.command.combat.control;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.combat.api.Commands;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.command.combat.command.ResidentCommands;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroup;
import io.github.izakyl.folkways.core.command.combat.group.UnitGroups;
import io.github.izakyl.folkways.core.command.combat.net.CombatPackets;
import io.github.izakyl.folkways.core.command.combat.net.FacilityOrders;
import io.github.izakyl.folkways.core.command.combat.net.SelectionOrders;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.Footing;
import io.github.izakyl.folkways.core.world.api.Realm;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Transient, server-authoritative selection and shortcut ownership. All access belongs to the server thread. */
public final class CombatSelectionOwnership {
    public static final int GROUPS = 10;
    public static final int PLAYER_GROUP = GROUPS - 1;
    public static final long LEASE_TICKS = 100;

    public record Snapshot(long revision, List<UUID> selection, List<List<UUID>> groups) {
        public Snapshot {
            selection = List.copyOf(selection);
            groups = groups.stream().map(List::copyOf).toList();
        }
    }

    private interface TrackedControl {
        boolean current(UUID resident);

        void release(UUID resident);
    }

    private final class GroupControl implements TrackedControl {
        private final UnitGroup group;
        private final UUID command;

        GroupControl(UnitGroup group, UUID command) {
            this.group = group;
            this.command = command;
        }

        public boolean current(UUID resident) {
            return UnitGroups.of(colony).ofResident(resident).filter(current -> current == group).isPresent()
                && group.commandId().filter(command::equals).isPresent();
        }

        public void release(UUID resident) {
            // A newer group, a new point route on this group, or a book-page deployment owns its
            // own controls.
            if (current(resident)) {
                // remove closes only this group's actual handle, whose identity cannot cancel an
                // individual replacement.
                group.remove(resident);
                if (group.members().isEmpty()) {
                    UnitGroups.of(colony).dissolve(group);
                }
            }
        }
    }

    private record AttackControl(ResidentCommands commands, ResidentCommands.Order order) implements TrackedControl {
        public boolean current(UUID resident) {
            return commands.current(resident).filter(current -> current == order).isPresent();
        }

        public void release(UUID ignored) {
            order.close();
        }
    }

    private record PlayerGuard(ResidentCommands commands, ResidentCommands.Order order) implements TrackedControl {

        public boolean current(UUID resident) {
            return commands.current(resident).filter(current -> current == order).isPresent();
        }

        public void release(UUID resident) {
            order.close();
        }
    }

    private static final class Context {
        final ServerPlayer player;
        final ServerLevel level;
        final Realm realm;
        final LinkedHashSet<UUID> selection = new LinkedHashSet<>();
        final List<LinkedHashSet<UUID>> groups = new ArrayList<>();
        final Map<UUID, Entity> vehicles = new LinkedHashMap<>();
        final Map<UUID, Body> bodies = new LinkedHashMap<>();
        // Facilities are shared: selecting one claims nothing, so they never enter `owners`.
        final Set<UUID> facilities = new LinkedHashSet<>();
        final Map<UUID, TrackedControl> controls = new LinkedHashMap<>();
        WorldPos guardAnchor;
        long nextGuardUpdate;
        long until;
        boolean suspended;

        Context(ServerPlayer player) {
            this.player = player;
            level = player.serverLevel();
            realm = WorldSpaces.at(player).realm();
            for (int i = 0; i < GROUPS; i++) {
                groups.add(new LinkedHashSet<>());
            }
        }

        Set<UUID> members() {
            Set<UUID> all = new LinkedHashSet<>(selection);
            groups.forEach(all::addAll);
            return all;
        }
    }

    private final Colony colony;
    private final MinecraftServer server;
    private final Map<UUID, Context> contexts = new HashMap<>();
    private final Map<UUID, UUID> owners = new HashMap<>();
    // Retain revision tombstones after release so delayed acknowledgements cannot restore an old
    // selection.
    private final Map<UUID, Long> revisions = new HashMap<>();
    private long prunedAt = Long.MIN_VALUE;
    private boolean pruning;

    CombatSelectionOwnership(Colony colony, MinecraftServer server) {
        this.colony = colony;
        this.server = server;
    }

    public static CombatSelectionOwnership of(Colony colony) {
        return colony.service(SelectionControlContent.ID, CombatSelectionOwnership.class).orElseThrow();
    }

    /** Partially accepts available members; a forged, unloaded or already-owned UUID never becomes owned. */
    public boolean select(ServerPlayer player, List<UUID> members) {
        requireThread();
        if (members.size() > CombatPackets.MAX_MEMBERS || !authorized(player)) {
            return false;
        }
        Context context = context(player);
        Set<UUID> accepted = new LinkedHashSet<>();
        Set<UUID> facilities = new LinkedHashSet<>();
        for (UUID id : members) {
            vehicle(player, id).filter(candidate -> available(player, id)).ifPresent(candidate -> {
                accepted.add(id);
                context.vehicles.put(id, candidate);
            });
            if (FacilityOrders.selectable(player, colony, id)) {
                facilities.add(id);
            }
            body(player, id)
                .filter(candidate -> claimable(player, candidate))
                .ifPresent(
                candidate -> {
                    accepted.add(id);
                    context.bodies.put(id, candidate);
                });
        }
        // Facilities only on their own, each a tab of the card from above: a selection with residents or vehicles drops
        // them.
        if (!facilities.isEmpty() && accepted.isEmpty()) {
            accepted.addAll(facilities);
            context.facilities.addAll(facilities);
        }
        if (!context.selection.equals(accepted)) {
            context.selection.clear();
            context.selection.addAll(accepted);
            changed(player.getUUID());
        }
        reconcile(context);
        activate(context);
        return true;
    }

    /** Exact-set toggle: repeated binding clears just that shortcut, preserving the visible selection. */
    public boolean bindGroup(ServerPlayer player, int slot) {
        requireThread();
        if (slot < 0 || slot >= GROUPS || !authorized(player)) {
            return false;
        }
        Context context = context(player);
        Set<UUID> group = context.groups.get(slot);
        Set<UUID> requested = slot == PLAYER_GROUP ? context.selection.stream()
            .filter(context.bodies::containsKey).collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new))
            : Set.copyOf(context.selection);
        Set<UUID> next = group.equals(requested) ? Set.of() : requested;
        if (!group.equals(next)) {
            group.clear();
            group.addAll(next);
            if (slot == PLAYER_GROUP) {
                context.guardAnchor = null;
                for (UUID id : List.copyOf(context.controls.keySet())) {
                    if (!group.contains(id) && context.controls.get(id) instanceof PlayerGuard guard) {
                        context.controls.remove(id);
                        guard.release(id);
                    }
                }
            }
            changed(player.getUUID());
        }
        reconcile(context);
        activate(context);
        return true;
    }

    public boolean recallGroup(ServerPlayer player, int slot) {
        requireThread();
        if (slot < 0 || slot >= GROUPS || !authorized(player)) {
            return false;
        }
        Context context = context(player);
        Set<UUID> group = slot == PLAYER_GROUP ? Set.of() : context.groups.get(slot);
        if (!context.selection.equals(group)) {
            context.selection.clear();
            context.selection.addAll(group);
            changed(player.getUUID());
        }
        reconcile(context);
        activate(context);
        return true;
    }

    /** Renew only the existing authoritative state; clients cannot supply a union through a heartbeat. */
    public boolean heartbeat(ServerPlayer player) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        if (context == null || !valid(context) || context.members().isEmpty()) {
            return false;
        }
        renew(context);
        return true;
    }

    /** Leaving interaction retains only current accepted commands and the existing shortcut references. */
    public boolean suspend(ServerPlayer player) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        if (context == null || !valid(context)) {
            return false;
        }
        suspend(context);
        return true;
    }

    private void suspend(Context context) {
        boolean changedSelection =
            context.selection.removeIf(
            id -> {
                TrackedControl control = context.controls.get(id);
                return control == null || !control.current(id);
            });
        if (!context.suspended || changedSelection) {
            changed(context.player.getUUID());
        }
        context.suspended = true;
        // This is still the old selection/shortcut union, not a permanent third mission reference.
        reconcile(context);
    }

    public void clearContext(ServerPlayer player) {
        requireThread();
        clear(player.getUUID());
    }

    /** Atomically forget the selected residents from every reference before releasing their tracked controls. */
    public boolean releaseSelected(ServerPlayer player, List<UUID> residents) {
        requireThread();
        if (!authorized(player)) {
            return false;
        }
        prune();
        Context context = contexts.get(player.getUUID());
        Set<UUID> selected = new LinkedHashSet<>(residents);
        if (context == null
            || !valid(context)
            || selected.isEmpty()
            || !context.selection.containsAll(selected)
            || selected.stream().anyMatch(id -> !context.facilities.contains(id)
                && !player.getUUID().equals(owners.get(id)))) {
            return false;
        }
        context.selection.removeAll(selected);
        if (context.groups.get(PLAYER_GROUP).removeAll(selected)) {
            context.guardAnchor = null;
        }
        context.groups.forEach(group -> group.removeAll(selected));
        changed(player.getUUID());
        reconcile(context);
        activate(context);
        return true;
    }

    public Snapshot snapshot(ServerPlayer player) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        return new Snapshot(
            revisions.getOrDefault(player.getUUID(), 0L),
            context == null ? List.of() : List.copyOf(context.selection),
            context == null
            ? Collections.nCopies(GROUPS, List.of())
            : context.groups.stream().map(group -> List.copyOf(group)).toList());
    }

    public boolean owns(ServerPlayer player, Body body) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        return context != null
            && valid(context)
            && player.getUUID().equals(owners.get(body.id()))
            && context.bodies.get(body.id()) == body
            && body(player, body.id()).filter(found -> found == body).isPresent();
    }

    public boolean selected(ServerPlayer player, Body body) {
        return owns(player, body) && contexts.get(player.getUUID()).selection.contains(body.id());
    }

    public boolean canSelect(ServerPlayer player, Body candidate) {
        requireThread();
        prune();
        return authorized(player)
            && body(player, candidate.id()).filter(found -> found == candidate).isPresent()
            && claimable(player, candidate);
    }

    /** Ownership check for persisted groups, including members that are currently unloaded. */
    public boolean available(ServerPlayer player, UUID resident) {
        requireThread();
        prune();
        UUID owner = owners.get(resident);
        return authorized(player) && (owner == null || owner.equals(player.getUUID()));
    }

    /** Record only a newly accepted RTS command generation, never a pre-existing autonomous command. */
    public void trackGroup(ServerPlayer player, UnitGroup group) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        UUID command = group.commandId().orElseThrow(() -> new IllegalArgumentException("not an active group command"));
        if (context == null
            || !authorized(player)
            || !valid(context)
            || group.members().isEmpty()
            || group.members().stream()
            .anyMatch(
            id ->
                !player.getUUID().equals(owners.get(id))
                    || UnitGroups.of(colony)
                    .ofResident(id)
                    .filter(current -> current == group)
                    .isEmpty())) {
            throw new IllegalArgumentException("RTS group is not controlled by this session");
        }
        TrackedControl control = new GroupControl(group, command);
        if (context.groups.get(PLAYER_GROUP).removeAll(group.members())) {
            changed(player.getUUID());
        }
        group.members().forEach(id -> context.controls.put(id, control));
        activate(context);
    }

    /** Track the exact accepted attack handles; closing an old handle cannot release a later replacement. */
    public void trackAttack(ServerPlayer player, List<ResidentCommands.Order> orders) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        if (context == null
            || !authorized(player)
            || !valid(context)
            || orders.isEmpty()
            || orders.stream()
            .anyMatch(
            order ->
                order.mode() != ResidentCommands.Mode.ATTACK
                    || !player.getUUID().equals(owners.get(order.resident()))
                    || ResidentCommands.of(colony)
                    .current(order.resident())
                    .filter(current -> current == order)
                    .isEmpty())) {
            throw new IllegalArgumentException("RTS attacks are not controlled by this session");
        }
        if (context.groups.get(PLAYER_GROUP).removeAll(orders.stream().map(ResidentCommands.Order::resident).toList())) {
            changed(player.getUUID());
        }
        orders.forEach(
            order -> context.controls.put(order.resident(), new AttackControl(ResidentCommands.of(colony), order)));
        activate(context);
    }

    private boolean claimable(ServerPlayer player, Body body) {
        UUID owner = owners.get(body.id());
        return owner == null || owner.equals(player.getUUID());
    }

    private Context context(ServerPlayer player) {
        // Mutating selection/shortcut operations recheck current owners even after this tick's
        // cached scan.
        // A keeper who just lost authority cannot block a new claimant until the next simulation
        // tick.
        prune(true);
        // Choosing a different colony keeps the previous session's cancellation boundary.
        for (Colony other : Colonies.all(server)) {
            if (!other.id().equals(colony.id())) {
                other.service(SelectionControlContent.ID, CombatSelectionOwnership.class)
                    .ifPresent(service -> service.clear(player.getUUID()));
            }
        }
        return contexts.computeIfAbsent(player.getUUID(), ignored -> new Context(player));
    }

    private boolean authorized(ServerPlayer player) {
        return player.getServer() == server
            && !player.isRemoved()
            && SelectionOrders.authorized(player, colony.id()).isPresent();
    }

    private Optional<Body> body(ServerPlayer player, UUID id) {
        return Optional.ofNullable(player.serverLevel().getEntity(id))
            .flatMap(Bodies::of)
            .filter(
            body ->
                Commands.commandable(body)
                    && (!body.mob().isPassenger() || Vehicles.carried(body)
                        || Vehicles.of(body.mob().getVehicle()).isEmpty())
                    && colony.claimOf(id).isPresent()
                    && body.colonyId().filter(colony.id()::equals).isPresent()
                    && WorldSpaces.at(body.mob()).sameRealm(WorldSpaces.at(player)));
    }

    private Optional<Entity> vehicle(ServerPlayer player, UUID id) {
        return Optional.ofNullable(player.serverLevel().getEntity(id))
            .filter(Entity::isAlive)
            .filter(entity -> WorldSpaces.at(entity).sameRealm(WorldSpaces.at(player)))
            .filter(entity -> Vehicles.availableTo(player, colony.id(), entity))
            .filter(entity -> entity.getPassengers().stream().allMatch(passenger -> Bodies.of(passenger)
                .filter(body -> body.colonyId().filter(colony.id()::equals).isPresent()).isPresent()));
    }

    public boolean selectedVehicle(ServerPlayer player, Entity entity) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        return context != null && valid(context) && context.selection.contains(entity.getUUID())
            && context.vehicles.get(entity.getUUID()) == entity
            && player.getUUID().equals(owners.get(entity.getUUID()))
            && vehicle(player, entity.getUUID()).filter(found -> found == entity).isPresent();
    }

    public void trackVehicle(ServerPlayer player, Entity entity, Vehicles.Order order) {
        if (!selectedVehicle(player, entity)) {
            return;
        }
        contexts.get(player.getUUID()).controls.put(entity.getUUID(), new TrackedControl() {
            public boolean current(UUID id) {
                return vehicle(player, id).filter(found -> found == entity).isPresent()
                    && Vehicles.of(entity).orElseThrow().status(entity).route().points().equals(order.points());
            }

            public void release(UUID id) {
                if (current(id)) {
                    Vehicles.of(entity).orElseThrow().order(entity, new Vehicles.Order(Vehicles.Action.STOP,
                        List.of(), -1, Optional.empty(), Optional.empty()));
                }
            }
        });
    }

    private void renew(Context context) {
        context.until = now() + LEASE_TICKS;
    }

    private void activate(Context context) {
        if (context.suspended) {
            changed(context.player.getUUID());
        }
        context.suspended = false;
        renew(context);
    }

    private long now() {
        return server.overworld().getGameTime();
    }

    private void changed(UUID player) {
        revisions.merge(player, 1L, Long::sum);
    }

    private void reconcile(Context context) {
        UUID player = context.player.getUUID();
        Set<UUID> members = context.members();
        // Publish the exact union before releasing controls: release callbacks may query this
        // service again.
        owners.entrySet().removeIf(entry -> entry.getValue().equals(player) && !members.contains(entry.getKey()));
        context.bodies.keySet().retainAll(members);
        context.vehicles.keySet().retainAll(members);
        context.facilities.retainAll(members);
        members.stream().filter(id -> !context.facilities.contains(id)).forEach(id -> owners.put(id, player));
        for (UUID id : List.copyOf(context.controls.keySet())) {
            if (!members.contains(id) || context.controls.get(id) instanceof PlayerGuard
                    && !context.groups.get(PLAYER_GROUP).contains(id)) {
                context.controls.remove(id).release(id);
            }
        }
    }

    private void clear(UUID player) {
        Context context = contexts.remove(player);
        owners.entrySet().removeIf(entry -> entry.getValue().equals(player));
        if (context != null) {
            changed(player);
            context.controls.forEach((resident, control) -> control.release(resident));
        }
    }

    /** The facilities this player has selected now, for their live readings. */
    public List<UUID> selectedFacilities(ServerPlayer player) {
        requireThread();
        prune();
        Context context = contexts.get(player.getUUID());
        return context == null || !valid(context) ? List.of()
            : context.selection.stream().filter(context.facilities::contains).toList();
    }

    private void forgetFacility(Context context, UUID facility) {
        context.selection.remove(facility);
        context.groups.forEach(group -> group.remove(facility));
        context.facilities.remove(facility);
        changed(context.player.getUUID());
    }

    /** Following a passenger into the vehicle window must not disband their squad on deselection. */
    public void passenger(UUID resident) {
        requireThread();
        Context context = contexts.get(owners.get(resident));
        if (context != null && context.controls.get(resident) instanceof GroupControl) {
            context.controls.remove(resident);
        }
    }

    /** Transfer a resident out of individual selection, including shortcut and old command reservations. */
    public void releaseResident(UUID resident) {
        removed(resident);
    }

    void removed(UUID resident) {
        requireThread();
        UUID player = owners.remove(resident);
        Context context = contexts.get(player);
        if (context == null) {
            return;
        }
        TrackedControl control = context.controls.remove(resident);
        context.selection.remove(resident);
        if (context.groups.get(PLAYER_GROUP).remove(resident)) {
            context.guardAnchor = null;
        }
        context.groups.forEach(group -> group.remove(resident));
        context.bodies.remove(resident);
        context.vehicles.remove(resident);
        changed(player);
        if (control != null) {
            control.release(resident);
        }
    }

    private boolean valid(Context context) {
        ServerPlayer player = context.player;
        return player.getServer() == server
            && SelectionOrders.continuing(player, colony.id()).isPresent()
            && player.serverLevel() == context.level
            && WorldSpaces.at(player).realm().equals(context.realm);
    }

    private void prune() {
        prune(false);
    }

    private void prune(boolean fresh) {
        long tick = now();
        // Runner/kit/roster reads share one scan per game tick. Mutators maintain the maps
        // synchronously,
        // and explicit selection mutations force a new scan before acquiring anybody else's old
        // ownership.
        // Tracked-control cleanup can call group callbacks which read us again; never recurse into
        // that scan.
        if (pruning || !fresh && prunedAt == tick) {
            return;
        }
        pruning = true;
        try {
            for (Context context : List.copyOf(contexts.values())) {
                ServerPlayer player = context.player;
                if (contexts.get(player.getUUID()) != context) {
                    continue;
                }
                if (!valid(context)) {
                    clear(player.getUUID());
                    continue;
                }
                // The short lease belongs to input. Accepted orders and shortcuts continue while
                // their actual keeper remains valid; an old heartbeat cannot reactivate selection.
                if (context.suspended || context.until <= tick) {
                    suspend(context);
                }
                for (UUID id : List.copyOf(context.members())) {
                    if (context.facilities.contains(id)) {
                        if (!FacilityOrders.selectable(player, colony, id)) {
                            forgetFacility(context, id);
                        }
                        continue;
                    }
                    if (body(player, id).filter(found -> found == context.bodies.get(id)).isEmpty()
                        && vehicle(player, id).filter(found -> found == context.vehicles.get(id)).isEmpty()) {
                        removed(id);
                    }
                }
            }
            prunedAt = tick;
        } finally {
            pruning = false;
        }
    }

    List<Urge> urges(Worker who) {
        prune();
        return owners.containsKey(who.resident().id()) ? List.of(Urge.reserve(SelectionControlContent.ID)) : List.of();
    }

    boolean reserved(Body body) {
        return reserved(body.id());
    }

    /** A live selection or shortcut keeps this loaded resident available for its controlling player. */
    public boolean reserved(UUID resident) {
        requireThread();
        prune();
        return owners.containsKey(resident);
    }

    void tick(MinecraftServer ignored) {
        prune();
        for (Context context : List.copyOf(contexts.values())) {
            updatePlayerGuards(context);
        }
    }

    private void updatePlayerGuards(Context context) {
        Set<UUID> guards = context.groups.get(PLAYER_GROUP);
        if (guards.isEmpty() || now() < context.nextGuardUpdate) {
            return;
        }
        context.nextGuardUpdate = now() + 20;
        WorldPos anchor = WorldSpaces.at(context.player);
        if (context.guardAnchor != null && context.guardAnchor.sameRealm(anchor)
                && context.guardAnchor.cell().distSqr(anchor.cell()) < 4
                && guards.stream().allMatch(id -> context.controls.get(id) instanceof PlayerGuard guard
                    && guard.current(id))) {
            return;
        }
        context.guardAnchor = anchor;
        ResidentCommands commands = ResidentCommands.of(colony);
        int count = guards.size();
        int at = 0;
        double radius = Math.max(3, count / Math.PI);
        for (UUID id : guards) {
            Body body = context.bodies.get(id);
            double angle = 2 * Math.PI * at++ / count;
            Vec3 facing = new Vec3(Math.cos(angle), 0, Math.sin(angle));
            BlockPos cell = anchor.cell().offset((int) Math.round(radius * facing.x), 0,
                (int) Math.round(radius * facing.z));
            if (body == null) {
                continue;
            }
            for (int dy : new int[]{0, 1, -1, 2, -2}) {
                WorldPos destination = anchor.at(cell.offset(0, dy, 0));
                if (!destination.in(context.level) || !context.level.hasChunkAt(destination.block(context.level))
                        || !Footing.withFeetAt(context.level, destination.block(context.level))) {
                    continue;
                }
                try {
                    commands.validate(body, destination);
                    UnitGroups groups = UnitGroups.of(colony);
                    groups.ofResident(id).ifPresent(previous -> {
                        previous.remove(id);
                        if (previous.members().isEmpty()) {
                            groups.dissolve(previous);
                        }
                    });
                    ResidentCommands.Order order = commands.guard(body, destination, facing).deliberateGuard();
                    context.controls.put(id, new PlayerGuard(commands, order));
                } catch (IllegalArgumentException | IllegalStateException rejected) {
                    // The player or resident may be in terrain where a temporary guard slot cannot be reached.
                }
                break;
            }
        }
    }

    void close() {
        contexts.clear();
        owners.clear();
        revisions.clear();
        prunedAt = Long.MIN_VALUE;
    }

    private void requireThread() {
        if (!server.isSameThread()) {
            throw new IllegalStateException("selection ownership belongs to the server thread");
        }
    }
}
