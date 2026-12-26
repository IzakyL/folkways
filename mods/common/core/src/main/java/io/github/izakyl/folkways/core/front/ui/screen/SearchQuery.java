package io.github.izakyl.folkways.core.front.ui.screen;

import io.github.izakyl.folkways.core.front.api.ui.TextSearch;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/** Book searches join adjacent terms with AND, which binds tighter than OR. */
final class SearchQuery<E> {
    interface Fields<E> {
        Optional<Predicate<E>> of(String key, String value);
    }

    private final List<String> tokens = new ArrayList<>();
    private final Function<E, List<String>> texts;
    private final Fields<E> fields;
    private int at;

    private SearchQuery(String query, Function<E, List<String>> texts, Fields<E> fields) {
        this.texts = texts;
        this.fields = fields;
        tokenize(query.replace('：', ':').replace('（', '(').replace('）', ')').replace('“', '"').replace('”', '"'));
    }

    static <E> Predicate<E> parse(String query, Function<E, List<String>> texts, Fields<E> fields) {
        return new SearchQuery<>(query == null ? "" : query, texts, fields).expression().orElse(entry -> true);
    }

    static <E> Predicate<E> text(String value, Function<E, List<String>> texts) {
        Predicate<String> wanted = TextSearch.query(value);
        return entry -> texts.apply(entry).stream().anyMatch(wanted);
    }

    // Keep quotes until after recognizing operators, so "OR" and "name:ann" are plain text.
    private void tokenize(String query) {
        boolean quoted = false;
        int start = 0;
        for (int i = 0; i < query.length(); i++) {
            char c = query.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (!quoted && (Character.isWhitespace(c) || c == '(' || c == ')' || c == '-' && start == i)) {
                if (start < i) {
                    tokens.add(query.substring(start, i));
                }
                if (!Character.isWhitespace(c)) {
                    tokens.add(String.valueOf(c));
                }
                start = i + 1;
            }
        }
        if (start < query.length()) {
            tokens.add(query.substring(start));
        }
    }

    // An unfinished branch contributes nothing, even after OR or NOT.
    private Optional<Predicate<E>> expression() {
        Optional<Predicate<E>> any = Optional.empty();
        Optional<Predicate<E>> all = Optional.empty();
        boolean negate = false;
        while (at < tokens.size()) {
            String token = tokens.get(at++);
            if (token.equals(")")) {
                break;
            }
            switch (token) {
                case "AND" -> { }
                case "OR" -> {
                    any = either(any, all);
                    all = Optional.empty();
                    negate = false;
                }
                case "NOT", "-" -> negate = !negate;
                default -> {
                    Optional<Predicate<E>> next = token.equals("(") ? expression() : term(token);
                    if (next.isPresent()) {
                        Predicate<E> test = negate ? next.get().negate() : next.get();
                        all = Optional.of(all.isPresent() ? all.get().and(test) : test);
                    }
                    negate = false;
                }
            }
        }
        return either(any, all);
    }

    private Optional<Predicate<E>> either(Optional<Predicate<E>> left, Optional<Predicate<E>> right) {
        return left.isEmpty() ? right : right.isEmpty() ? left : Optional.of(left.get().or(right.get()));
    }

    private Optional<Predicate<E>> term(String token) {
        String word = token.replace("\"", "").toLowerCase(Locale.ROOT);
        if (word.isEmpty()) {
            return Optional.empty();
        }
        int colon = word.indexOf(':');
        if (!token.startsWith("\"") && colon > 0) {
            Optional<Predicate<E>> field = fields.of(word.substring(0, colon), word.substring(colon + 1));
            if (field.isPresent()) {
                return field;
            }
        }
        return Optional.of(text(word, texts));
    }
}
