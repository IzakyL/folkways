package io.github.izakyl.folkways.core.runtime;

import io.github.izakyl.folkways.core.colony.api.Equipment;
import io.github.izakyl.folkways.core.colony.api.KitRules;
import io.github.izakyl.folkways.core.facility.api.Operators;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfile;
import io.github.izakyl.folkways.core.equipment.api.EquipmentProfiles;
import io.github.izakyl.folkways.core.colony.internal.ColonyData;
import io.github.izakyl.folkways.core.inventory.api.InventorySnapshot;
import io.github.izakyl.folkways.core.facility.api.control.SlotSnapshot;
import io.github.izakyl.folkways.core.inventory.api.Stash;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.Port.Operation;
import io.github.izakyl.folkways.core.inventory.internal.ObservationBudget;
import io.github.izakyl.folkways.core.inventory.internal.Stands;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.plan.internal.Asks;
import io.github.izakyl.folkways.core.plan.internal.Crew;
import io.github.izakyl.folkways.core.plan.internal.Known;
import io.github.izakyl.folkways.core.plan.internal.Situation;
import io.github.izakyl.folkways.core.plan.internal.Stock;
import io.github.izakyl.folkways.core.schedule.api.ScheduleGate;
import io.github.izakyl.folkways.core.plan.internal.StorageTransport;
import io.github.izakyl.folkways.core.transport.api.TransportSnapshot;
import io.github.izakyl.folkways.core.transport.api.TransportTravel;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Licence;
import io.github.izakyl.folkways.core.transport.api.TransportPublication;
import io.github.izakyl.folkways.core.travel.internal.ColonyWays;
import io.github.izakyl.folkways.core.travel.internal.Feet;
import io.github.izakyl.folkways.core.travel.internal.Ways;
import io.github.izakyl.folkways.core.vocation.api.Vocation;
import io.github.izakyl.folkways.core.vocation.api.Vocations;
import io.github.izakyl.folkways.core.work.internal.Kit;
import io.github.izakyl.folkways.core.work.support.Tools;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class Survey {

    private static final int STEPS = 64;

    private static boolean sameStacks(List<ItemStack> one, List<ItemStack> other) {
        if (one.size() != other.size()) {
            return false;
        }
        for (int at = 0; at < one.size(); at++) {
            if (!ItemStack.matches(one.get(at), other.get(at))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameHand(Crew.Hand one, Crew.Hand other) {
        return one.who().routeKind().equals(other.who().routeKind())
            && one.at().realm().equals(other.at().realm()) && one.packCells() == other.packCells()
            && one.packCapacity() == other.packCapacity() && one.pace() == other.pace()
            && one.personalOnly() == other.personalOnly() && one.duty() == other.duty()
            && one.workTime() == other.workTime()
            && one.operators().equals(other.operators())
            && one.licences().equals(other.licences()) && sameStacks(one.tools(), other.tools())
            && sameStacks(one.cargo(), other.cargo()) && one.toolRules().equals(other.toolRules());
    }

    private ResourceKey<Level> dimension;
    private InventorySnapshot inventory;
    private InventorySnapshot.Version inventoryRead;
    private Supplier<TransportPublication> transports =
        () -> new TransportPublication(0, List.of());
    private LongSupplier transportVersion = () -> 0;
    private long at;
    private boolean waitingForInventory;
    private final Map<UUID, Crew.Hand> hands = new LinkedHashMap<>();
    private Set<UUID> reserved = Set.of();
    private Set<UUID> personalOnly = Set.of();
    private Map<UUID, Crew.Duty> offDuty = Map.of();
    private final Map<UUID, Long> licencesRead = new HashMap<>();
    private final Map<UUID, List<Equipment.Demand>> equipmentRead = new HashMap<>();
    private final Map<UUID, Boolean> suppliesRead = new HashMap<>();

    private final Set<Stash> looks = new LinkedHashSet<>();
    private final Set<UUID> handsOf = new LinkedHashSet<>();
    private final Set<UUID> residentsToRead = new LinkedHashSet<>();
    private boolean overHands;

    private Stock stock;
    private Stands stands;
    private final Set<Stash> transportStores = new LinkedHashSet<>();

    void asked(Asks asks) {
        overHands = asks.hands();
        looks.addAll(asks.looks());
        handsOf.addAll(asks.handsOf());
        residentsToRead.addAll(asks.handsOf());
    }

    void read(UUID resident) {
        handsOf.add(resident);
        residentsToRead.add(resident);
    }

    void reserved(Set<UUID> next) {
        rereadChanged(reserved, next);
        reserved = Set.copyOf(next);
    }

    void personalOnly(Set<UUID> next) {
        rereadChanged(personalOnly, next);
        personalOnly = Set.copyOf(next);
    }

    /** Residents outside their working hours, who stay in the crew only to put away what they carry. */
    void offDuty(Map<UUID, Crew.Duty> next) {
        Set<UUID> known = new LinkedHashSet<>(offDuty.keySet());
        known.addAll(next.keySet());
        known.stream().filter(id -> offDuty.get(id) != next.get(id)).forEach(handsOf::add);
        offDuty = Map.copyOf(next);
    }

    private void rereadChanged(Set<UUID> previous, Set<UUID> next) {
        for (UUID id : previous) {
            if (!next.contains(id)) {
                handsOf.add(id);
            }
        }
        for (UUID id : next) {
            if (!previous.contains(id)) {
                handsOf.add(id);
            }
        }
    }

    void forget(UUID resident) {
        hands.remove(resident);
        licencesRead.remove(resident);
        equipmentRead.remove(resident);
        suppliesRead.remove(resident);
        handsOf.remove(resident);
    }

    boolean answer(ServerLevel level, ColonyData colony, Map<UUID, Body> present, Consumer<Body> seen) {
        return answer(level, colony, present, (body, supply) -> seen.accept(body));
    }

    boolean answer(ServerLevel level, ColonyData colony, Map<UUID, Body> present, BiConsumer<Body, Boolean> seen) {
        return answer(level, colony, present, seen, ignored -> { });
    }

    boolean answer(ServerLevel level, ColonyData colony, Map<UUID, Body> present, BiConsumer<Body, Boolean> seen,
            Consumer<UUID> cargoChanged) {
        dimension = level.dimension();
        transports = () -> colony.works().transports().in(level.dimension());
        transportVersion = colony.works()::transportVersion;
        at = level.getGameTime();
        var toolRules = KitRules.snapshot(colony.works());
        var operators = Operators.read(colony.works());
        Ways ways = ColonyWays.of(colony, level);
        suppliesRead.keySet().retainAll(present.keySet());
        for (Body body : present.values()) {
            Crew.Hand prior = hands.get(body.id());
            if (prior != null && !prior.who().routeKind().equals(body.routeKind())) {
                handsOf.add(body.id());
            }
            if (prior != null && !prior.toolRules().equals(toolRules)) {
                handsOf.add(body.id());
            }
            boolean supply = KitRules.supplies(colony.works(), body);
            Boolean supplied = suppliesRead.put(body.id(), supply);
            if (supplied == null || supplied != supply) {
                handsOf.add(body.id());
            }
            if (Equipment.reconcile(colony.works(), body)) {
                handsOf.add(body.id());
            }
            Crew.Hand cached = hands.get(body.id());
            if (cached != null && moved(cached.at(), Feet.of(body.mob()), ways)) {
                handsOf.add(body.id());
            }
            // A slot boundary can take a hand out of work without touching anything else about it.
            if (cached != null && cached.workTime() != workTime(colony, level, body)) {
                handsOf.add(body.id());
            }
            // A setting can request missing clothing without changing the pack or native armor slots yet.
            // Re-read that hand so Kits can publish or withdraw its real clothing delivery.
            if (cached != null && !Equipment.wanted(colony.works(), body).equals(equipmentRead.get(body.id()))) {
                handsOf.add(body.id());
            }
            Long read = licencesRead.get(body.id());
            if (cached != null && (read == null || read != body.licences().revision()
                    || !cached.operators().equals(operators.permissions(body.id())))) {
                handsOf.add(body.id());
            }
        }
        for (Stash stash : looks) {
            colony.inventory().changed(stash);
        }
        looks.clear();
        residentsToRead.forEach(colony.inventory()::changedResident);
        residentsToRead.clear();
        colony.inventory().advance(level, colony.works(), present);
        InventorySnapshot next = colony.inventory().snapshot();
        waitingForInventory = next.coverage().membershipPending();
        if (waitingForInventory) {
            colony.inventory().ensureObserved();
        }
        for (var provider : next.coverage().providers().entrySet()) {
            if (!provider.getValue()) {
                colony.inventory().ensureObservedProvider(provider.getKey());
                waitingForInventory = true;
            }
        }
        for (InventorySnapshot.Store store : next.stores().values()) {
            if (store.storage() && store.dimension().equals(level.dimension())
                && store.state() != InventorySnapshot.State.OBSERVED) {
                colony.inventory().ensureObserved(store.stash());
                waitingForInventory = true;
            }
        }
        for (UUID id : present.keySet()) {
            InventorySnapshot.Resident resident = next.residents().get(id);
            if (resident == null || resident.state() != InventorySnapshot.State.OBSERVED) {
                colony.inventory().ensureObservedResident(id);
                waitingForInventory = true;
            }
        }
        boolean answered = inventoryRead == null
            ? !next.stores().isEmpty() || !next.residents().isEmpty() : !inventoryRead.equals(next.version());
        inventoryRead = next.version();
        if (answered) {
            changed();
            for (var entry : next.residents().entrySet()) {
                InventorySnapshot.Resident prior = inventory == null ? null : inventory.residents().get(entry.getKey());
                if (prior == null || !prior.version().equals(entry.getValue().version())) {
                    handsOf.add(entry.getKey());
                }
            }
        }
        inventory = next;
        if (overHands) {
            handsOf.addAll(present.keySet());
            hands.keySet().retainAll(present.keySet());
        }
        ObservationBudget budget = new ObservationBudget(STEPS);
        try {
            for (UUID resident : List.copyOf(handsOf)) {
                if (budget.spent()) {
                    break;
                }
                InventorySnapshot.Resident observed = inventory.residents().get(resident);
                if (present.containsKey(resident) && (observed == null
                    || observed.state() != InventorySnapshot.State.OBSERVED)) {
                    continue;
                }
                handsOf.remove(resident);
                answered |= readHand(colony, level, present.get(resident), resident, operators, ways, seen,
                    cargoChanged);
            }
        } finally {
            budget.pause();
        }
        return answered;
    }

    boolean waitingForInventory() {
        return waitingForInventory;
    }

    Known known(Ways ways, List<Workshop> workshops) {
        gather();
        Stock captured = stock;
        Stands approaches = stands;
        Set<Stash> candidates = Set.copyOf(transportStores);
        long capturedAt = at;
        ResourceKey<Level> capturedDimension = dimension;
        Supplier<TransportPublication> published = transports;
        return new Known(new Situation(ways, stock, workshops, stands, () -> {
            TransportPublication external = published.get();
            List<TransportPublication.Entry> entries = new ArrayList<>(external.entries());
            for (Stash store : candidates) {
                StorageTransport mode = new StorageTransport(store, captured,
                    approaches.around(store, Operation.PUT), approaches.around(store, Operation.TAKE));
                entries.add(new TransportPublication.Entry(StorageTransport.ID, capturedDimension,
                    new TransportPublication.Offering(mode,
                        new TransportSnapshot(capturedAt, capturedAt, TransportTravel.UNKNOWN, List.of()), true)));
            }
            return new TransportPublication(external.version(), entries);
        }, transportVersion, at),
            List.copyOf(hands.values()));
    }

    List<Crew.Hand> hands() {
        return List.copyOf(hands.values());
    }

    Stands stands() {
        gather();
        return stands;
    }

    private void gather() {
        if (stock != null) {
            return;
        }
        List<Stock.Holding> holdings = new ArrayList<>();
        Map<Stash, List<Stock.Holding>> workshopStock = new LinkedHashMap<>();
        Map<Stash, Room> rooms = new LinkedHashMap<>();
        Map<Stash, List<StoreRule>> rules = new LinkedHashMap<>();
        Map<Stash, Set<Item>> refused = new LinkedHashMap<>();
        Stands.Builder around = Stands.building();
        transportStores.clear();
        Set<Stash> direct = new LinkedHashSet<>();
        if (inventory != null) {
            for (InventorySnapshot.Store reading : inventory.stores().values()) {
                if (!reading.dimension().equals(dimension) || !reading.storage()
                    || reading.state() != InventorySnapshot.State.OBSERVED || !reading.usability().usable()) {
                    continue;
                }
                Stash where = reading.stash();
                if (!reading.labor()) {
                    workshopStock.put(where, reading.entries().stream()
                        .map(entry -> new Stock.Holding(where, entry.prototype(), entry.count())).toList());
                    continue;
                }
                for (var entry : reading.entries()) {
                    holdings.add(new Stock.Holding(where, entry.prototype(), entry.count()));
                }
                rooms.put(where, reading.room());
                if (reading.container()) {
                    direct.add(where);
                }
                List<StoreRule> permissions = new ArrayList<>(reading.rules());
                boolean takes = reading.operations().values().stream()
                    .anyMatch(ops -> ops.contains(Operation.TAKE));
                boolean puts = reading.operations().values().stream().anyMatch(ops -> ops.contains(Operation.PUT));
                if (!takes || !puts) {
                    permissions.add(new StoreRule.Access(where.pos(), takes, puts));
                }
                rules.put(where, permissions);
                if (reading.operations().size() > 1 && takes && puts
                        && StoreRule.takes(permissions) && StoreRule.stores(permissions)) {
                    transportStores.add(where);
                }
                refused.put(where, reading.refused());
                if (reading.approach().declared()) {
                    around.declared(where, takes ? reading.approach().taking() : Set.of(), reading.approach().putting());
                } else {
                    around.container(where, takes ? reading.approach().taking() : Set.of(), reading.approach().putting());
                }
            }
        }
        stock = Stock.observed(holdings, rooms, rules, refused, workshopStock, direct);
        stands = around.done();
    }

    /** Whether the resident's schedule leaves them free to take work at this moment of the day. */
    private static boolean workTime(ColonyData colony, ServerLevel level, Body body) {
        return body == null || ScheduleGate.workTime(colony.works(), level, body.resident());
    }

    // A drop can move a resident between islands without changing realm, inventory or licences.
    private static boolean moved(WorldPos from, WorldPos to, Ways ways) {
        return !from.equals(to) && (!from.sameRealm(to) || !Objects.equals(ways.island(from), ways.island(to)));
    }

    private boolean readHand(ColonyData colony, ServerLevel level, Body body, UUID resident, Operators operators,
            Ways ways, BiConsumer<Body, Boolean> seen, Consumer<UUID> cargoChanged) {
        if (body != null && reserved.contains(resident)) {
            seen.accept(body, false);
            return hands.remove(resident) != null;
        }
        if (body == null) {
            licencesRead.remove(resident);
            equipmentRead.remove(resident);
            suppliesRead.remove(resident);
            return hands.remove(resident) != null;
        }
        licencesRead.put(resident, body.licences().revision());
        equipmentRead.put(resident, Equipment.wanted(colony.works(), body));
        Kit kit = Kit.of(colony.works(), body);
        InventorySnapshot.Resident observed = inventory.residents().get(resident);
        List<ItemStack> contents = observed.pack().stream().map(SlotSnapshot::stackCopy)
            .filter(stack -> !stack.isEmpty()).toList();
        List<EquipmentProfile.Entry> carried = colony.works().service(EquipmentProfiles.ID, EquipmentProfiles.class)
            .flatMap(profiles -> profiles.assigned(resident)).map(EquipmentProfile::carried).orElseGet(List::of);
        List<ItemStack> tools = contents.stream().filter(stack -> kit.holds(stack)
            || (!Tools.sharedItem(stack) && carried.stream().anyMatch(entry -> entry.matches(stack))))
            .map(ItemStack::copy).toList();
        List<Licence> licences = new ArrayList<>();
        for (Vocation vocation : Vocations.all()) {
            body.licences().of(vocation).ifPresent(licences::add);
        }
        var space = io.github.izakyl.folkways.core.plan.api.PackSpace.of(body.pack(), kit.cargoIn(contents));
        Crew.Hand had = hands.put(resident, new Crew.Hand(
            body.resident(),
            Feet.of(body.mob()),
            space.free(),
            space.size(),
            pace(body),
            List.copyOf(licences),
            tools,
            Optional.empty(),
            kit.cargoIn(contents), KitRules.snapshot(colony.works()), space, personalOnly.contains(resident),
                operators.permissions(resident), offDuty.getOrDefault(resident, Crew.Duty.ON),
                workTime(colony, level, body)));
        Crew.Hand current = hands.get(resident);
        if (had != null && !current.cargo().isEmpty() && !sameStacks(had.cargo(), current.cargo())) {
            cargoChanged.accept(resident);
        }
        seen.accept(body, current.onDuty() && suppliesRead.getOrDefault(resident, true));
        return had == null || !sameHand(had, current) || moved(had.at(), current.at(), ways);
    }

    private void changed() {
        stock = null;
        stands = null;
    }

    private static double pace(Body body) {
        double base = body.mob().getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
        return base <= 0 ? 1.0 : body.mob().getAttributeValue(Attributes.MOVEMENT_SPEED) / base;
    }

}
