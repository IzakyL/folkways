package io.github.izakyl.folkways.core.item.api;

import io.github.izakyl.folkways.core.item.api.OptionQuery.Field;
import io.github.izakyl.folkways.core.item.api.OptionQuery.Term;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

// Translate once, while the client still knows the viewer and the names of the loaded mods.
public final class SearchRule {
    private SearchRule() {
    }

    public static Optional<ItemFilter> translate(OptionQuery query, Function<String, String> modName) {
        List<String> rules = new ArrayList<>();
        for (List<Term> terms : query.alternatives()) {
            List<String> words = new ArrayList<>();
            List<Term> mods = new ArrayList<>();
            for (Term term : terms) {
                if (term.regex() != null || term.field() == Field.TOOLTIP || term.field() == Field.TAB) {
                    return Optional.empty();
                }
                if (term.field() == Field.MOD) {
                    mods.add(term);
                    continue;
                }
                // Never accidentally turn a literal into a wildcard or introduce another rule word.
                if (!term.value().matches("[a-z0-9_./:-]+")) {
                    return Optional.empty();
                }
                String prefix = term.field() == Field.TAG ? "#" : "";
                if (!term.excluded() && query.alternatives().size() == 1 && terms.size() == 1
                        && term.field() != Field.NAME) {
                    Optional<ItemFilter> exact = ItemFilter.query(prefix + term.value()).filter(rule -> !rule.query());
                    if (exact.isPresent()) {
                        return exact;
                    }
                }
                words.add((term.excluded() ? RuleQuery.EXCLUDE : "") + prefix + "*" + term.value() + "*");
            }
            if (mods.isEmpty()) {
                rules.add(String.join(" ", words));
                continue;
            }
            // Intersect mod constraints before expanding the alternatives.
            for (String id : ItemQuery.known().mods().stream().sorted().toList()) {
                String name = modName.apply(id).toLowerCase(Locale.ROOT);
                if (mods.stream().allMatch(term -> term.excluded() !=
                        (id.contains(term.value()) || name.contains(term.value())))) {
                    rules.add("@" + id + " " + String.join(" ", words));
                }
            }
        }
        return ItemFilter.query(String.join(" | ", rules));
    }
}
