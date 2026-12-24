package io.github.izakyl.folkways.core.schedule.api;

import io.github.izakyl.folkways.core.colony.api.Colony;
import io.github.izakyl.folkways.core.resident.api.Resident;
import io.github.izakyl.folkways.core.resident.api.ResidentKind;
import io.github.izakyl.folkways.core.resident.api.ResidentKinds;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/**
 * A colony's schedule rules, kept in the colony bag {@code folkways_core:resident_schedule} and so saved with the
 * world on the server. An edit never reaches back into the slot it was made in: it is written beside the rules in
 * force and takes over at the next slot boundary, so the slot in hand keeps what it had. Reads cost one parse per
 * revision of the bag.
 */
public final class ResidentSchedules {

    public static final ResourceLocation ID =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "resident_schedule");

    private static final String NOW = "now";
    private static final String NEXT = "next";
    private static final String FROM = "from";

    private static final Map<Colony, Cached> CACHE = new WeakHashMap<>();

    private record Cached(long revision, ScheduleState live, ScheduleState pending, long from, boolean staged) {

        ScheduleState at(long dayTime) {
            return staged && ScheduleClock.absoluteSlot(dayTime) >= from ? pending : live;
        }

        ScheduleState latest() {
            return staged ? pending : live;
        }
    }

    /** What an edit leaves behind: the bag to keep, or the reason the edit was refused. */
    public record Outcome(CompoundTag bag, String refusal) {

        public boolean refused() {
            return !refusal.isEmpty();
        }

        public boolean changed() {
            return bag != null;
        }
    }

    private ResidentSchedules() {
    }

    /** The rules in force at a day time, with any edit that has reached its boundary already applied. */
    public static synchronized ScheduleState read(Colony colony, long dayTime) {
        return cached(colony).at(dayTime);
    }

    /** The rules a saved bag holds in force at a day time. */
    public static ScheduleState at(CompoundTag bag, long dayTime) {
        return parse(0L, bag).at(dayTime);
    }

    /**
     * The rules as they stand from the next slot on: the ones an edit left waiting, or the ones in force. A page
     * shows these, so that an edit is seen at once while it still waits for its boundary.
     */
    public static synchronized ScheduleState latest(Colony colony) {
        return cached(colony).latest();
    }

    /** The rules a saved bag holds from the next slot on. */
    public static ScheduleState latest(CompoundTag bag) {
        return parse(0L, bag).latest();
    }

    /** The slot, counted from day zero, at which an edit still waits to take over; empty when none waits. */
    public static synchronized Optional<Long> waitingFrom(Colony colony, long dayTime) {
        return waitingFrom(cached(colony), dayTime);
    }

    /** The slot, counted from day zero, at which an edit a saved bag holds still waits; empty when none waits. */
    public static Optional<Long> waitingFrom(CompoundTag bag, long dayTime) {
        return waitingFrom(parse(0L, bag), dayTime);
    }

    private static Optional<Long> waitingFrom(Cached cached, long dayTime) {
        return cached.staged() && ScheduleClock.absoluteSlot(dayTime) < cached.from()
            ? Optional.of(cached.from()) : Optional.empty();
    }

    private static Cached cached(Colony colony) {
        long revision = colony.keptRevision(ID);
        Cached cached = CACHE.get(colony);
        if (cached == null || cached.revision() != revision) {
            cached = parse(revision, colony.kept(ID));
            CACHE.put(colony, cached);
        }
        return cached;
    }

    /**
     * Rewrites a saved bag with an edit that takes over at the next slot boundary. Edits made within one slot pile
     * up on each other; an edit made after a boundary starts from what took over. A refused edit leaves the bag as
     * it was, and so does an edit that changes nothing.
     */
    public static Outcome rewritten(CompoundTag bag, long dayTime,
            Function<ScheduleState, ScheduleState.Edit> change) {
        long now = ScheduleClock.absoluteSlot(dayTime);
        boolean staged = bag.contains(NEXT, Tag.TAG_COMPOUND);
        long from = bag.getLong(FROM);
        boolean waiting = staged && now < from;
        CompoundTag inForce = staged && !waiting ? bag.getCompound(NEXT) : bag.getCompound(NOW);
        CompoundTag latest = staged ? bag.getCompound(NEXT) : bag.getCompound(NOW);
        ScheduleState base = ScheduleState.parse(latest);
        ScheduleState.Edit outcome = change.apply(base);
        if (!outcome.applied()) {
            return new Outcome(null, outcome.refusal());
        }
        if (outcome.state().equals(base)) {
            return new Outcome(null, "");
        }
        CompoundTag written = new CompoundTag();
        written.put(NOW, inForce);
        written.put(NEXT, outcome.state().save());
        written.putLong(FROM, waiting ? from : now + 1);
        return new Outcome(written, "");
    }

    /**
     * Applies an edit to the rules that will be in force from the next slot on, and says why when it was refused.
     */
    public static synchronized Optional<String> edit(Colony colony, long dayTime,
            Function<ScheduleState, ScheduleState.Edit> change) {
        Outcome outcome = rewritten(colony.kept(ID), dayTime, change);
        if (outcome.refused()) {
            return Optional.of(outcome.refusal());
        }
        if (outcome.changed()) {
            colony.keep(ID, outcome.bag());
            CACHE.remove(colony);
        }
        return Optional.empty();
    }

    /** The residents a schedule is kept for: the human ones the colony holds, loaded or not. */
    public static List<UUID> residentsOf(Colony colony) {
        List<UUID> residents = new ArrayList<>();
        for (Resident resident : colony.residents()) {
            if (ResidentKinds.of(resident.kind()).map(ResidentKind::workDefaults).orElse(false)) {
                residents.add(resident.id());
            }
        }
        return residents;
    }

    public static Optional<String> create(Colony colony, long dayTime, String name) {
        String id = UUID.randomUUID().toString();
        return edit(colony, dayTime, state -> state.create(id, name));
    }

    public static Optional<String> copy(Colony colony, long dayTime, String planId, String name) {
        String id = UUID.randomUUID().toString();
        return edit(colony, dayTime, state -> state.copy(planId, id, name));
    }

    public static Optional<String> rename(Colony colony, long dayTime, String planId, String name) {
        return edit(colony, dayTime, state -> state.rename(planId, name));
    }

    public static Optional<String> delete(Colony colony, long dayTime, String planId) {
        List<UUID> residents = residentsOf(colony);
        return edit(colony, dayTime, state -> state.delete(planId, residents));
    }

    public static Optional<String> assign(Colony colony, long dayTime, UUID resident, String planId) {
        return edit(colony, dayTime, state -> state.assign(resident, planId));
    }

    public static Optional<String> setSlot(Colony colony, long dayTime, String planId, int slot, ScheduleKind kind) {
        return edit(colony, dayTime, state -> state.setSlot(planId, slot, kind));
    }

    public static Optional<String> override(Colony colony, long dayTime, UUID resident, int slot, ScheduleKind kind) {
        return edit(colony, dayTime, state -> state.override(resident, slot, kind));
    }

    public static Optional<String> restore(Colony colony, long dayTime, UUID resident) {
        return edit(colony, dayTime, state -> state.restore(resident));
    }

    private static Cached parse(long revision, CompoundTag bag) {
        boolean staged = bag.contains(NEXT, Tag.TAG_COMPOUND);
        ScheduleState live = ScheduleState.parse(bag.getCompound(NOW));
        ScheduleState pending = staged ? ScheduleState.parse(bag.getCompound(NEXT)) : live;
        return new Cached(revision, live, pending, bag.getLong(FROM), staged);
    }
}
