package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.combat.api.Combatant;
import io.github.izakyl.folkways.core.combat.api.DefenseControl;
import io.github.izakyl.folkways.core.combat.api.Vehicles;
import io.github.izakyl.folkways.core.facility.api.control.Port.Operation;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.item.api.Goods;
import io.github.izakyl.folkways.core.item.api.ItemStacks;
import io.github.izakyl.folkways.core.plan.api.Delivery;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.internal.Shortfall;
import io.github.izakyl.folkways.core.plan.internal.Why;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Gait;
import io.github.izakyl.folkways.core.travel.api.Island;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.Faring;
import io.github.izakyl.folkways.core.travel.internal.Feet;
import io.github.izakyl.folkways.core.work.api.Disposition;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.LaborRefusal;
import io.github.izakyl.folkways.core.work.api.Manifest;
import io.github.izakyl.folkways.core.work.api.Need;
import io.github.izakyl.folkways.core.work.api.Node;
import io.github.izakyl.folkways.core.work.api.NodeSpec;
import io.github.izakyl.folkways.core.work.api.Outcome;
import io.github.izakyl.folkways.core.work.api.PersonalSupply;
import io.github.izakyl.folkways.core.work.api.ReservedInput;
import io.github.izakyl.folkways.core.work.api.Urge;
import io.github.izakyl.folkways.core.work.api.WorkSite;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.work.internal.TransferNode;
import io.github.izakyl.folkways.core.work.internal.TransferNode.Endpoint;
import io.github.izakyl.folkways.core.work.support.Staged;
import io.github.izakyl.folkways.core.world.api.Stand;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import io.github.izakyl.folkways.core.world.api.WorldSpaces;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Diverts personal requests to the same runner that owns the command, before they reach the weave. */
final class SquadSupply {
    private record Request(ResourceLocation owner, UUID resident, Node node, Need need, boolean local) { }
    private record Source(Stash store, Set<Stand> stands, ItemStack stack, double cost) { }

    private final ColonyData colony;
    private final Consumer<UUID> completed;
    private final Map<UUID, Request> requests = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, Request>> local = new HashMap<>();
    private final Map<UUID, Pickup> trips = new HashMap<>();
    private final Map<UUID, Long> retry = new HashMap<>();
    private final Map<UUID, Shortfall> missing = new LinkedHashMap<>();
    private Map<WorldPos, List<ReservedInput>> claims;
    private boolean changed;

    SquadSupply(ColonyData colony, Consumer<UUID> completed) {
        this.colony = colony;
        this.completed = completed;
    }

    boolean submitted(ResourceLocation owner, Grown work) {
        if (work.nodes().size() != 1 || !work.follows().isEmpty()) {
            return false;
        }
        Node node = work.nodes().get(0);
        if (!(node.spec().site() instanceof WorkSite.AtEntity site)) {
            return false;
        }
        Need need;
        if (node instanceof Delivery delivery && delivery.source().isEmpty()) {
            need = delivery.goods();
        } else if (node instanceof PersonalSupply && node.worker().filter(site.entity()::equals).isPresent()
                && node.spec().needs().size() == 1 && node.spec().needs().get(0).count() > 0) {
            need = node.spec().needs().get(0);
        } else {
            return false;
        }
        Request request = new Request(owner, site.entity(), node, need, controlled(site.entity()));
        requests.put(node.id(), request);
        if (request.local()) {
            local.computeIfAbsent(site.entity(), ignored -> new LinkedHashMap<>()).put(node.id(), request);
            retry.remove(site.entity());
        }
        return request.local();
    }

    private boolean controlled(UUID resident) {
        var control = DefenseControl.of(colony.works());
        return control.reserved(resident)
            || control.current(resident).filter(DefenseControl.Order::squadOrder).isPresent();
    }

    // Withdraw through the owning sweep on a change of control. It will read the actual deficit afresh,
    // including any stock that had already arrived, before asking again.
    void reconcile() {
        claims = null;
        if (requests.isEmpty()) {
            return;
        }
        List<Request> revoke = new ArrayList<>();
        for (Request request : requests.values()) {
            if (request.local() != controlled(request.resident())) {
                revoke.add(request);
            }
        }
        revoke.forEach(request -> colony.works().withdraw(request.owner(), request.node().id()));
    }

    boolean remove(UUID id) {
        Request request = requests.remove(id);
        if (request == null || !request.local()) {
            return false;
        }
        UUID resident = request.resident();
        var mine = local.get(resident);
        mine.remove(id);
        if (mine.isEmpty()) {
            local.remove(resident);
        }
        retry.remove(resident);
        Pickup active = trips.get(resident);
        if (active != null && active.request == request) {
            trips.remove(resident);
        }
        changed |= missing.remove(id) != null;
        return true;
    }

    boolean changed() {
        boolean result = changed;
        changed = false;
        return result;
    }

    List<Shortfall> including(List<Shortfall> planned) {
        if (missing.isEmpty()) {
            return planned;
        }
        List<Shortfall> all = new ArrayList<>(planned);
        all.addAll(missing.values());
        return all;
    }

    List<Urge> offer(ServerLevel level, Body body, List<Urge> offered) {
        var mine = local.get(body.id());
        if (mine == null || Vehicles.carried(body) || Combatant.get().engaged(body)) {
            return offered;
        }
        var order = DefenseControl.of(colony.works()).current(body.id()).orElse(null);
        if (order != null && !order.mayResupply()) {
            return offered;
        }
        Pickup pickup = trips.get(body.id());
        if (pickup == null) {
            if (level.getGameTime() < retry.getOrDefault(body.id(), 0L)) {
                return offered;
            }
            retry.put(body.id(), level.getGameTime() + 10);
            // One pass over the plan per tick with any searching members, shared by the whole squad.
            if (claims == null) {
                claims = new HashMap<>();
                for (ReservedInput claim : colony.works().reservedInputs(level)) {
                    claim.store().ifPresent(at -> claims.computeIfAbsent(at, key -> new ArrayList<>()).add(claim));
                }
            }
            for (Request request : mine.values()) {
                Source source = nearest(level, body, request);
                UUID id = request.node().id();
                if (source == null) {
                    changed |= missing.putIfAbsent(id, new Shortfall(request.need().spec(), request.need().count(),
                        id, Why.NO_SOURCE, List.of())) == null;
                    continue;
                }
                changed |= missing.remove(id) != null;
                pickup = new Pickup(request, source);
                break;
            }
        }
        if (pickup == null) {
            return offered;
        }
        List<Urge> result = new ArrayList<>(offered);
        result.add(pickup.urge(order != null));
        return result;
    }

    private Source nearest(ServerLevel level, Body body, Request request) {
        var ways = ColonyWays.of(colony, level);
        WorldPos here = Feet.of(body.mob());
        Island island = ways.island(here);
        Source best = null;
        for (var store : colony.inventory().snapshot().stores().values()) {
            if (!store.dimension().equals(level.dimension()) || !store.labor() || !store.usability().usable()
                    || store.state() != InventorySnapshot.State.OBSERVED || !StoreRule.takes(store.rules())
                    || !request.node().acceptsInput(store.stash())
                    || store.operations().values().stream().noneMatch(ops -> ops.contains(Operation.TAKE))) {
                continue;
            }
            ItemStack stack = available(store, request.need());
            if (stack.isEmpty()) {
                continue;
            }
            Set<WorldPos> pending = new LinkedHashSet<>();
            Set<WorldPos> goals = new LinkedHashSet<>();
            Set<Stand> stands = new LinkedHashSet<>();
            for (Stand stand : store.approach().taking()) {
                Island there = ways.island(stand.cell());
                if (island == null || there == null) {
                    pending.add(stand.cell());
                } else if (island.equals(there)) {
                    goals.add(stand.cell());
                    stands.add(stand);
                }
            }
            if (!pending.isEmpty()) {
                ways.journey(body.resident(), here, pending);
            }
            if (goals.isEmpty()) {
                continue;
            }
            Faring route = ways.reckon(body.resident(), here, goals);
            if (route instanceof Faring.No) {
                continue;
            }
            double cost = route instanceof Faring.Yes yes ? yes.by().ticks()
                : goals.stream().flatMap(at -> WorldSpaces.world(level, at).stream())
                    .mapToDouble(at -> body.mob().position().distanceTo(at) / Gait.BLOCKS_PER_TICK)
                    .min().orElse(Double.POSITIVE_INFINITY);
            if (best == null || cost < best.cost()) {
                best = new Source(store.stash(), stands, stack, cost);
            }
        }
        return best;
    }

    private ItemStack available(InventorySnapshot.Store store, Need need) {
        for (var entry : store.entries()) {
            ItemStack stack = entry.prototype();
            if (!Goods.matches(stack, need.spec())) {
                continue;
            }
            long left = entry.count();
            for (WorldPos alias : store.aliases()) {
                for (ReservedInput claim : claims.getOrDefault(alias, List.of())) {
                    if (Goods.matches(stack, claim.goods())) {
                        left -= claim.count();
                    }
                }
            }
            for (Pickup pickup : trips.values()) {
                if (pickup.source.store().equals(store.stash())
                        && ItemStacks.same(stack, pickup.source.stack())) {
                    left -= pickup.source.stack().getCount();
                }
            }
            if (left > 0) {
                return stack.copyWithCount((int) Math.min(stack.getMaxStackSize(), Math.min(left, need.count())));
            }
        }
        return ItemStack.EMPTY;
    }

    // The ordinary transfer checks the live port, rules and pack space and restores on failure. Only a
    // successful trip ends the request. A command interruption can therefore retry without losing the need.
    private final class Pickup implements Node, Staged {
        private final Request request;
        private final Source source;
        private final TransferNode transfer;

        Pickup(Request request, Source source) {
            this.request = request;
            this.source = source;
            transfer = TransferNode.at(Endpoint.store(source.store()), Endpoint.pack(request.resident()),
                new Manifest(List.of(source.stack()), List.of()), source.stands()).orElseThrow();
        }

        Urge urge(boolean commanded) {
            var id = PlatformIds.of("folkways_core", "supply/" + request.node().id());
            return new Urge(id, commanded ? Urge.DIRE + 1.5 : Urge.NOW, true, () -> {
                trips.put(request.resident(), this);
                return this;
            }, commanded ? Urge.Priority.CONTROL : Urge.Priority.ORDINARY).withPreemption(Disposition.END);
        }

        @Override
        public NodeSpec spec() {
            return transfer.spec();
        }

        @Override
        public Drawn draw(ServerLevel level, Worker who) {
            var ways = ColonyWays.of(colony, level);
            Island here = ways.island(Feet.of(who.body()));
            if (trips.get(request.resident()) != this || here == null
                    || source.stands().stream().noneMatch(stand -> here.equals(ways.island(stand.cell())))) {
                return new Short(LaborRefusal.NO_WAY_THERE);
            }
            return transfer.draw(level, who);
        }

        @Override
        public void restore(ServerLevel level, Worker who, List<ItemStack> goods) {
            transfer.restore(level, who, goods);
        }

        @Override
        public Outcome commit(ServerLevel level, Worker who) {
            return request.node() instanceof Delivery ? transfer.commit(level, who) : request.node().commit(level, who);
        }

        @Override
        public void ended(ServerLevel level, Ending how) {
            if (!trips.remove(request.resident(), this) || !(how instanceof Ending.Done)) {
                return;
            }
            remove(request.node().id());
            completed.accept(request.node().id());
            if (request.node() instanceof Delivery delivery) {
                delivery.arrived().accept(transfer.amount());
            }
            request.node().ended(level, how);
        }
    }
}
