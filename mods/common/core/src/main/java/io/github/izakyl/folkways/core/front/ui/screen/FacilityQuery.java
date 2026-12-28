package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.card.client.GroupList;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The search line over facilities, in the words of {@link SearchQuery}. A bare word is looked for in a facility's name,
 * its kind, the groups around it and what it says of itself; {@code name:}, {@code type:}, {@code group:} and
 * {@code status:} ask one of them, in every language.
 */
public final class FacilityQuery {
    /** {@code groups} holds the whole path and each group's own name, so either can be found. */
    public record Entry(String name, String kind, List<String> groups, String status, boolean trouble) {
        Entry(String name, String kind, List<String> groups, String status) {
            this(name, kind, groups, status, false);
        }

        private List<String> texts() {
            List<String> texts = new ArrayList<>(groups);
            texts.add(name);
            texts.add(kind);
            texts.add(status);
            return texts;
        }
    }

    private FacilityQuery() {
    }

    public static Predicate<Entry> parse(String query) {
        return SearchQuery.parse(query, Entry::texts, (key, value) -> {
            if (key.equals("is") && value.equals("problem")) {
                return Optional.of(Entry::trouble);
            }
            if (key.equals("no") && value.equals("group")) {
                return Optional.of(entry -> entry.groups().isEmpty());
            }
            if (key.equals("name")) {
                return Optional.of(SearchQuery.text(value, entry -> List.of(entry.name())));
            }
            if (key.equals("type")) {
                return Optional.of(SearchQuery.text(value, entry -> List.of(entry.kind())));
            }
            if (key.equals("group")) {
                return Optional.of(SearchQuery.text(value, Entry::groups));
            }
            if (key.equals("status")) {
                return Optional.of(SearchQuery.text(value, entry -> List.of(entry.status())));
            }
            return Optional.empty();
        });
    }

    /** What the groups around something are searched by. */
    static List<String> around(GroupList groups, Optional<UUID> in) {
        List<String> names = new ArrayList<>();
        for (Optional<GroupList.Group> at = in.flatMap(groups::find); at.isPresent() && names.size() < groups.groups().size();
                at = at.get().parent().flatMap(groups::find)) {
            names.add(at.get().name());
        }
        in.flatMap(groups::find).ifPresent(group -> names.add(groups.path(group.id())));
        return names;
    }
}
