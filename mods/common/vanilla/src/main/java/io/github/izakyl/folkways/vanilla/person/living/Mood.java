package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

// Long-lived experiences, independent of which action currently owns the resident.
final class Mood {
    static final int DAY = 24000;
    private static final int RECENT = 8;
    record Event(String reason, int amount, long at) { }
    final List<Event> events = new ArrayList<>();
    double value = 60;
    double leisure = 60;
    long lastTick = -1;

    /**
     * What the last sleep was like: the bedroom's grade, or none for want of a bed, and the comfort outside its door.
     * It holds wherever the resident goes until the next sleep.
     */
    record Lodging(Optional<HousingRooms.Grade> bedroom, double comfort) {
        static final Lodging BEDLESS = new Lodging(Optional.empty(), 0);
        private static final int BEDLESS_MOOD = -12;

        int mood() {
            return bedroom.map(grade -> grade.mood).orElse(BEDLESS_MOOD);
        }

        private CompoundTag save() {
            Writer saved = Writer.of().decimal("comfort", (float) comfort);
            bedroom.ifPresent(grade -> saved.string("bedroom", grade.name().toLowerCase(Locale.ROOT)));
            return saved.tag();
        }

        private static Lodging load(Reader reader) {
            return new Lodging(reader.string("bedroom").map(name ->
                HousingRooms.Grade.valueOf(name.toUpperCase(Locale.ROOT))), reader.decimal("comfort").orElseThrow());
        }
    }

    // Empty until the first sleep.
    Optional<Lodging> lodging = Optional.empty();

    enum Stacking { REFRESH, GROUPS }

    enum Kind {
        ATTACKED("attacked", "safety", DAY), CHATTED("chatted", "social", DAY),
        RESTED("rested", "rest", DAY), FINE_MEAL("fineMeal", "food", DAY),
        DINED("dined", "dining", DAY), DRANK("drank", "drink", DAY),
        MEAL("meal", "food", 2 * DAY, Stacking.GROUPS),
        CHITCHAT("chitchat", "social", 8 * DAY), DEEP_TALK("deepTalk", "social", 12 * DAY),
        SLIGHT("slight", "social", 8 * DAY), WORKED_TOGETHER("workedTogether", "social", 10 * DAY),
        HELPED("helped", "social", 12 * DAY), ARGUMENT("argument", "social", DAY),
        SAW_HURT("sawHurt", "social", DAY), SAW_DIE("sawDie", "social", 4 * DAY);

        final String id;
        final String reason;
        final int duration;
        final Stacking stacking;

        Kind(String id, String reason, int duration) {
            this(id, reason, duration, Stacking.REFRESH);
        }

        Kind(String id, String reason, int duration, Stacking stacking) {
            this.id = id;
            this.reason = reason;
            this.duration = duration;
            this.stacking = stacking;
        }

        String translationKey() {
            return "folkways.mood.memory." + id;
        }
    }

    record Memory(Kind kind, String group, int amount, long start, Optional<UUID> about) {
        Memory(Kind kind, String group, int amount, long start) {
            this(kind, group, amount, start, Optional.empty());
        }

        int opinion(long now) {
            if (kind.ordinal() < Kind.CHITCHAT.ordinal() || kind.ordinal() > Kind.HELPED.ordinal()) {
                return 0;
            }
            return (int) Math.round(amount * Math.min(1, remaining(now) / (double) kind.duration * 2));
        }

        long remaining(long now) {
            return Math.max(0, kind.duration - (now - start));
        }
    }

    record Contribution(String id, String key, int amount, long remaining) { }

    private final List<Memory> memories = new ArrayList<>();
    List<Contribution> situations = List.of();
    List<Contribution> experiences = List.of();
    private long companySince = Long.MIN_VALUE;

    // Refresh for single events; distinct meal groups stack up to the seven possible groups.
    void remember(Kind kind, int amount, long now) {
        remember(kind, "", amount, now);
    }

    void meal(String group, long now) {
        remember(Kind.MEAL, group, 4, now);
    }

    void remember(Kind kind, String group, int amount, long now) {
        memories.removeIf(memory -> memory.kind == kind
            && (kind.stacking == Stacking.REFRESH || memory.group.equals(group)));
        if (kind.stacking == Stacking.REFRESH || memories.stream().filter(memory -> memory.kind == kind).count() < 7) {
            memories.add(new Memory(kind, group, amount, now));
        }
    }

    void remember(Kind kind, UUID about, int amount, long now) {
        memories.removeIf(memory -> memory.about.isPresent() && memory.remaining(now) == 0);
        var matching = memories.stream().filter(memory -> memory.kind == kind && memory.about.equals(Optional.of(about)))
            .sorted(java.util.Comparator.comparingLong(Memory::start)).toList();
        int cap = kind == Kind.CHITCHAT || kind == Kind.WORKED_TOGETHER ? 5 : kind == Kind.DEEP_TALK ? 4 : 1;
        if (matching.size() >= cap) {
            memories.remove(matching.get(0));
        }
        memories.add(new Memory(kind, "", amount, now, Optional.of(about)));
    }

    List<Memory> about(UUID resident, long now) {
        return memories.stream().filter(memory -> memory.about.equals(Optional.of(resident)) && memory.remaining(now) > 0)
            .toList();
    }

    long since(Kind kind) {
        return memories.stream().filter(memory -> memory.kind == kind).mapToLong(Memory::start)
            .findFirst().orElse(-DAY);
    }

    long sinceId(String id) {
        return memories.stream().filter(memory -> memory.kind.id.equals(id)).mapToLong(Memory::start)
            .max().orElse(-DAY);
    }

    String groupOf(String id) {
        return memories.stream().filter(memory -> memory.kind.id.equals(id)).findFirst()
            .map(Memory::group).orElse("");
    }

    private int amount(Kind kind, long now) {
        return memories.stream().filter(memory -> memory.kind == kind && memory.remaining(now) > 0)
            .mapToInt(Memory::amount).findFirst().orElse(0);
    }

    long nextBreak;
    long activityDay = -1;
    final Map<String, Integer> repetitions = new HashMap<>();
    Map<String, Integer> reasons = Map.of();

    static double speed(double mood) {
        if (mood <= 40) { return 0.75 + mood * 0.005; }
        if (mood <= 60) { return 0.95 + (mood - 40) * 0.0025; }
        if (mood <= 80) { return 1.0 + (mood - 60) * 0.005; }
        return 1.10 + (mood - 80) * 0.0025;
    }

    static int leisureMood(double leisure) {
        return (int) Math.round(leisure < 40 ? -6 + leisure * 0.15
            : leisure < 70 ? 0 : (leisure - 70) / 6);
    }

    int step(long now, int food, int fatigue, int home, double safety, boolean uncomfortable) {
        return step(now, food, fatigue, home, safety, uncomfortable, 1.0, 0);
    }

    // What happened in this step: above zero when a reason rose into a bonus, below when one fell into a penalty.
    // A bonus wearing off or a penalty healing is no event, leisure and safety's shadow drift rather than happen,
    // and the first step after a load has nothing to compare against.
    int step(long now, int food, int fatigue, int home, double safety, boolean uncomfortable,
              double discomfort, int reassurance) {
        return step(now, food, fatigue, home, safety, uncomfortable, discomfort, reassurance, 0);
    }

    int step(long now, int food, int fatigue, int home, double safety, boolean uncomfortable,
              double discomfort, int reassurance, int environment) {
        return step(now, food, fatigue, home, safety, uncomfortable, discomfort, reassurance, environment,
            1, 1, 1, 0);
    }

    int step(long now, int food, int fatigue, int home, double safety, boolean uncomfortable,
              double discomfort, int reassurance, int environment, double safetyWeight,
              double comfortWeight, double fineWeight, int personaMood) {
        if (companySince == Long.MIN_VALUE && since(Kind.CHATTED) < 0) {
            companySince = now - DAY;
        }
        long elapsed = lastTick < 0 ? 0 : Math.min(200L, Math.max(0L, now - lastTick));
        // Nobody lives through the time their chunk is unloaded, so they have not gone without company for it either.
        long away = lastTick < 0 ? 0 : now - lastTick - elapsed;
        if (away > 0) {
            companySince = Math.max(companySince, since(Kind.CHATTED)) + away;
        }
        lastTick = now;
        leisure = Math.max(0, leisure - elapsed * 50.0 / DAY);
        memories.removeIf(memory -> (memory.kind == Kind.MEAL || memory.about.isPresent()) && memory.remaining(now) == 0);
        List<Contribution> current = new ArrayList<>();
        List<Contribution> remembered = new ArrayList<>();
        int fine = food <= 4 ? 0 : (int) Math.round(amount(Kind.FINE_MEAL, now) * fineWeight);
        int varied = food > 4 && fine == 0 && memories.stream().filter(memory -> memory.kind == Kind.MEAL)
            .count() >= 3 ? 4 : 0;
        situation(current, "food", food <= 4 ? (int) Math.round(-15 * discomfort) : 0);
        experience(remembered, Kind.FINE_MEAL, fine, now);
        if (varied > 0) {
            long[] remaining = memories.stream().filter(memory -> memory.kind == Kind.MEAL)
                .mapToLong(memory -> memory.remaining(now)).sorted().toArray();
            long until = remaining[remaining.length - 3];
            remembered.add(new Contribution("meal", Kind.MEAL.translationKey(), varied, until));
        }
        experience(remembered, Kind.DINED, amount(Kind.DINED, now), now);
        experience(remembered, Kind.DRANK, amount(Kind.DRANK, now), now);
        situation(current, "housing", home < 0 ? (int) Math.round(home * discomfort) : home);
        situation(current, "rest", fatigue >= Rest.SPENT ? -10 : fatigue > Rest.SLEEPY ? -5 : 0);
        experience(remembered, Kind.RESTED, fatigue > Rest.SLEEPY ? 0 : amount(Kind.RESTED, now), now);
        situation(current, "leisure", leisureMood(leisure));
        long chatted = Math.max(companySince, since(Kind.CHATTED));
        situation(current, "social", now - chatted > DAY * 2L ? -4 : 0);
        experience(remembered, Kind.CHATTED, amount(Kind.CHATTED, now), now);
        double shadow = Math.max(0, 1.0 - (now - since(Kind.ATTACKED)) * (1.0 + reassurance / 10.0) / DAY);
        double field = Mth.clamp(safety, 0, 4);
        int safetyMood = (int) Math.round((field * 1.5 + Math.min(1, field / 2) * reassurance) * safetyWeight);
        situation(current, "safety", safetyMood);
        experience(remembered, Kind.ATTACKED, -(int) Math.round(12 * shadow * safetyWeight), now);
        situation(current, "environment", (int) Math.round(environment * comfortWeight * (environment < 0 ? discomfort : 1)));
        if (personaMood != 0) {
            situation(current, "traits", personaMood);
        }
        for (Kind kind : List.of(Kind.ARGUMENT, Kind.SAW_HURT, Kind.SAW_DIE)) {
            int amount = memories.stream().filter(memory -> memory.kind == kind).mapToInt(Memory::amount).min().orElse(0);
            experience(remembered, kind, amount, now);
        }
        situations = List.copyOf(current);
        experiences = List.copyOf(remembered);
        Map<String, Integer> parts = new LinkedHashMap<>();
        for (String reason : List.of("food", "dining", "drink", "housing", "rest", "leisure", "social", "safety", "environment")) {
            parts.put(reason, 0);
        }
        current.forEach(part -> parts.merge(part.id, part.amount, Integer::sum));
        remembered.forEach(part -> {
            String reason = java.util.Arrays.stream(Kind.values()).filter(kind -> kind.id.equals(part.id))
                .findFirst().orElseThrow().reason;
            parts.merge(reason, part.amount, Integer::sum);
        });
        int shift = 0;
        if (!reasons.isEmpty()) {
            for (Map.Entry<String, Integer> part : parts.entrySet()) {
                if (part.getKey().equals("traits")) {
                    continue;
                }
                int was = reasons.getOrDefault(part.getKey(), 0);
                int is = part.getValue();
                if (is > was && is > 0 && !part.getKey().equals("leisure") && !part.getKey().equals("safety")) {
                    int amount = is - Math.max(was, 0);
                    shift += amount;
                    record(part.getKey(), amount, now);
                } else if (is < was && is < 0 && !part.getKey().equals("leisure")) {
                    int amount = is - Math.min(was, 0);
                    shift += amount;
                    if (!part.getKey().equals("safety") || now - since(Kind.ATTACKED) >= 100) {
                        record(part.getKey(), amount, now);
                    }
                }
            }
        }
        reasons = Map.copyOf(parts);
        double target = Mth.clamp(60 + parts.values().stream().mapToInt(Integer::intValue).sum(), 0, 100);
        double change = elapsed * 4.0 / 1000;
        value += Mth.clamp(target - value, -change, change);
        return shift;
    }

    void attacked(long now) {
        if (now - since(Kind.ATTACKED) >= 100) {
            value = Math.max(0, value - 4);
            record("attacked", -12, now);
        }
        remember(Kind.ATTACKED, -12, now);
    }

    private static void situation(List<Contribution> list, String id, int amount) {
        list.add(new Contribution(id, "folkways.mood.reason." + id, amount, -1));
    }

    private void experience(List<Contribution> list, Kind kind, int amount, long now) {
        memories.stream().filter(memory -> memory.kind == kind && memory.remaining(now) > 0).findFirst()
            .ifPresent(memory -> list.add(new Contribution(kind.id, kind.translationKey(), amount, memory.remaining(now))));
    }

    private void record(String reason, int amount, long now) {
        events.add(0, new Event(reason, amount, now));
        if (events.size() > RECENT) { events.remove(events.size() - 1); }
    }

    void enjoyed(String activity, double ticks, double duration, double recovery, long now) {
        if (activityDay != now / DAY) { activityDay = now / DAY; repetitions.clear(); }
        int repeated = repetitions.getOrDefault(activity, 0);
        double factor = repeated == 0 ? 1 : repeated == 1 ? 0.6 : 0.3;
        leisure = Math.min(100, leisure + recovery * factor * ticks / duration);
        if (activity.equals("chatting")) { remember(Kind.CHATTED, 4, now); }
    }

    com.google.gson.JsonObject explanation() {
        var json = new com.google.gson.Gson();
        var result = new com.google.gson.JsonObject();
        result.addProperty("value", value);
        result.add("situations", json.toJsonTree(situations));
        result.add("memories", json.toJsonTree(experiences));
        return result;
    }

    CompoundTag save() {
        Writer saved = Writer.of().decimal("mood", (float) value).decimal("leisure", (float) leisure);
        lodging.ifPresent(last -> saved.blob("lodging", last.save()));
        return saved.blob("times", times())
            .children("memories", memories, memory -> Writer.of().string("id", memory.kind.id)
                .string("group", memory.group).integer("amount", memory.amount).longValue("start", memory.start)
                .integer("duration", memory.kind.duration).uuid("about", memory.about).tag())
            .children("events", events, event -> Writer.of().string("reason", event.reason())
                .integer("amount", event.amount()).longValue("at", event.at()).tag())
            .children("activities", repetitions.entrySet(), entry -> Writer.of().string("kind", entry.getKey()).integer("count", entry.getValue()).tag())
            .tag();
    }

    private CompoundTag times() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("nextBreak", nextBreak);
        tag.putLong("companySince", companySince);
        if (lastTick >= 0) {
            tag.putLong("lastTick", lastTick);
        }
        tag.putLong("activityDay", activityDay); return tag;
    }

    void load(Reader reader) {
        reasons = Map.of();
        events.clear();
        memories.clear();
        situations = List.of();
        experiences = List.of();
        companySince = Long.MIN_VALUE;
        repetitions.clear();
        for (Reader event : reader.requiredChildren("events")) {
            if (events.size() >= RECENT) { break; }
            event.string("reason").ifPresent(reason -> events.add(new Event(reason,
                event.integer("amount").orElseThrow(), event.longValue("at").orElseThrow())));
        }
        value = Mth.clamp(reader.decimal("mood").orElseThrow(), 0, 100);
        leisure = Mth.clamp(reader.decimal("leisure").orElseThrow(), 0, 100);
        lodging = reader.child("lodging").map(Lodging::load);
        Reader times = reader.child("times").orElseThrow();
        lastTick = times.longValue("lastTick").orElse(-1L);
        nextBreak = times.longValue("nextBreak").orElse(0L);
        companySince = times.longValue("companySince").orElse(Long.MIN_VALUE);
        activityDay = times.longValue("activityDay").orElse(-1L);
        for (Reader memory : reader.children("memories")) {
            for (Kind kind : Kind.values()) {
                if (kind.id.equals(memory.string("id").orElse(""))) {
                    memories.add(new Memory(kind, memory.string("group").orElse(""),
                        memory.integer("amount").orElse(0), memory.longValue("start").orElse(-DAY * 1L), memory.uuid("about")));
                }
            }
        }
        for (Reader activity : reader.requiredChildren("activities")) {
            activity.string("kind").ifPresent(kind -> repetitions.put(kind, Mth.clamp(activity.integer("count").orElseThrow(), 0, 100)));
        }
    }
}
