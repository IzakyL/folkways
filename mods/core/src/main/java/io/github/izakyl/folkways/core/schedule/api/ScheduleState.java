package io.github.izakyl.folkways.core.schedule.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * A colony's schedule rules: the shared plans, which plan each resident follows, and the personal overrides some
 * residents carry. A resident with an override keeps to it; every other resident follows the plan they are given,
 * or the standard day when they were given none. Every edit returns the state it would leave behind, so a caller
 * can refuse it and keep the one it had.
 */
public final class ScheduleState {

    public static final String REFUSED_UNKNOWN = "folkways.schedule.refusal.unknown";
    public static final String REFUSED_BUILT_IN = "folkways.schedule.refusal.built_in";
    public static final String REFUSED_IN_USE = "folkways.schedule.refusal.in_use";
    public static final String REFUSED_TAKEN = "folkways.schedule.refusal.taken";
    public static final String REFUSED_NAME = "folkways.schedule.refusal.name";
    public static final String REFUSED_SLOT = "folkways.schedule.refusal.slot";
    public static final String REFUSED_SLEEP_LIMIT = "folkways.schedule.refusal.sleep_limit";
    public static final String REFUSED_SLEEP_CONTIGUOUS = "folkways.schedule.refusal.sleep_contiguous";

    private static final String PLANS = "plans";
    private static final String ASSIGNED = "assigned";
    private static final String OVERRIDES = "overrides";
    private static final String ID = "id";
    private static final String KEY = "key";
    private static final String NAME = "name";
    private static final String SLOTS = "slots";

    private final Map<String, SchedulePlan> plans;
    private final Map<UUID, String> assigned;
    private final Map<UUID, String> overrides;

    private ScheduleState(Map<String, SchedulePlan> plans, Map<UUID, String> assigned,
            Map<UUID, String> overrides) {
        this.plans = plans;
        this.assigned = assigned;
        this.overrides = overrides;
    }

    /** The rules a colony starts with: the two built-in plans and nobody assigned. */
    public static ScheduleState fresh() {
        Map<String, SchedulePlan> plans = new LinkedHashMap<>();
        plans.put(SchedulePlan.STANDARD_ID, SchedulePlan.standard());
        plans.put(SchedulePlan.BALANCED_ID, SchedulePlan.balanced());
        return new ScheduleState(plans, Map.of(), Map.of());
    }

    /** The outcome of an edit: the state it would leave, or the reason it was refused. */
    public record Edit(ScheduleState state, String refusal) {

        public boolean applied() {
            return refusal.isEmpty();
        }

        static Edit of(ScheduleState state) {
            return new Edit(state, "");
        }

        static Edit refused(String reason) {
            return new Edit(null, reason);
        }
    }

    public List<SchedulePlan> plans() {
        return List.copyOf(plans.values());
    }

    public Optional<SchedulePlan> plan(String id) {
        return Optional.ofNullable(plans.get(id));
    }

    public boolean has(String id) {
        return plans.containsKey(id);
    }

    /** The plan a resident without one of their own follows. */
    public String defaultPlanId() {
        return plans.containsKey(SchedulePlan.STANDARD_ID)
            ? SchedulePlan.STANDARD_ID : plans.keySet().iterator().next();
    }

    /** The plan a resident follows, their own if they were given one. */
    public String planIdOf(UUID resident) {
        String given = assigned.get(resident);
        return given != null && plans.containsKey(given) ? given : defaultPlanId();
    }

    /** The plan a resident follows; never missing, even when the saved one is gone. */
    public SchedulePlan planOf(UUID resident) {
        return plans.getOrDefault(planIdOf(resident), SchedulePlan.standard());
    }

    public boolean overridden(UUID resident) {
        return overrides.containsKey(resident);
    }

    /** The resident's own ten slots, when they have any. */
    public Optional<String> overrideSlots(UUID resident) {
        return Optional.ofNullable(overrides.get(resident));
    }

    /** The ten slots this resident keeps to: their own, or their plan's. */
    public String slotsOf(UUID resident) {
        String own = overrides.get(resident);
        return own != null ? own : planOf(resident).slots();
    }

    /** What this resident does at a day time. */
    public ScheduleKind kindAt(UUID resident, long dayTime) {
        String slots = slotsOf(resident);
        return ScheduleKind.ofLetter(slots.charAt(ScheduleClock.slotOf(dayTime))).orElse(ScheduleKind.WORK);
    }

    /** How many of the day's slots this resident sleeps in. */
    public int sleepSlots(UUID resident) {
        return SchedulePlan.sleepCount(slotsOf(resident));
    }

    /** How many sleep slots short of a full night this resident's schedule leaves them: zero to three. */
    public int sleepDeficit(UUID resident) {
        return Math.max(0, ScheduleClock.MAX_SLEEP_SLOTS - sleepSlots(resident));
    }

    /** The ticks a full night of this resident's sleep run holds. */
    public int sleepRunTicks(UUID resident) {
        return sleepSlots(resident) * ScheduleClock.SLOT_TICKS;
    }

    /** The ticks left in the sleep run the day time falls in; zero when it falls outside sleep. */
    public int sleepTicksLeft(UUID resident, long dayTime) {
        String slots = slotsOf(resident);
        int slot = ScheduleClock.slotOf(dayTime);
        if (slots.charAt(slot) != ScheduleKind.SLEEP.letter()) {
            return 0;
        }
        int endSlot = ScheduleClock.next(slot);
        while (slots.charAt(endSlot) == ScheduleKind.SLEEP.letter()) {
            endSlot = ScheduleClock.next(endSlot);
        }
        long dayStart = Math.floorDiv(dayTime, (long) ScheduleClock.DAY_TICKS) * ScheduleClock.DAY_TICKS;
        long end = dayStart + ScheduleClock.tickOf(endSlot);
        if (end <= dayTime) {
            end += ScheduleClock.DAY_TICKS;
        }
        return (int) Math.max(1L, end - dayTime);
    }

    /**
     * The latest end of this resident's sleep run at or before the day time; empty when the schedule has no sleep.
     * A run that crosses the day boundary ends after midnight, and its end is read on the day it falls in.
     */
    public OptionalLong lastSleepEnd(UUID resident, long dayTime) {
        String slots = slotsOf(resident);
        int endSlot = -1;
        for (int slot = 0; slot < ScheduleClock.SLOTS; slot++) {
            if (slots.charAt(slot) == ScheduleKind.SLEEP.letter()
                    && slots.charAt(ScheduleClock.next(slot)) != ScheduleKind.SLEEP.letter()) {
                endSlot = ScheduleClock.next(slot);
                break;
            }
        }
        if (endSlot < 0) {
            return OptionalLong.empty();
        }
        long dayStart = Math.floorDiv(dayTime, (long) ScheduleClock.DAY_TICKS) * ScheduleClock.DAY_TICKS;
        long end = dayStart + ScheduleClock.tickOf(endSlot);
        if (end > dayTime) {
            end -= ScheduleClock.DAY_TICKS;
        }
        return OptionalLong.of(end);
    }

    /**
     * How many of these residents keep to a plan's slots: those who follow it, counting those who were given none
     * and take the default. A resident with slots of their own keeps to those, so a change to the plan never
     * reaches them and they do not hold it in use.
     */
    public int usedBy(String planId, Collection<UUID> residents) {
        int used = 0;
        for (UUID resident : residents) {
            if (!overridden(resident) && planIdOf(resident).equals(planId)) {
                used++;
            }
        }
        return used;
    }

    public Edit create(String id, String name) {
        if (id == null || id.isBlank() || plans.containsKey(id)) {
            return Edit.refused(REFUSED_TAKEN);
        }
        if (!SchedulePlan.nameable(name)) {
            return Edit.refused(REFUSED_NAME);
        }
        Map<String, SchedulePlan> next = new LinkedHashMap<>(plans);
        next.put(id, SchedulePlan.named(id, name));
        return Edit.of(with(next, assigned, overrides));
    }

    public Edit copy(String from, String id, String name) {
        SchedulePlan source = plans.get(from);
        if (source == null) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        if (id == null || id.isBlank() || plans.containsKey(id)) {
            return Edit.refused(REFUSED_TAKEN);
        }
        if (!SchedulePlan.nameable(name)) {
            return Edit.refused(REFUSED_NAME);
        }
        Map<String, SchedulePlan> next = new LinkedHashMap<>(plans);
        next.put(id, SchedulePlan.of(id, "", name, source.slots()));
        return Edit.of(with(next, assigned, overrides));
    }

    public Edit rename(String planId, String name) {
        SchedulePlan plan = plans.get(planId);
        if (plan == null) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        if (!SchedulePlan.nameable(name)) {
            return Edit.refused(REFUSED_NAME);
        }
        Map<String, SchedulePlan> next = new LinkedHashMap<>(plans);
        next.put(planId, plan.withName(name));
        return Edit.of(with(next, assigned, overrides));
    }

    /** Drops a plan nobody follows; a built-in plan stays, since new residents fall to it. */
    public Edit delete(String planId, Collection<UUID> residents) {
        SchedulePlan plan = plans.get(planId);
        if (plan == null) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        if (plan.builtIn()) {
            return Edit.refused(REFUSED_BUILT_IN);
        }
        if (usedBy(planId, residents) > 0) {
            return Edit.refused(REFUSED_IN_USE);
        }
        Map<String, SchedulePlan> next = new LinkedHashMap<>(plans);
        next.remove(planId);
        Map<UUID, String> kept = new LinkedHashMap<>(assigned);
        kept.values().removeIf(planId::equals);
        return Edit.of(with(next, kept, overrides));
    }

    public Edit assign(UUID resident, String planId) {
        if (resident == null || !plans.containsKey(planId)) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        if (planId.equals(assigned.get(resident)) || planId.equals(defaultPlanId()) && !assigned.containsKey(resident)) {
            return Edit.of(this);
        }
        Map<UUID, String> next = new LinkedHashMap<>(assigned);
        if (planId.equals(defaultPlanId())) {
            next.remove(resident);
        } else {
            next.put(resident, planId);
        }
        return Edit.of(with(plans, next, overrides));
    }

    public Edit setSlot(String planId, int slot, ScheduleKind kind) {
        SchedulePlan plan = plans.get(planId);
        if (plan == null) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        if (!ScheduleClock.editable(slot) || kind == null) {
            return Edit.refused(REFUSED_SLOT);
        }
        String changed = SchedulePlan.replace(plan.slots(), slot, kind);
        String refusal = SchedulePlan.sleepRefusal(changed);
        if (!refusal.isEmpty()) {
            return Edit.refused(refusal);
        }
        Map<String, SchedulePlan> next = new LinkedHashMap<>(plans);
        next.put(planId, plan.withSlot(slot, kind));
        return Edit.of(with(next, assigned, overrides));
    }

    /** Sets one of a resident's own slots, starting their override from the plan they follow. */
    public Edit override(UUID resident, int slot, ScheduleKind kind) {
        if (resident == null) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        if (!ScheduleClock.editable(slot) || kind == null) {
            return Edit.refused(REFUSED_SLOT);
        }
        String held = overrides.get(resident);
        String own = held != null ? held : planOf(resident).slots();
        if (held != null && own.charAt(slot) == kind.letter()) {
            return Edit.of(this);
        }
        String changed = SchedulePlan.replace(own, slot, kind);
        String refusal = SchedulePlan.sleepRefusal(changed);
        if (!refusal.isEmpty()) {
            return Edit.refused(refusal);
        }
        Map<UUID, String> updated = new LinkedHashMap<>(overrides);
        updated.put(resident, changed);
        return Edit.of(with(plans, assigned, updated));
    }

    /** Gives a resident back to the plan they follow. */
    public Edit restore(UUID resident) {
        if (resident == null || !overrides.containsKey(resident)) {
            return Edit.refused(REFUSED_UNKNOWN);
        }
        Map<UUID, String> next = new LinkedHashMap<>(overrides);
        next.remove(resident);
        return Edit.of(with(plans, assigned, next));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (SchedulePlan plan : plans.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putString(ID, plan.id());
            entry.putString(KEY, plan.key());
            entry.putString(NAME, plan.name());
            entry.putString(SLOTS, plan.slots());
            list.add(entry);
        }
        tag.put(PLANS, list);
        CompoundTag followers = new CompoundTag();
        assigned.forEach((resident, planId) -> followers.putString(resident.toString(), planId));
        tag.put(ASSIGNED, followers);
        CompoundTag own = new CompoundTag();
        overrides.forEach((resident, slots) -> own.putString(resident.toString(), slots));
        tag.put(OVERRIDES, own);
        return tag;
    }

    /**
     * Reads rules back, putting the two built-in plans and the fixed sleep block where they belong. A plan's key
     * comes from its id, not from the save, so a damaged bag can neither turn a built-in plan into one a player
     * made nor make a player's plan undeletable.
     */
    public static ScheduleState parse(CompoundTag tag) {
        Map<String, SchedulePlan> plans = new LinkedHashMap<>();
        for (Tag each : tag.getList(PLANS, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) each;
            String id = entry.getString(ID);
            if (id.isBlank() || plans.containsKey(id)) {
                continue;
            }
            plans.put(id, SchedulePlan.repaired(id, SchedulePlan.keyOf(id), entry.getString(NAME),
                entry.getString(SLOTS)));
        }
        for (SchedulePlan builtIn : List.of(SchedulePlan.standard(), SchedulePlan.balanced())) {
            plans.putIfAbsent(builtIn.id(), builtIn);
        }
        Map<UUID, String> assigned = new LinkedHashMap<>();
        CompoundTag followers = tag.getCompound(ASSIGNED);
        for (String key : followers.getAllKeys()) {
            String planId = followers.getString(key);
            UUID resident = uuid(key);
            if (resident != null && plans.containsKey(planId)) {
                assigned.put(resident, planId);
            }
        }
        Map<UUID, String> overrides = new LinkedHashMap<>();
        CompoundTag own = tag.getCompound(OVERRIDES);
        for (String key : own.getAllKeys()) {
            UUID resident = uuid(key);
            String slots = tenSlots(own.getString(key));
            if (resident != null && slots != null) {
                overrides.put(resident, slots);
            }
        }
        return new ScheduleState(plans, assigned, overrides);
    }

    /**
     * A saved override as ten slots: the old seven editable slots kept their fixed sleep block, so those three
     * sleep slots are put back where they always stood. Anything damaged or misshapen is dropped.
     */
    private static String tenSlots(String saved) {
        String slots;
        if (saved.length() == ScheduleClock.SLOTS) {
            slots = saved;
        } else if (saved.length() == ScheduleClock.SLOTS - ScheduleClock.MAX_SLEEP_SLOTS && workOrLeisure(saved)) {
            slots = saved + String.valueOf(ScheduleKind.SLEEP.letter()).repeat(ScheduleClock.MAX_SLEEP_SLOTS);
        } else {
            return null;
        }
        for (int slot = 0; slot < slots.length(); slot++) {
            if (ScheduleKind.ofLetter(slots.charAt(slot)).isEmpty()) {
                return null;
            }
        }
        return SchedulePlan.sleepRefusal(slots).isEmpty() ? slots : null;
    }

    private static boolean workOrLeisure(String slots) {
        for (int slot = 0; slot < slots.length(); slot++) {
            Optional<ScheduleKind> kind = ScheduleKind.ofLetter(slots.charAt(slot));
            if (kind.isEmpty() || kind.get() == ScheduleKind.SLEEP) {
                return false;
            }
        }
        return true;
    }

    private static UUID uuid(String key) {
        try {
            return UUID.fromString(key);
        } catch (IllegalArgumentException notOne) {
            return null;
        }
    }

    private static ScheduleState with(Map<String, SchedulePlan> plans, Map<UUID, String> assigned,
            Map<UUID, String> overrides) {
        return new ScheduleState(new LinkedHashMap<>(plans), new LinkedHashMap<>(assigned),
            new LinkedHashMap<>(overrides));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ScheduleState state && plans.equals(state.plans)
            && assigned.equals(state.assigned) && overrides.equals(state.overrides);
    }

    @Override
    public int hashCode() {
        return Objects.hash(plans, assigned, overrides);
    }

    /** The plans in the order they are listed, for a caller that walks them. */
    public List<String> ids() {
        return new ArrayList<>(plans.keySet());
    }
}
