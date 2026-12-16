package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.front.api.read.Residents;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public final class Topics {

    private static final List<String> ORDER = List.of("food", "dining", "drink", "housing", "rest", "leisure",
        "social", "safety", "environment");

    public record Topic(String key, boolean positive) {
    }

    private Topics() {
    }

    public static Topic choose(Residents.Snapshot snapshot) {
        if (snapshot.events().stream().anyMatch(event -> event.reason().equals("attacked")
                && event.ageTicks() < 24000)) {
            return new Topic("attacked", false);
        }
        return java.util.stream.Stream.concat(snapshot.reasons().stream(), snapshot.events().stream()
            .filter(event -> event.ageTicks() < 24000)
            .map(event -> new Residents.Reason(key(event.reason()), event.amount())))
            .filter(reason -> reason.amount() != 0 && ORDER.contains(reason.key()))
            .min(Comparator.<Residents.Reason>comparingLong(reason -> -Math.abs((long) reason.amount()))
                .thenComparingInt(reason -> ORDER.indexOf(reason.key())))
            .map(reason -> new Topic(reason.key(), reason.amount() > 0))
            .orElseGet(() -> new Topic("smalltalk", true));
    }

    public static Topic forReason(Residents.Reason reason) {
        return new Topic(key(reason.key()), reason.amount() > 0);
    }

    private static String key(String reason) {
        return switch (reason) {
            case "fineMeal", "meal" -> "food";
            case "rested" -> "rest";
            case "chatted" -> "social";
            case "dined" -> "dining";
            case "drank" -> "drink";
            default -> reason;
        };
    }

    public static int variant(UUID session, int line) {
        return Math.floorMod(session.hashCode() + line, 3);
    }
}
