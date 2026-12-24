package io.github.izakyl.folkways.core.item.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.jetbrains.annotations.Nullable;

// The viewer's language is for typing only. ItemQuery reads the fixed language of saved rules.
public record OptionQuery(Syntax syntax, List<List<Term>> alternatives) {
    public enum Syntax {
        // JEI splits alternatives even inside quotes. EMI allows a pipe inside a phrase or regular expression.
        JEI("-?\"[^\"|]*\"?|[^\\s|]+|\\|"),
        EMI("-?[@#$]?(?:/(?:\\\\.|[^\\\\/])++/|\"[^\"]*\"|[^\\s|]+)|\\|"),
        REI("-?[@$#*]?-?\"[^\"|]*\"?|[^\\s|]+|\\|"),
        AE2("[^\\s|]+|\\|");

        private final Pattern tokens;

        Syntax(String tokens) {
            this.tokens = Pattern.compile(tokens);
        }

        private Field field(char prefix) {
            return switch (prefix) {
                case '@' -> Field.MOD;
                case '#' -> this == REI ? Field.TOOLTIP : Field.TAG;
                case '$' -> this == REI ? Field.TAG : Field.TOOLTIP;
                case '&' -> this == JEI ? Field.ID : Field.NAME;
                case '%' -> this == JEI ? Field.TAB : Field.NAME;
                case '*' -> this == REI || this == AE2 ? Field.ID : Field.NAME;
                default -> Field.NAME;
            };
        }

        @Nullable
        private Term term(String token) {
            boolean excluded = this != AE2 && token.startsWith("-");
            String word = excluded ? token.substring(1) : token;
            if (this == JEI || this == REI) {
                word = word.replace("\"", "");
            }
            if (word.isEmpty()) {
                return null;
            }
            Field field = field(word.charAt(0));
            if (field != Field.NAME) {
                word = word.substring(1);
                if (this == REI && word.startsWith("-")) {
                    excluded = true;
                    word = word.substring(1);
                }
            }
            if (this == EMI && word.length() > 2 && word.startsWith("/") && word.endsWith("/")) {
                return Term.pattern(field, word.substring(1, word.length() - 1), excluded,
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            }
            if (this == EMI && word.startsWith("\"")) {
                word = word.substring(1);
                if (word.endsWith("\"")) {
                    word = word.substring(0, word.length() - 1);
                }
            }
            return word.isEmpty() ? null : new Term(field, word.toLowerCase(Locale.ROOT), excluded, null);
        }
    }

    public enum Field {
        NAME, MOD, TAG, TOOLTIP, ID, TAB
    }

    public record Term(Field field, String value, boolean excluded, @Nullable Pattern regex) {
        private static final Pattern INVALID = Pattern.compile("(?!)");

        private static Term pattern(Field field, String value, boolean excluded, int flags) {
            try {
                return new Term(field, value, excluded, Pattern.compile(value, flags));
            } catch (PatternSyntaxException invalid) {
                // Keep it a regex so even a malformed pattern cannot be added as a rule.
                return new Term(field, value, false, INVALID);
            }
        }

        private boolean finds(String text) {
            return regex == null ? text.toLowerCase(Locale.ROOT).contains(value) : regex.matcher(text).find();
        }
    }

    public static OptionQuery parse(String typed, Syntax syntax) {
        String text = typed.trim();
        if (syntax == Syntax.REI && text.startsWith("r/") && text.endsWith("/") && text.length() >= 3) {
            Term regex = Term.pattern(Field.NAME, text.substring(2, text.length() - 1), false, 0);
            return new OptionQuery(syntax, List.of(List.of(regex)));
        }
        List<List<Term>> alternatives = new ArrayList<>();
        List<Term> terms = new ArrayList<>();
        Matcher tokens = syntax.tokens.matcher(text);
        while (tokens.find()) {
            String token = tokens.group();
            if (token.equals("|")) {
                if (!terms.isEmpty()) {
                    alternatives.add(List.copyOf(terms));
                    terms.clear();
                }
            } else if (syntax != Syntax.EMI || !token.equals("&")) {
                Term term = syntax.term(token);
                if (term != null) {
                    terms.add(term);
                }
            }
        }
        if (!terms.isEmpty()) {
            alternatives.add(List.copyOf(terms));
        }
        return new OptionQuery(syntax, List.copyOf(alternatives));
    }

    public boolean matches(String id, String source, String modName, List<String> tags, String name,
            BiPredicate<String, String> nameMatcher, Supplier<List<String>> tooltip, Supplier<List<String>> tabs) {
        String identifier = syntax == Syntax.REI ? id.substring(id.indexOf(':') + 1) : id;
        for (List<Term> terms : alternatives) {
            boolean all = true;
            for (Term term : terms) {
                boolean found = switch (term.field()) {
                    case NAME -> {
                        if (syntax == Syntax.REI && term.regex() != null) {
                            yield term.regex().matcher(name).matches();
                        }
                        boolean named = term.regex() == null ? nameMatcher.test(name, term.value()) : term.finds(name);
                        yield named || syntax == Syntax.REI && term.finds(identifier)
                            || syntax != Syntax.AE2 && tooltip.get().stream().anyMatch(term::finds);
                    }
                    case MOD -> term.finds(source) || term.finds(modName);
                    case TAG -> tags.stream().anyMatch(term::finds);
                    case TOOLTIP -> switch (syntax) {
                        case AE2 -> term.finds(name.replace(" ", ""))
                            || tooltip.get().stream().anyMatch(line -> term.finds(line.replace(" ", "")));
                        case REI -> term.finds(name) || tooltip.get().stream().anyMatch(term::finds);
                        default -> tooltip.get().stream().anyMatch(term::finds);
                    };
                    case ID -> term.finds(identifier);
                    case TAB -> tabs.get().stream().anyMatch(term::finds);
                };
                if (found == term.excluded()) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return alternatives.isEmpty();
    }
}
