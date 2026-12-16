package io.github.izakyl.folkways.core.build.draft.client;

import io.github.izakyl.folkways.core.build.draft.ShapeTrace;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.starlark.java.syntax.AssignmentStatement;
import net.starlark.java.syntax.CallExpression;
import net.starlark.java.syntax.Comprehension;
import net.starlark.java.syntax.DefStatement;
import net.starlark.java.syntax.DotExpression;
import net.starlark.java.syntax.Expression;
import net.starlark.java.syntax.ForStatement;
import net.starlark.java.syntax.Identifier;
import net.starlark.java.syntax.IndexExpression;
import net.starlark.java.syntax.IntLiteral;
import net.starlark.java.syntax.ListExpression;
import net.starlark.java.syntax.Location;
import net.starlark.java.syntax.NodeVisitor;
import net.starlark.java.syntax.ParserInput;
import net.starlark.java.syntax.StarlarkFile;
import net.starlark.java.syntax.StringLiteral;
import net.starlark.java.syntax.TokenKind;
import net.starlark.java.syntax.UnaryOperatorExpression;

/** A rewrite addresses the call that produced a shape. A repeated call is never an instance selector. */
public final class ShapeEdits {
    public enum Axis {
        X, Y, Z, WIDTH, HEIGHT, DEPTH, TURN;

        private String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        private String operation() {
            return switch (this) {
                case X, Y, Z -> "at";
                case WIDTH, HEIGHT, DEPTH -> "sized";
                case TURN -> "rotate";
            };
        }

        private String transform(int delta) {
            return switch (this) {
                case X, Y, Z -> ".at(" + key() + " = " + delta + ")";
                case TURN -> ".rotate(" + delta + ")";
                case WIDTH, HEIGHT, DEPTH -> {
                    String side = this == WIDTH ? "right" : this == HEIGHT ? "top" : "front";
                    yield (delta < 0 ? ".inset(" : ".outset(") + side + " = " + Math.abs((long) delta) + ")";
                }
            };
        }
    }

    public static final class Refused extends RuntimeException {
        private Refused(String reason) {
            super("folkways.design.rewrite." + reason);
        }

        public Component reason() {
            return Component.translatable(getMessage());
        }
    }

    private ShapeEdits() {
    }

    public static void validate(String source, String file, List<ShapeTrace> trace, ShapeTrace node, boolean all) {
        target(source, file, trace, node, all);
    }

    public static String change(String source, String file, List<ShapeTrace> trace, ShapeTrace node, boolean all,
            Axis axis, int delta, boolean append) {
        var target = target(source, file, trace, node, all);
        Expression scope = target.scope();
        if (append) {
            // Retain the expression exactly once, including its evaluation order and any random choices.
            String original = source.substring(scope.getStartOffset(), scope.getEndOffset());
            return replace(source, scope, "(" + original + ")" + axis.transform(delta));
        }
        var candidates = new ArrayList<Expression>();
        Expression receiver = target.definition(scope, false);
        while (receiver instanceof CallExpression call && call.getFunction() instanceof DotExpression method) {
            String name = method.getField().getName();
            if (name.equals(axis.operation())) {
                if (axis == Axis.TURN && call.getNumPositionalArguments() == 1) {
                    candidates.add(call.getArguments().getFirst().getValue());
                } else {
                    for (var arg : call.getArguments()) {
                        if (axis.key().equals(arg.getName())) {
                            candidates.add(arg.getValue());
                        }
                    }
                }
            }
            // Don't follow a receiver through a change of frame or through arbitrary user methods.
            if (!name.equals("at") && !name.equals("sized") && !(axis == Axis.TURN && name.equals("rotate"))) {
                break;
            }
            receiver = method.getObject();
        }
        if (candidates.size() != 1) {
            throw new Refused("literal");
        }
        Expression argument = candidates.getFirst();
        return replace(source, argument, adjusted(argument, delta, axis.operation().equals("sized")));
    }

    /** A cut moves only between two fixed adjacent shares. Neither the outer span nor other cuts change. */
    public static String split(String source, String file, List<ShapeTrace> trace, ShapeTrace node, boolean all,
            int slot, int delta) {
        var shares = target(source, file, trace, node, all).division().shares();
        if (slot < 0 || slot >= shares.size() - 1) {
            throw new Refused("split");
        }
        Expression before = shares.get(slot);
        Expression after = shares.get(slot + 1);
        String right = replace(source, after, adjusted(after, -(long) delta, true));
        return replace(right, before, adjusted(before, delta, true));
    }

    public static int splitCount(String source, String file, List<ShapeTrace> trace, ShapeTrace node, boolean all) {
        return cut(source, file, trace, node, all).map(cut -> cut.shares().size() - 1).orElse(0);
    }

    public record Cut(Axis axis, List<Integer> shares, int selected) {}

    public static Optional<Cut> cut(String source, String file, List<ShapeTrace> trace, ShapeTrace node, boolean all) {
        Target target = target(source, file, trace, node, all);
        try {
            Division split = target.division();
            var spans = split.shares().stream().map(share -> ((IntLiteral) share).getValue().intValue()).toList();
            return Optional.of(new Cut(split.axis(), spans, split.selected()));
        } catch (Refused unavailable) {
            return Optional.empty();
        }
    }

    private record Division(Axis axis, List<Expression> shares, int selected) {}

    private static String adjusted(Expression argument, long delta, boolean positive) {
        boolean negative = argument instanceof UnaryOperatorExpression unary && unary.getOperator() == TokenKind.MINUS;
        Expression magnitude = negative ? ((UnaryOperatorExpression) argument).getX() : argument;
        if (!(magnitude instanceof IntLiteral literal)) {
            throw new Refused("literal");
        }
        long old = literal.getValue().longValue() * (negative ? -1 : 1);
        long changed = old + delta;
        if ((positive && (old <= 0 || changed <= 0)) || changed < Integer.MIN_VALUE || changed > Integer.MAX_VALUE) {
            throw new Refused("range");
        }
        return Long.toString(changed);
    }

    private static String replace(String source, Expression expression, String value) {
        return source.substring(0, expression.getStartOffset()) + value + source.substring(expression.getEndOffset());
    }

    private static Target target(String source, String file, List<ShapeTrace> trace, ShapeTrace node, boolean all) {
        Location at = node.location();
        if (!file.equals(at.file())) {
            throw new Refused("external");
        }
        if (node.scope().isEmpty()) {
            throw new Refused("scope");
        }
        if (!trace.contains(node)) {
            throw new Refused("stale");
        }
        if (!all && trace.stream().filter(other -> at.equals(other.location())).count() != 1) {
            throw new Refused("repeated");
        }
        var program = StarlarkFile.parse(ParserInput.fromString(source, file));
        if (!program.ok()) {
            throw new Refused("stale");
        }
        var finder = new Finder(at);
        finder.visit(program);
        if (finder.calls.size() != 1) {
            throw new Refused("stale");
        }
        CallExpression call = finder.calls.getFirst();
        int slot = node.scopeSlot();
        if (slot < 0 || call.getNumPositionalArguments() <= slot
                || trace.stream().anyMatch(other -> at.equals(other.location())
                    && (other.scopeSlot() != slot || other.scope().isEmpty()))) {
            throw new Refused("scope");
        }
        return new Target(call.getArguments().get(slot).getValue(), finder.owner, all);
    }

    private record Target(Expression scope, DefStatement owner, boolean all) {
        /** Follow only a single local binding. Sharing an intermediate scope must be an explicit decision. */
        Expression definition(Expression expression, boolean shared) {
            if (!(expression instanceof Identifier id) || owner == null) {
                return expression;
            }
            var bindings = new Bindings(id.getName());
            bindings.visit(owner);
            if (bindings.rebound || bindings.definitions.size() != 1) {
                throw new Refused("literal");
            }
            AssignmentStatement assignment = bindings.definitions.getFirst();
            if (!owner.getBody().contains(assignment) || assignment.getEndOffset() > id.getStartOffset()
                    || assignment.isAugmented()) {
                throw new Refused("literal");
            }
            if (!shared && bindings.uses > 2) {
                throw new Refused("shared");
            }
            return assignment.getRHS();
        }

        Division division() {
            if (!(definition(scope, false) instanceof IndexExpression index)
                    || !(index.getKey() instanceof IntLiteral key)
                    || !(definition(index.getObject(), all) instanceof CallExpression split)
                    || !(split.getFunction() instanceof Identifier function) || !function.getName().equals("split")
                    || split.getNumPositionalArguments() != 3
                    || !(split.getArguments().get(1).getValue() instanceof StringLiteral axis)
                    || !(split.getArguments().get(2).getValue() instanceof ListExpression shares)
                    || split.getArguments().stream().skip(3).anyMatch(arg -> !"names".equals(arg.getName()))) {
                throw new Refused("split");
            }
            for (var share : shares.getElements()) {
                adjusted(share, 0, true);
            }
            Axis along = switch (axis.getValue()) {
                case "x" -> Axis.X;
                case "y" -> Axis.Y;
                case "z" -> Axis.Z;
                default -> throw new Refused("split");
            };
            int slot = key.getValue().intValue();
            if (slot < 0 || slot >= shares.getElements().size()) {
                throw new Refused("split");
            }
            return new Division(along, shares.getElements(), slot);
        }
    }

    private static final class Finder extends NodeVisitor {
        private final Location location;
        private final List<CallExpression> calls = new ArrayList<>();
        private DefStatement enclosing;
        private DefStatement owner;

        Finder(Location location) {
            this.location = location;
        }

        @Override
        public void visit(DefStatement def) {
            enclosing = def;
            super.visit(def);
            enclosing = null;
        }

        @Override
        public void visit(CallExpression call) {
            if (location.equals(call.getLparenLocation())) {
                calls.add(call);
                owner = enclosing;
            }
            super.visit(call);
        }
    }

    private static final class Bindings extends NodeVisitor {
        private final String name;
        private final List<AssignmentStatement> definitions = new ArrayList<>();
        private int uses;
        private boolean rebound;

        Bindings(String name) {
            this.name = name;
        }

        @Override
        public void visit(AssignmentStatement assignment) {
            if (assignment.getLHS() instanceof Identifier id && name.equals(id.getName())) {
                definitions.add(assignment);
            } else if (assignment.getLHS() instanceof ListExpression tuple) {
                rebound |= binds(tuple);
            }
            super.visit(assignment);
        }

        private boolean binds(Expression variable) {
            return variable instanceof ListExpression fields ? fields.getElements().stream().anyMatch(this::binds)
                : variable instanceof Identifier id && name.equals(id.getName());
        }

        @Override
        public void visit(ForStatement loop) {
            rebound |= binds(loop.getVars());
            super.visit(loop);
        }

        @Override
        public void visit(Comprehension.For loop) {
            rebound |= binds(loop.getVars());
            super.visit(loop);
        }

        @Override
        public void visit(Identifier id) {
            if (name.equals(id.getName())) {
                uses++;
            }
        }
    }
}
