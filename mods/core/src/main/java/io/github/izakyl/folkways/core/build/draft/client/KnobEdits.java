package io.github.izakyl.folkways.core.build.draft.client;

import io.github.izakyl.folkways.core.front.api.Schema;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.starlark.java.syntax.Argument;
import net.starlark.java.syntax.AssignmentStatement;
import net.starlark.java.syntax.CallExpression;
import net.starlark.java.syntax.Expression;
import net.starlark.java.syntax.Identifier;
import net.starlark.java.syntax.IntLiteral;
import net.starlark.java.syntax.ListExpression;
import net.starlark.java.syntax.ParserInput;
import net.starlark.java.syntax.StarlarkFile;
import net.starlark.java.syntax.StringLiteral;
import net.starlark.java.syntax.TokenKind;
import net.starlark.java.syntax.UnaryOperatorExpression;

/** Writes changed defaults back into the author's knobs list, leaving expressions and shared definitions alone. */
public final class KnobEdits {

    private KnobEdits() {
    }

    public static final class Refused extends IllegalArgumentException {
        public Refused(String key) {
            super(key);
        }

        public Component component() {
            return Component.translatable("folkways.design.knob_refused", getMessage());
        }
    }

    private record Edit(int start, int end, String text) {}

    public static String apply(String source, Schema schema, CompoundTag before, CompoundTag after) {
        var changed = schema.settings().stream()
            .filter(setting -> !Objects.equals(before.get(setting.key()), after.get(setting.key()))).toList();
        if (changed.isEmpty()) {
            return source;
        }
        var file = StarlarkFile.parse(ParserInput.fromString(source, "knobs"));
        ListExpression knobs = null;
        for (var statement : file.getStatements()) {
            if (statement instanceof AssignmentStatement assignment
                    && assignment.getLHS() instanceof Identifier name && name.getName().equals("knobs")) {
                if (knobs != null || assignment.isAugmented() || !(assignment.getRHS() instanceof ListExpression list)) {
                    throw new Refused(changed.getFirst().key());
                }
                knobs = list;
            }
        }
        if (!file.ok() || knobs == null || knobs.getElements().size() != schema.settings().size()) {
            throw new Refused(changed.getFirst().key());
        }
        var values = KnobValues.restore(schema, after);
        List<Edit> edits = new ArrayList<>();
        for (var setting : changed) {
            if (schema.settings().stream().filter(each -> each.key().equals(setting.key())).count() != 1) {
                throw new Refused(setting.key());
            }
            edit(source, setting, declaration(knobs, setting), values, edits);
        }
        StringBuilder result = new StringBuilder(source);
        edits.sort(Comparator.comparingInt(Edit::start).reversed());
        for (Edit edit : edits) {
            result.replace(edit.start(), edit.end(), edit.text());
        }
        return result.toString();
    }

    private static CallExpression declaration(ListExpression knobs, Schema.Setting setting) {
        String constructor = switch (setting) {
            case Schema.Setting.Flag flag -> "flag";
            case Schema.Setting.Count count -> "count";
            case Schema.Setting.Choice choice -> "choice";
            case Schema.Setting.Items items -> "items";
        };
        CallExpression found = null;
        for (Expression expression : knobs.getElements()) {
            if (expression instanceof CallExpression call && call.getNumPositionalArguments() > 0
                    && call.getArguments().get(0).getValue() instanceof StringLiteral key
                    && key.getValue().equals(setting.key())) {
                if (found != null || !(call.getFunction() instanceof Identifier name)
                        || !name.getName().equals(constructor)) {
                    throw new Refused(setting.key());
                }
                found = call;
            }
        }
        if (found == null) {
            throw new Refused(setting.key());
        }
        return found;
    }

    private static void edit(String source, Schema.Setting setting, CallExpression call, KnobValues values,
            List<Edit> edits) {
        String key = setting.key();
        Expression value = null;
        for (Argument argument : call.getArguments()) {
            if ("default".equals(argument.getName())) {
                if (value != null) {
                    throw new Refused(key);
                }
                value = argument.getValue();
            } else if (!(argument instanceof Argument.Positional || argument instanceof Argument.Keyword)) {
                throw new Refused(key);
            }
        }
        int afterKey = call.getArguments().get(0).getEndOffset();
        if (value == null && setting instanceof Schema.Setting.Flag) {
            edits.add(new Edit(afterKey, afterKey, ", default = " + literal(setting, values)));
            return;
        }
        if (value == null || !literalDefault(setting, value)) {
            throw new Refused(key);
        }
        if (setting instanceof Schema.Setting.Items) {
            // Without a separate offer the default is also the complete palette. Preserve it on deselection.
            String offer = source.substring(value.getStartOffset(), value.getEndOffset());
            if (call.getNumPositionalArguments() == 1) {
                edits.add(new Edit(afterKey, afterKey, ", " + offer));
            } else if (call.getArguments().get(1).getValue() instanceof Identifier id && id.getName().equals("None")) {
                edits.add(new Edit(id.getStartOffset(), id.getEndOffset(), offer));
            }
        }
        edits.add(new Edit(value.getStartOffset(), value.getEndOffset(), literal(setting, values)));
    }

    private static boolean literalDefault(Schema.Setting setting, Expression value) {
        return switch (setting) {
            case Schema.Setting.Flag flag -> value instanceof Identifier id
                && (id.getName().equals("True") || id.getName().equals("False"));
            case Schema.Setting.Count count -> value instanceof IntLiteral || value instanceof UnaryOperatorExpression op
                && op.getOperator() == TokenKind.MINUS && op.getX() instanceof IntLiteral;
            case Schema.Setting.Choice choice -> value instanceof StringLiteral;
            case Schema.Setting.Items items -> value instanceof ListExpression list
                && list.getElements().stream().allMatch(StringLiteral.class::isInstance);
        };
    }

    private static String literal(Schema.Setting setting, KnobValues values) {
        String key = setting.key();
        return switch (setting) {
            case Schema.Setting.Flag flag -> values.flag(key) ? "True" : "False";
            case Schema.Setting.Count count -> Integer.toString(values.count(key));
            case Schema.Setting.Choice choice -> {
                var id = values.choice(key);
                yield "\"" + (id.getNamespace().equals("pattern") ? id.getPath() : id.toString()) + "\"";
            }
            case Schema.Setting.Items items -> values.filtersOf(key).stream()
                .map(filter -> "\"" + filter.describe() + "\"").collect(Collectors.joining(", ", "[", "]"));
        };
    }
}
