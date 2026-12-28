package io.github.izakyl.folkways.core.front.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Search residents by name, current work, group or standing in a trade: {@code name:}, {@code doing:}, {@code group:}
 * and a trade's id, such as {@code farming:}, the same in every language.
 */
public final class RosterQuery {

    /** A trade as the query sees it: the keys it is asked by, every word it is found by, and the standing in it. */
    public record Trade(List<String> keys, String name, int standing) {
        private List<String> words() {
            List<String> words = new ArrayList<>(keys);
            words.add(name);
            return words;
        }
    }

    public record Entry(String name, String doing, List<Trade> trades, List<String> groups) {
    }

    private static final List<String> ON = List.of("on", "yes", "y", "true", "allowed", "allow");
    private static final List<String> OFF = List.of("off", "no", "n", "false", "forbidden", "forbid", "-", "x");

    private RosterQuery() {
    }

    public static Predicate<Entry> parse(String query) {
        return SearchQuery.parse(query, RosterQuery::texts, RosterQuery::keyed);
    }

    // Where a bare word is looked for: a trade answers to its words only while he is allowed it.
    private static List<String> texts(Entry entry) {
        List<String> texts = new ArrayList<>(List.of(entry.name(), entry.doing()));
        texts.addAll(entry.groups());
        entry.trades().stream().filter(trade -> trade.standing() > 0).forEach(trade -> texts.addAll(trade.words()));
        return texts;
    }

    private static Optional<Predicate<Entry>> keyed(String key, String value) {
        switch (key) {
            case "name" -> {
                return Optional.of(SearchQuery.text(value, entry -> List.of(entry.name())));
            }
            case "doing" -> {
                return Optional.of(SearchQuery.text(value, entry -> List.of(entry.doing())));
            }
            case "group" -> {
                return Optional.of(SearchQuery.text(value, Entry::groups));
            }
            case "no" -> {
                if (value.equals("group")) {
                    return Optional.of(entry -> entry.groups().isEmpty());
                }
            }
            default -> {
            }
        }
        // The row carries the trades. Unknown keys still search for the entire word.
        Predicate<Entry> plain = SearchQuery.text(key + ":" + value, RosterQuery::texts);
        Predicate<Integer> wanted = standing(value);
        return Optional.of(entry -> entry.trades().stream().filter(trade -> trade.keys().contains(key))
            .findFirst().map(trade -> wanted.test(trade.standing())).orElseGet(() -> plain.test(entry)));
    }

    // Numeric comparisons only apply to allowed trades; a forbidden priority is stored as a negative number.
    private static Predicate<Integer> standing(String value) {
        if (ON.contains(value)) {
            return standing -> standing > 0;
        }
        if (OFF.contains(value)) {
            return standing -> standing <= 0;
        }
        try {
            int range = value.indexOf("..");
            if (range >= 0) {
                int low = Integer.parseInt(value.substring(0, range));
                int high = Integer.parseInt(value.substring(range + 2));
                return standing -> standing > 0 && standing >= low && standing <= high;
            }
            for (String operator : List.of(">=", "<=", ">", "<")) {
                if (value.startsWith(operator)) {
                    int bound = Integer.parseInt(value.substring(operator.length()));
                    return standing -> standing > 0 && switch (operator) {
                        case ">=" -> standing >= bound;
                        case "<=" -> standing <= bound;
                        case ">" -> standing > bound;
                        default -> standing < bound;
                    };
                }
            }
            int wanted = Integer.parseInt(value);
            return standing -> standing > 0 && standing == wanted;
        } catch (NumberFormatException incomplete) {
            return standing -> false;
        }
    }
}
