package io.github.izakyl.folkways.vanilla.person.living;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

// Long-lived experiences, independent of which action currently owns the resident.
final class Mood {
    static final int DAY = 24000;
    private static final int RECENT = 8;
    record Event(String reason, int amount, long at) { }
    final List<Event> events = new ArrayList<>();
    double value = 60;
    double leisure = 60;
    long lastTick = -1;
    long attacked = -DAY;
    long chatted = -DAY;
    long rested = -DAY;
    long housed = -2L * DAY;
    long fineMeal = -DAY;
    long dined = -DAY;
    int dinedTier = 2;
    int environment;
    long drank = -DAY;
    long nextBreak;
    long activityDay = -1;
    int housing;
    boolean comfortable;
    final Map<String, Long> meals = new HashMap<>();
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

    int step(long now, int food, int alertness, int home, double safety, boolean uncomfortable) {
        return step(now, food, alertness, home, safety, uncomfortable, 1.0, 0);
    }

    // What happened in this step: above zero when a reason rose into a bonus, below when one fell into a penalty.
    // A bonus wearing off or a penalty healing is no event, leisure and safety's shadow drift rather than happen,
    // and the first step after a load has nothing to compare against.
    int step(long now, int food, int alertness, int home, double safety, boolean uncomfortable,
              double discomfort, int reassurance) {
        if (lastTick < 0 && chatted < 0) { chatted = now - DAY; }
        long elapsed = lastTick < 0 ? 0 : Math.clamp(now - lastTick, 0, 200);
        lastTick = now;
        leisure = Math.max(0, leisure - elapsed * 50.0 / DAY);
        meals.values().removeIf(at -> now - at > DAY * 2L);
        Map<String, Integer> parts = new LinkedHashMap<>();
        parts.put("food", food <= 4 ? -15 : now - fineMeal < DAY ? 8 : meals.size() >= 3 ? 4 : 0);
        parts.put("dining", now - dined < DAY ? new int[]{3, 4, 6, 8, 10}[dinedTier] : 0);
        parts.put("drink", now - drank < DAY ? 4 : 0);
        parts.put("housing", home);
        parts.put("rest", alertness <= 0 ? -10 : alertness < 400 ? -5 : now - rested < DAY ? 4 : 0);
        parts.put("leisure", leisureMood(leisure));
        parts.put("social", now - chatted < DAY ? 4 : now - chatted > DAY * 2L ? -4 : 0);
        double shadow = Math.max(0, 1.0 - (now - attacked) * (1.0 + reassurance / 10.0) / DAY);
        double field = Math.clamp(safety, 0, 4);
        int safetyMood = (int) Math.round(field * 1.5 + Math.min(1, field / 2) * reassurance);
        parts.put("safety", safetyMood - (int) Math.round(12 * shadow));
        parts.put("environment", environment);
        for (String part : List.of("food", "housing", "environment")) {
            parts.computeIfPresent(part, (key, value) -> value < 0 ? (int) Math.round(value * discomfort) : value);
        }
        int shift = 0;
        if (!reasons.isEmpty()) {
            for (Map.Entry<String, Integer> part : parts.entrySet()) {
                int was = reasons.getOrDefault(part.getKey(), 0);
                int is = part.getValue();
                if (is > was && is > 0 && !part.getKey().equals("leisure") && !part.getKey().equals("safety")) {
                    int amount = is - Math.max(was, 0);
                    shift += amount;
                    record(part.getKey(), amount, now);
                } else if (is < was && is < 0 && !part.getKey().equals("leisure")) {
                    int amount = is - Math.min(was, 0);
                    shift += amount;
                    if (!part.getKey().equals("safety") || now - attacked >= 100) {
                        record(part.getKey(), amount, now);
                    }
                }
            }
        }
        reasons = Map.copyOf(parts);
        double target = Math.clamp(60 + parts.values().stream().mapToInt(Integer::intValue).sum(), 0, 100);
        double change = elapsed * 4.0 / 1000;
        value += Math.clamp(target - value, -change, change);
        return shift;
    }

    void attacked(long now) {
        if (now - attacked >= 100) {
            value = Math.max(0, value - 4);
            record("attacked", -12, now);
        }
        attacked = now;
    }

    private void record(String reason, int amount, long now) {
        events.addFirst(new Event(reason, amount, now));
        if (events.size() > RECENT) { events.removeLast(); }
    }

    void enjoyed(String activity, double ticks, double duration, double recovery, long now) {
        if (activityDay != now / DAY) { activityDay = now / DAY; repetitions.clear(); }
        int repeated = repetitions.getOrDefault(activity, 0);
        double factor = repeated == 0 ? 1 : repeated == 1 ? 0.6 : 0.3;
        leisure = Math.min(100, leisure + recovery * factor * ticks / duration);
        if (activity.equals("chatting")) { chatted = now; }
    }

    CompoundTag save() {
        return Writer.of().decimal("mood", (float) value).decimal("leisure", (float) leisure)
            .blob("times", times()).integer("housing", housing).integer("dinedTier", dinedTier)
            .children("events", events, event -> Writer.of().string("reason", event.reason())
                .integer("amount", event.amount()).longValue("at", event.at()).tag())
            .children("meals", meals.entrySet(), entry -> {
                CompoundTag tag = new CompoundTag(); tag.putString("kind", entry.getKey()); tag.putLong("at", entry.getValue()); return tag;
            }).children("activities", repetitions.entrySet(), entry -> Writer.of().string("kind", entry.getKey()).integer("count", entry.getValue()).tag())
            .tag();
    }

    private CompoundTag times() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("attacked", attacked); tag.putLong("chatted", chatted); tag.putLong("rested", rested);
        tag.putLong("housed", housed); tag.putLong("fineMeal", fineMeal); tag.putLong("nextBreak", nextBreak);
        tag.putLong("dined", dined); tag.putLong("drank", drank);
        tag.putLong("activityDay", activityDay); return tag;
    }

    void load(Reader reader) {
        lastTick = -1;
        reasons = Map.of();
        events.clear();
        meals.clear();
        repetitions.clear();
        for (Reader event : reader.requiredChildren("events")) {
            if (events.size() >= RECENT) { break; }
            event.string("reason").ifPresent(reason -> events.add(new Event(reason,
                event.integer("amount").orElseThrow(), event.longValue("at").orElseThrow())));
        }
        value = Math.clamp(reader.decimal("mood").orElseThrow(), 0, 100);
        leisure = Math.clamp(reader.decimal("leisure").orElseThrow(), 0, 100);
        housing = reader.integer("housing").orElseThrow();
        dinedTier = Math.clamp(reader.integer("dinedTier").orElse(2), 0, 4);
        Reader times = reader.child("times").orElseThrow();
        attacked = times.longValue("attacked").orElseThrow();
        chatted = times.longValue("chatted").orElseThrow();
        rested = times.longValue("rested").orElseThrow();
        housed = times.longValue("housed").orElseThrow();
        fineMeal = times.longValue("fineMeal").orElseThrow();
        nextBreak = times.longValue("nextBreak").orElseThrow();
        dined = times.longValue("dined").orElseThrow();
        drank = times.longValue("drank").orElseThrow();
        activityDay = times.longValue("activityDay").orElseThrow();
        for (Reader meal : reader.requiredChildren("meals")) {
            meal.string("kind").ifPresent(kind -> meals.put(kind, meal.longValue("at").orElseThrow()));
        }
        for (Reader activity : reader.requiredChildren("activities")) {
            activity.string("kind").ifPresent(kind -> repetitions.put(kind, Math.clamp(activity.integer("count").orElseThrow(), 0, 100)));
        }
    }
}
