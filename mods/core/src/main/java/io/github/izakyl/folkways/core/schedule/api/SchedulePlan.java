package io.github.izakyl.folkways.core.schedule.api;

import java.util.Objects;
import net.minecraft.network.chat.Component;

/**
 * One shared schedule: ten slots, each work, leisure or sleep. Sleep may be placed anywhere, so long as it forms a
 * single unbroken run around the day, of at most three slots; the last slot and the first slot count as neighbours,
 * so a night may cross the day boundary. A plan of no work at all is as valid as any other.
 */
public final class SchedulePlan {

    public static final String STANDARD_ID = "standard";
    public static final String BALANCED_ID = "balanced";
    public static final String STANDARD_KEY = "folkways.schedule.plan.standard";
    public static final String BALANCED_KEY = "folkways.schedule.plan.balanced";
    public static final String STANDARD_SLOTS = "WWWWWWLSSS";
    public static final String BALANCED_SLOTS = "WWWWWLLSSS";

    private static final int NAME_LENGTH = 32;

    private final String id;
    private final String key;
    private final String name;
    private final String slots;

    private SchedulePlan(String id, String key, String name, String slots) {
        this.id = id;
        this.key = key;
        this.name = name;
        this.slots = slots;
    }

    /** A plan as it is meant to be held; anything that breaks the day's shape is refused. */
    public static SchedulePlan of(String id, String key, String name, String slots) {
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("A plan needs an id");
        }
        return new SchedulePlan(id, key == null ? "" : key, trimmed(name), checked(slots));
    }

    /**
     * A plan read back from a save: an unknown slot falls back to work, a row that is not ten slots long falls back
     * to the standard day, and a sleep block that is split or too long falls back to the standard day, so a damaged
     * bag can never invent a night.
     */
    public static SchedulePlan repaired(String id, String key, String name, String slots) {
        String source = slots != null && slots.length() == ScheduleClock.SLOTS ? slots : STANDARD_SLOTS;
        StringBuilder fixed = new StringBuilder(ScheduleClock.SLOTS);
        for (int slot = 0; slot < ScheduleClock.SLOTS; slot++) {
            fixed.append(ScheduleKind.ofLetter(source.charAt(slot)).map(ScheduleKind::letter)
                .orElse(ScheduleKind.WORK.letter()));
        }
        String mapped = fixed.toString();
        if (!sleepRefusal(mapped).isEmpty()) {
            mapped = STANDARD_SLOTS;
        }
        return of(id == null || id.isBlank() ? STANDARD_ID : id, key, name, mapped);
    }

    /** The translation key a built-in plan's id answers to; empty for any other id. */
    public static String keyOf(String id) {
        return STANDARD_ID.equals(id) ? STANDARD_KEY : BALANCED_ID.equals(id) ? BALANCED_KEY : "";
    }

    public static SchedulePlan standard() {
        return of(STANDARD_ID, STANDARD_KEY, "", STANDARD_SLOTS);
    }

    public static SchedulePlan balanced() {
        return of(BALANCED_ID, BALANCED_KEY, "", BALANCED_SLOTS);
    }

    /** A new plan of the player's own, starting from the standard day. */
    public static SchedulePlan named(String id, String name) {
        return of(id, "", name, STANDARD_SLOTS);
    }

    public String id() {
        return id;
    }

    /** The translation key of a built-in plan's name; empty for a plan the player made. */
    public String key() {
        return key;
    }

    /** The name the player gave the plan; empty while it still answers to its key. */
    public String name() {
        return name;
    }

    /** The ten slots as letters, work, leisure or sleep. */
    public String slots() {
        return slots;
    }

    public boolean builtIn() {
        return !key.isEmpty();
    }

    public ScheduleKind kind(int slot) {
        return ScheduleKind.ofLetter(slots.charAt(slot)).orElseThrow();
    }

    public int count(ScheduleKind kind) {
        int counted = 0;
        for (int slot = 0; slot < ScheduleClock.SLOTS; slot++) {
            if (kind(slot) == kind) {
                counted++;
            }
        }
        return counted;
    }

    /** How many sleep slots a row of ten holds. */
    public static int sleepCount(String slots) {
        int counted = 0;
        for (int slot = 0; slot < slots.length(); slot++) {
            if (slots.charAt(slot) == ScheduleKind.SLEEP.letter()) {
                counted++;
            }
        }
        return counted;
    }

    /**
     * Why a row of ten cannot hold the sleep it names: empty when its sleep is one unbroken run around the day of
     * at most three slots, otherwise the refusal key a player reads. The last slot is followed by the first, so a
     * night that crosses the day boundary is still one run.
     */
    public static String sleepRefusal(String slots) {
        if (sleepCount(slots) > ScheduleClock.MAX_SLEEP_SLOTS) {
            return ScheduleState.REFUSED_SLEEP_LIMIT;
        }
        int runs = 0;
        for (int slot = 0; slot < slots.length(); slot++) {
            char here = slots.charAt(slot);
            char before = slots.charAt(Math.floorMod(slot - 1, slots.length()));
            if (here == ScheduleKind.SLEEP.letter() && before != ScheduleKind.SLEEP.letter()) {
                runs++;
            }
        }
        return runs > 1 ? ScheduleState.REFUSED_SLEEP_CONTIGUOUS : "";
    }

    /** The plan's name as a player reads it. */
    public Component title() {
        return name.isEmpty() ? Component.translatable(key.isEmpty() ? STANDARD_KEY : key)
            : Component.literal(name);
    }

    /** The same plan with one slot set; any slot may be set, to any kind that keeps the sleep shape whole. */
    public SchedulePlan withSlot(int slot, ScheduleKind kind) {
        if (!ScheduleClock.editable(slot)) {
            throw new IllegalArgumentException("Slot " + slot + " is not one of the day's ten slots");
        }
        if (kind == null) {
            throw new IllegalArgumentException("A slot needs a kind");
        }
        String changed = replace(slots, slot, kind);
        String refusal = sleepRefusal(changed);
        if (!refusal.isEmpty()) {
            throw new IllegalArgumentException(refusal);
        }
        return new SchedulePlan(id, key, name, changed);
    }

    public static String replace(String slots, int slot, ScheduleKind kind) {
        StringBuilder next = new StringBuilder(slots);
        next.setCharAt(slot, kind.letter());
        return next.toString();
    }

    public SchedulePlan withName(String renamed) {
        return new SchedulePlan(id, key, trimmed(renamed), slots);
    }

    public static String trimmed(String name) {
        String plain = name == null ? "" : name.strip();
        return plain.length() <= NAME_LENGTH ? plain : plain.substring(0, NAME_LENGTH);
    }

    public static boolean nameable(String name) {
        return !trimmed(name).isEmpty();
    }

    private static String checked(String slots) {
        if (slots == null || slots.length() != ScheduleClock.SLOTS) {
            throw new IllegalArgumentException("A plan holds " + ScheduleClock.SLOTS + " slots, not " + slots);
        }
        for (int slot = 0; slot < ScheduleClock.SLOTS; slot++) {
            char letter = slots.charAt(slot);
            if (ScheduleKind.ofLetter(letter).isEmpty()) {
                throw new IllegalArgumentException("Unknown slot letter " + letter);
            }
        }
        String refusal = sleepRefusal(slots);
        if (!refusal.isEmpty()) {
            throw new IllegalArgumentException(refusal);
        }
        return slots;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof SchedulePlan plan && id.equals(plan.id) && key.equals(plan.key)
            && name.equals(plan.name) && slots.equals(plan.slots);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, key, name, slots);
    }

    @Override
    public String toString() {
        return id + "[" + slots + "]";
    }
}
