package io.github.izakyl.folkways.core.build.draft;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.izakyl.folkways.core.build.draft.DesignPreview.Part;
import io.github.izakyl.folkways.core.build.ship.RoomPort;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.ModList;
import net.starlark.java.annot.Param;
import net.starlark.java.annot.StarlarkBuiltin;
import net.starlark.java.annot.StarlarkMethod;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkInt;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.StarlarkValue;
import net.starlark.java.eval.Tuple;
import net.starlark.java.syntax.Location;

/** A fitted child drawing. Its ports, cells and joints all use the same translation. */
@StarlarkBuiltin(name = "instance", doc = "A placed drawing, with its translated ports.")
public record Composed(Part part, Location location, String role) implements StarlarkValue {

    public Composed {
        Pattern.reserve(part.draft().cells().size());
    }

    @StarlarkMethod(name = "ports", structField = true, doc = "The instance's placed ports.")
    public Tuple ports() {
        return Tuple.copyOf(part.ports().stream().map(port -> new Terminal(this, port)).toList());
    }

    /** Retain the owner when choosing a terminal, so its other cells still obstruct a route. */
    @StarlarkBuiltin(name = "terminal", doc = "One named port of a placed shape.")
    public record Terminal(Composed owner, RoomPort port) implements StarlarkValue {
        @StarlarkMethod(name = "id", structField = true, doc = "The port's local name.")
        public String id() {
            return port.id();
        }

        @StarlarkMethod(name = "type", structField = true, doc = "The connection medium.")
        public String type() {
            return port.type();
        }

        @StarlarkMethod(name = "at", structField = true, doc = "Position in the parent drawing.")
        public Point at() {
            return Point.of(port.at());
        }
    }

    @StarlarkMethod(name = "port", doc = "Select a terminal by name.", parameters = {@Param(name = "name")})
    public Terminal port(String name) throws EvalException {
        var terminal = part.ports().stream().filter(port -> port.id().equals(name)).findFirst()
            .orElseThrow(() -> Starlark.errorf("%s has no port %s", role, name));
        return new Terminal(this, terminal);
    }

    /** Unlike ship walls, independent building cells may not overlap. Meet on adjacent faces. */
    Composed attach(String from, Composed other, String to, Location call) throws EvalException {
        RoomPort first = port(from).port();
        RoomPort second = other.port(to).port();
        if (this == other || !first.type().equals(second.type()) || first.face() != second.face().getOpposite()) {
            throw Starlark.errorf("attach needs distinct instances with compatible, opposite-facing ports");
        }
        BlockPos shift = first.at().relative(first.face()).subtract(second.at());
        var origin = other.part.origin().offset(shift);
        position(Point.of(origin));
        var ports = other.part.ports().stream().map(port -> port.placed(shift, Rotation.NONE)).toList();
        return new Composed(new Part(other.part.draft(), origin, ports), call, other.role());
    }

    @StarlarkMethod(name = "scope", structField = true, doc = "The fitted bounds in the parent drawing.")
    public Scope scope() {
        return Scope.over(BoundingBox.fromCorners(part.origin(),
            part.origin().offset(part.draft().extent().size()).offset(-1, -1, -1)));
    }

    static Composed instance(StarlarkThread thread, String name, Object at, Object size, Object path,
            String facing, Dict<?, ?> knobs, Object source, Object blueprint) throws EvalException {
        Derivation.of(thread);
        BlockPos origin = at == Starlark.NONE ? BlockPos.ZERO : position(at);
        if (blueprint != Starlark.NONE) {
            if (!(blueprint instanceof String data) || source != Starlark.NONE || size != Starlark.NONE
                    || path != Starlark.NONE || !knobs.isEmpty() || !facing.equals("north")) {
                throw Starlark.errorf("blueprint instances accept only at and blueprint");
            }
            var draft = DesignPreview.blueprint(DesignSource.decode(data));
            return new Composed(new Part(draft, origin), thread.getCallerLocation(), name);
        }
        Direction face = Direction.byName(facing);
        ResourceLocation id = Pattern.libraryId(name);
        if (face == null || !face.getAxis().isHorizontal() || id == null || name.startsWith("//")
                || source != Starlark.NONE && !(source instanceof String)) {
            throw Starlark.errorf("instance needs a pattern id, a horizontal facing and optional source text");
        }
        Hint hint = hint(size, path);
        Pattern pattern = Pattern.instance(id, source == Starlark.NONE ? null : (String) source);
        var site = new Commission(hint, settings(pattern.knobs(), knobs), DesignPreview.FLOOR, face,
            Patterns.seedOf(pattern, hint));
        Drawn drawn = pattern.drawOn(site);
        if (drawn instanceof Drawn.Refused failed) {
            throw Starlark.errorf("%s: %s %s", name, failed.why(), failed.detail());
        }
        Drawn.Ready ready = (Drawn.Ready) drawn;
        if (!ready.missing().isEmpty() || !ready.draft().unloaded().isEmpty()) {
            throw Starlark.errorf("%s: missing blocks %s", name, ready.missing());
        }
        BlockPos offset = origin.offset(hint.anchor().subtract(ready.corner()));
        var ports = pattern.portsAt(site).stream().map(port -> port.placed(offset, Rotation.NONE)).toList();
        var shape = new Composed(new Part(ready.draft(), origin, ports), thread.getCallerLocation(), id.toString());
        var bounds = shape.scope().bounds();
        for (var port : ports) {
            if (!bounds.isInside(port.at()) || bounds.isInside(port.at().relative(port.face()))) {
                throw Starlark.errorf("%s: port %s must face out of the shape", name, port.id());
            }
        }
        return shape;
    }

    private static BlockPos position(Object value) throws EvalException {
        if (!(value instanceof Point point) || Math.abs((long) point.x()) > Extent.MAX_EDGE
                || Math.abs((long) point.y()) > Extent.MAX_EDGE || Math.abs((long) point.z()) > Extent.MAX_EDGE) {
            throw Starlark.errorf("expected a point within %d cells of the anchor", Extent.MAX_EDGE);
        }
        return point.pos();
    }

    private static Hint hint(Object size, Object path) throws EvalException {
        if (path == Starlark.NONE) {
            if (size == Starlark.NONE) {
                return new Hint.Zone(BlockPos.ZERO, BlockPos.ZERO);
            }
            BlockPos span = position(size);
            if (span.getX() < 1 || span.getY() < 1 || span.getZ() < 1) {
                throw Starlark.errorf("instance size must be positive");
            }
            return new Hint.Zone(BlockPos.ZERO, span.offset(-1, -1, -1));
        }
        if (size != Starlark.NONE || !(path instanceof Sequence<?> points)
                || points.size() < 2 || points.size() > Hint.MOST_POINTS) {
            throw Starlark.errorf("use either size or a path of 2 to %d points", Hint.MOST_POINTS);
        }
        List<BlockPos> cells = new ArrayList<>();
        for (Object point : points) {
            cells.add(position(point));
        }
        return new Hint.Path(cells);
    }

    static Chosen settings(Schema schema, Dict<?, ?> knobs) throws EvalException {
        var saved = Chosen.defaults(schema).save();
        for (var entry : knobs.entrySet()) {
            if (!(entry.getKey() instanceof String key)) {
                throw Starlark.errorf("instance parameter names must be strings");
            }
            var setting = schema.find(key).orElseThrow(() -> Starlark.errorf("unknown parameter %s", key));
            Object value = entry.getValue();
            if (setting instanceof Schema.Setting.Flag && value instanceof Boolean flag) {
                saved.putBoolean(key, flag);
            } else if (setting instanceof Schema.Setting.Count && value instanceof StarlarkInt number) {
                saved.putInt(key, number.toInt(key));
            } else if (setting instanceof Schema.Setting.Choice && value instanceof String option) {
                saved.putString(key, option);
            } else if (setting instanceof Schema.Setting.Items && value instanceof String text) {
                try {
                    var items = TagParser.parseTag(text);
                    if (items.isEmpty()) {
                        saved.remove(key);
                    } else {
                        saved.put(key, items);
                    }
                } catch (CommandSyntaxException invalid) {
                    throw Starlark.errorf("invalid item selection %s", key);
                }
            } else {
                throw Starlark.errorf("invalid parameter %s", key);
            }
        }
        try {
            return Chosen.load(schema, saved);
        } catch (RuntimeException invalid) {
            throw Starlark.errorf("invalid instance settings: %s", invalid.getMessage());
        }
    }

    static Object route(StarlarkThread thread, Sequence<?> inputs, String type, Sequence<?> avoid)
            throws EvalException {
        Derivation.of(thread);
        if (!inputs.isEmpty() && inputs.stream().allMatch(ShipShape.class::isInstance)) {
            if (!type.isEmpty() || !avoid.isEmpty()) {
                throw Starlark.errorf("ship routing uses all its rooms and ports");
            }
            return ShipVocabulary.route(thread, inputs);
        }
        if (!type.isEmpty() && !type.equals("rs2") && !type.equals("shaft")) {
            throw Starlark.errorf("route type must be rs2 or shaft");
        }
        List<Composed> order = new ArrayList<>();
        Map<Composed, List<RoomPort>> selected = new IdentityHashMap<>();
        Set<String> required = new HashSet<>();
        if (!type.isEmpty()) {
            required.add(type);
        }
        for (Object input : inputs) {
            Drafting.checkTime();
            if (input instanceof Composed shape) {
                if (selected.containsKey(shape)) {
                    throw Starlark.errorf("route cannot take the same instance twice");
                }
                order.add(shape);
                selected.put(shape, shape.part().ports().stream()
                    .filter(port -> type.isEmpty() || type.equals(port.type())).toList());
            } else if (input instanceof Terminal terminal) {
                var port = terminal.port();
                if ((!type.isEmpty() && !type.equals(port.type()))
                        || !port.type().equals("rs2") && !port.type().equals("shaft")) {
                    throw Starlark.errorf("route cannot use %s port %s", port.type(), port.id());
                }
                required.add(port.type());
                var shape = terminal.owner();
                var previous = selected.getOrDefault(shape, List.of());
                if (previous.contains(port)) {
                    throw Starlark.errorf("route repeats terminal %s", port.id());
                }
                if (!selected.containsKey(shape)) {
                    order.add(shape);
                }
                var ports = new ArrayList<>(previous);
                ports.add(port);
                selected.put(shape, ports);
            } else {
                throw Starlark.errorf("route needs instances, their named terminals or ship shapes");
            }
        }
        for (Object value : avoid) {
            if (!(value instanceof Composed obstacle) || selected.containsKey(obstacle)) {
                throw Starlark.errorf("avoid needs distinct additional instances");
            }
            order.add(obstacle);
            selected.put(obstacle, List.of());
        }
        List<Part> parts = order.stream().map(shape -> new Part(shape.part().draft(), shape.part().origin(),
            selected.get(shape))).toList();
        for (String medium : required) {
            if (parts.stream().flatMap(part -> part.ports().stream())
                    .filter(port -> port.type().equals(medium)).limit(2).count() < 2) {
                throw Starlark.errorf("route needs at least two %s terminals", medium);
            }
        }
        if (parts.isEmpty()) {
            return Starlark.NONE;
        }
        var result = DesignPreview.compose(parts, true, mod -> ModList.get() != null && ModList.get().isLoaded(mod));
        return DesignPreview.wiring(result.nets()).<Object>map(part ->
            new Composed(part, thread.getCallerLocation(), "route")).orElse(Starlark.NONE);
    }

    void claim(Set<BlockPos> claimed) throws EvalException {
        for (var cell : part.draft().cells()) {
            Drafting.checkTime();
            var at = part.origin().offset(cell.offset());
            if (!cell.state().isAir() && !claimed.add(at)) {
                throw Starlark.errorf("instances overlap at %s", at.toShortString());
            }
        }
    }

    List<Joint> joints() {
        return part.draft().joints().stream().map(joint -> joint.moved(part.origin())).toList();
    }

    List<Vocabulary.Made> parts() {
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        Map<BlockPos, StructurePayload> payloads = new LinkedHashMap<>();
        Set<BlockPos> air = new HashSet<>();
        for (var cell : part.draft().cells()) {
            Drafting.checkTime();
            BlockPos at = cell.offset().offset(part.origin());
            if (cell.state().isAir()) {
                air.add(at);
            } else {
                blocks.put(at, cell.state());
                if (cell.payload().present()) {
                    payloads.put(at, cell.payload());
                }
            }
        }
        List<Vocabulary.Made> output = new ArrayList<>();
        if (!air.isEmpty()) {
            var clear = new Massing.Part(role + ".clear", Set.of(), new Solid.Cells(air), Skin.cleared(),
                Massing.Over.EMPTY, role);
            output.add(new Vocabulary.Made(clear, Optional.empty(), location));
        }
        if (!blocks.isEmpty()) {
            var stamp = new Skin.Stamped(blocks, List.of(), payloads);
            output.add(new Vocabulary.Made(new Massing.Part(role, new Solid.Cells(blocks.keySet()), stamp),
                Optional.of(scope()), location));
        }
        return output;
    }
}
