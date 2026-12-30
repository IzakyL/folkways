package io.github.izakyl.folkways.core.facility.api;

import io.github.izakyl.folkways.core.colony.api.Claim;
import io.github.izakyl.folkways.core.colony.api.ClaimRelease;
import io.github.izakyl.folkways.core.colony.api.Claimed;
import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.colony.api.ColonyView;
import io.github.izakyl.folkways.core.inventory.api.ColonyInventory;
import io.github.izakyl.folkways.core.inventory.api.StoreRule;
import io.github.izakyl.folkways.core.plan.api.Grown;
import io.github.izakyl.folkways.core.plan.api.Workshop;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.WorkRule;
import io.github.izakyl.folkways.core.transport.api.TransportPublication;
import io.github.izakyl.folkways.core.transport.api.TransportTravel;
import io.github.izakyl.folkways.core.work.api.Ending;
import io.github.izakyl.folkways.core.work.api.Stall;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/**
 * A colony with changes to its groups, settings and access lists that it has not taken yet. It reads as the colony
 * would with them, so whatever reads or changes these through a {@link Colony} works on a trial as it does on the
 * colony itself, and it can change nothing else. {@link #commit} hands the changes over all at once.
 */
public final class Trial implements Colony {
    private static final Set<ResourceLocation> KEPT =
        Set.of(ResidentGroups.ID, FacilityGroups.ID, ResidentSettings.ID, Operators.ID);

    private final Colony colony;
    private final Map<ResourceLocation, CompoundTag> bags = new HashMap<>();
    private final Map<ResourceLocation, Long> revisions = new HashMap<>();
    // Work rules are kept with each resident rather than by the colony, so a trial holds those apart.
    private final Map<UUID, Map<ResourceLocation, WorkRule>> personal = new LinkedHashMap<>();
    private final Map<UUID, Component> names = new HashMap<>();
    private long changes;

    /**
     * Whom a change reaches: how many residents, for each thing it changes. {@code fewer} and {@code more} count those
     * who lose or gain a facility, and {@code lost} holds every facility somebody loses. {@code idle} are the residents
     * left with no facility at all, and {@code deserted} the facilities left with nobody.
     */
    public record Effects(int equipment, int hours, int engage, int work, int fewer, int more, Set<UUID> lost,
                          Set<UUID> idle, Set<UUID> deserted) {
    }

    public Trial(Colony colony) {
        this.colony = colony instanceof Trial trial ? trial.colony : colony;
        if (colony instanceof Trial trial) {
            bags.putAll(trial.bags);
            revisions.putAll(trial.revisions);
            changes = trial.changes;
            names.putAll(trial.names);
            trial.personal.forEach((resident, rules) -> personal.put(resident, new HashMap<>(rules)));
        }
    }

    /** The colony itself. */
    public Colony colony() {
        return colony;
    }

    /** The colony behind this one, when it is a trial. */
    static Colony real(Colony colony) {
        return colony instanceof Trial trial ? trial.colony : colony;
    }

    /** A resident's own rule for a vocation as the trial has it, or none where the trial leaves it alone. */
    public Optional<WorkRule> personal(UUID resident, ResourceLocation vocation) {
        return Optional.ofNullable(personal.getOrDefault(resident, Map.of()).get(vocation));
    }

    public Map<UUID, Map<ResourceLocation, WorkRule>> personal() {
        return personal;
    }

    public void personal(UUID resident, ResourceLocation vocation, WorkRule rule) {
        personal.computeIfAbsent(resident, ignored -> new HashMap<>()).put(vocation, rule);
    }

    /** What a resident is to be called, where that is to change. */
    public Optional<Component> called(UUID resident) {
        return Optional.ofNullable(names.get(resident));
    }

    public void call(UUID resident, Component name) {
        names.put(resident, name);
    }

    /** Has the colony take all that it keeps itself. Residents' own rules and names are for the caller to hand to them. */
    public void commit() {
        if (!bags.isEmpty()) {
            ResidentSettings.changing(colony, () -> bags.forEach(colony::keep));
        }
    }

    /** Compares the trial with how the colony stands; {@code own} tells a resident's own rule for a vocation now. */
    public Effects effects(BiFunction<UUID, ResourceLocation, WorkRule> own) {
        ResidentSettings before = ResidentSettings.read(colony);
        ResidentSettings after = ResidentSettings.read(this);
        Operators open = Operators.read(colony);
        Operators limited = Operators.read(this);
        Set<ResourceLocation> vocations = new HashSet<>();
        for (Map<UUID, ResidentSettings.Level> each : List.of(before.levels(), after.levels())) {
            each.values().forEach(level -> vocations.addAll(level.work().keySet()));
        }
        personal.values().forEach(rules -> vocations.addAll(rules.keySet()));
        // Lists that did not change hold back whom they did before, and need no look at every facility.
        List<UUID> places = open.equals(limited) ? List.of() : Operations.all(colony).stream()
            .filter(Operating::operatorAssignment).map(Operating::id).toList();
        int equipment = 0, hours = 0, engage = 0, work = 0, fewer = 0, more = 0;
        Set<UUID> lost = new HashSet<>();
        Set<UUID> idle = new LinkedHashSet<>();
        Set<UUID> manned = new HashSet<>();
        for (var resident : colony.residents()) {
            UUID id = resident.id();
            equipment += count(!before.equipment(id).value().equals(after.equipment(id).value()));
            hours += count(!before.hours(id).value().equals(after.hours(id).value()));
            engage += count(!before.engage(id).value().equals(after.engage(id).value()));
            work += count(vocations.stream().anyMatch(vocation -> {
                WorkRule was = own.apply(id, vocation);
                return !was.over(before.work(id, vocation))
                    .equals(personal(id, vocation).orElse(was).over(after.work(id, vocation)));
            }));
            boolean loses = false, gains = false, some = false;
            for (UUID place : places) {
                boolean could = open.permissions(id).allows(place), can = limited.permissions(id).allows(place);
                gains |= can && !could;
                some |= can;
                if (can) {
                    manned.add(place);
                }
                if (could && !can) {
                    loses = true;
                    lost.add(place);
                }
            }
            fewer += count(loses);
            more += count(gains);
            if (loses && !some) {
                idle.add(id);
            }
        }
        Set<UUID> deserted = new LinkedHashSet<>(places);
        deserted.retainAll(lost);
        deserted.removeAll(manned);
        return new Effects(equipment, hours, engage, work, fewer, more, lost, idle, deserted);
    }

    private static int count(boolean changed) {
        return changed ? 1 : 0;
    }

    // ---------------------------------------------------------------- what the trial keeps apart

    @Override
    public void keep(ResourceLocation owner, CompoundTag tag) {
        if (!KEPT.contains(owner)) {
            throw untouchable();
        }
        bags.put(owner, tag.copy());
        // Never one of the colony's own revisions, which count up.
        revisions.put(owner, --changes);
    }

    @Override
    public CompoundTag kept(ResourceLocation owner) {
        CompoundTag bag = bags.get(owner);
        return bag == null ? colony.kept(owner) : bag.copy();
    }

    @Override
    public long keptRevision(ResourceLocation owner) {
        Long revision = revisions.get(owner);
        return revision == null ? colony.keptRevision(owner) : revision;
    }

    // ---------------------------------------------------------------- what is the colony's to tell

    @Override
    public UUID id() {
        return colony.id();
    }

    @Override
    public ColonyInventory inventory() {
        return colony.inventory();
    }

    @Override
    public List<Workshop> workshopsIn(ResourceKey<Level> dimension) {
        return colony.workshopsIn(dimension);
    }

    @Override
    public TransportTravel travel(ServerLevel level) {
        return colony.travel(level);
    }

    @Override
    public TransportPublication transports() {
        return colony.transports();
    }

    @Override
    public List<WorldPos> storesIn(ResourceKey<Level> dimension) {
        return colony.storesIn(dimension);
    }

    @Override
    public List<StoreRule> storeRules(WorldPos at) {
        return colony.storeRules(at);
    }

    @Override
    public Optional<UUID> holder(UUID node) {
        return colony.holder(node);
    }

    @Override
    public List<Stall> stallsIn(ResourceKey<Level> dimension) {
        return colony.stallsIn(dimension);
    }

    @Override
    public List<Claim> claims() {
        return colony.claims();
    }

    @Override
    public List<Claim> claims(ResourceLocation owner) {
        return colony.claims(owner);
    }

    @Override
    public Optional<Claim> claim(UUID claim) {
        return colony.claim(claim);
    }

    @Override
    public Optional<Claim> claimAt(WorldPos cell) {
        return colony.claimAt(cell);
    }

    @Override
    public Optional<Claim> claimOf(UUID entity) {
        return colony.claimOf(entity);
    }

    @Override
    public List<Resident> residents() {
        return colony.residents();
    }

    @Override
    public boolean isCarriedOff(UUID entity) {
        return colony.isCarriedOff(entity);
    }

    @Override
    public <T> Optional<T> service(ResourceLocation owner, Class<T> type) {
        return colony.service(owner, type);
    }

    @Override
    public List<ColonyView> views(MinecraftServer server) {
        return colony.views(server);
    }

    @Override
    public ColonyView view(ServerLevel level) {
        return colony.view(level);
    }

    // ---------------------------------------------------------------- what a trial may not do

    private static UnsupportedOperationException untouchable() {
        return new UnsupportedOperationException("a trial changes only groups, settings and access lists");
    }

    @Override
    public void publish(ResourceLocation owner, ResourceKey<Level> dimension, Collection<Workshop> workshops) {
        throw untouchable();
    }

    @Override
    public void publishTransport(ResourceLocation owner, ResourceKey<Level> dimension,
            Collection<TransportPublication.Offering> modes) {
        throw untouchable();
    }

    @Override
    public void stores(ResourceLocation owner, ResourceKey<Level> dimension, Collection<WorldPos> stores) {
        throw untouchable();
    }

    @Override
    public void rule(ResourceLocation owner, ResourceKey<Level> dimension, Collection<StoreRule> rules) {
        throw untouchable();
    }

    @Override
    public void submit(ResourceLocation owner, ResourceKey<Level> dimension, Grown work,
            BiConsumer<UUID, Ending> ended) {
        throw untouchable();
    }

    @Override
    public void withdraw(ResourceLocation owner, UUID node) {
        throw untouchable();
    }

    @Override
    public Optional<Claim> hold(ResourceLocation owner, Claimed what) {
        throw untouchable();
    }

    @Override
    public void putArea(UUID id, ResourceLocation owner, Claimed.Area area) {
        throw untouchable();
    }

    @Override
    public void release(UUID claim, ClaimRelease why) {
        throw untouchable();
    }

    @Override
    public void entered(Body body) {
        throw untouchable();
    }

    @Override
    public void exited(UUID entity) {
        throw untouchable();
    }

    @Override
    public void removed(UUID entity, Entity.RemovalReason reason) {
        throw untouchable();
    }

    @Override
    public void carriedOff(UUID entity) {
        throw untouchable();
    }

    @Override
    public void raze() {
        throw untouchable();
    }
}
