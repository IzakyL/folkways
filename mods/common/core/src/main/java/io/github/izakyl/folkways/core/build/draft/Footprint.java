package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.district.DistrictPlanner.Range;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkCallable;
import net.starlark.java.eval.StarlarkInt;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.StarlarkValue;
import net.starlark.java.eval.Tuple;
import net.starlark.java.syntax.AssignmentStatement;
import net.starlark.java.syntax.CallExpression;
import net.starlark.java.syntax.Identifier;
import net.starlark.java.syntax.ParserInput;
import net.starlark.java.syntax.StarlarkFile;

public record Footprint(Range width, Range depth, String front, int turns) implements StarlarkValue {

    // Same length as footprint, so error columns remain those of the author's source.
    static final String CONSTRUCTOR = "_footprnt";

    public static final StarlarkCallable DECLARE = new StarlarkCallable() {
        @Override
        public String getName() {
            return "footprint";
        }

        @Override
        public Object call(StarlarkThread thread, Tuple args, Dict<String, Object> kwargs) throws EvalException {
            if (!args.isEmpty() || !kwargs.keySet().stream().allMatch(
                    key -> java.util.Set.of("width", "depth", "front", "turns").contains(key))
                    || !"street".equals(kwargs.get("front"))) {
                throw Starlark.errorf("footprint requires width, depth and front='street'");
            }
            // The usual building has its entrance at local z=0, opposite the drawing's forward axis.
            Object rotation = kwargs.getOrDefault("turns", StarlarkInt.of(2));
            if (!(rotation instanceof StarlarkInt integer)) {
                throw Starlark.errorf("footprint turns is an integer");
            }
            int turns = integer.toInt("turns");
            if (turns < 0 || turns > 3) {
                throw Starlark.errorf("footprint turns is between 0 and 3");
            }
            return new Footprint(range(kwargs.get("width")), range(kwargs.get("depth")), "street", turns);
        }
    };

    /**
     * Starlark resolves a module's assigned names before executing it. Interpret the one static declaration
     * footprint = footprint(...) as a constructor call, not a read of the not-yet-assigned module global.
     * Only the actual top-level assignment is rewritten, never strings, comments or ordinary calls.
     */
    public static String prepareSource(String source) {
        if (!source.contains("footprint")) {
            return source;
        }
        var file = StarlarkFile.parse(ParserInput.fromString(source, "footprint"));
        StringBuilder prepared = new StringBuilder(source);
        for (var statement : file.getStatements()) {
            if (statement instanceof AssignmentStatement assignment && !assignment.isAugmented()
                    && assignment.getLHS() instanceof Identifier target && target.getName().equals("footprint")
                    && assignment.getRHS() instanceof CallExpression call
                    && call.getFunction() instanceof Identifier name && name.getName().equals("footprint")) {
                prepared.replace(name.getStartOffset(), name.getEndOffset(), CONSTRUCTOR);
            }
        }
        return prepared.toString();
    }

    private static Range range(Object value) throws EvalException {
        if (!(value instanceof Sequence<?> pair) || pair.size() != 2
                || !(pair.get(0) instanceof StarlarkInt min) || !(pair.get(1) instanceof StarlarkInt max)) {
            throw Starlark.errorf("footprint size is a pair of integers");
        }
        return new Range(min.toInt("minimum"), max.toInt("maximum"));
    }
}
