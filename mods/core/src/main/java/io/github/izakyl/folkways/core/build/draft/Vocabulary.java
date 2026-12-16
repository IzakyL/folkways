package io.github.izakyl.folkways.core.build.draft;

import io.github.izakyl.folkways.core.build.ship.RoomPort;
import com.google.common.collect.ImmutableMap;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.card.api.notice.Notice;
import io.github.izakyl.folkways.core.item.api.ItemFilter;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.work.api.Joint;
import io.github.izakyl.folkways.core.world.api.StructurePayload;
import io.github.izakyl.folkways.core.work.api.UnloadedBlock;
import net.minecraft.nbt.CompoundTag;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.starlark.java.annot.Param;
import net.starlark.java.annot.StarlarkBuiltin;
import net.starlark.java.annot.StarlarkMethod;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Printer;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkCallable;
import net.starlark.java.eval.StarlarkFloat;
import net.starlark.java.eval.StarlarkInt;
import net.starlark.java.eval.StarlarkList;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.StarlarkValue;
import net.starlark.java.eval.Tuple;
import net.starlark.java.syntax.Location;

@StarlarkBuiltin(name = "folkways", doc = "What a folkways pattern can say.")
public final class Vocabulary implements StarlarkValue {

    private static final Vocabulary INSTANCE = new Vocabulary();

    private Vocabulary() {
    }

    static ImmutableMap<String, Object> predeclared() {
        ImmutableMap.Builder<String, Object> environment = ImmutableMap.builder();
        Starlark.addMethods(environment, INSTANCE);
        Starlark.addMethods(environment, new ShipVocabulary());
        return environment.build();
    }

    @StarlarkMethod(name = "instance", doc = "Fit a named or embedded drawing at a point.",
        parameters = {@Param(name = "id"),
            @Param(name = "at", defaultValue = "None", named = true, positional = false),
            @Param(name = "size", defaultValue = "None", named = true, positional = false),
            @Param(name = "path", defaultValue = "None", named = true, positional = false),
            @Param(name = "facing", defaultValue = "'north'", named = true, positional = false),
            @Param(name = "knobs", defaultValue = "{}", named = true, positional = false),
            @Param(name = "source", defaultValue = "None", named = true, positional = false),
            @Param(name = "blueprint", defaultValue = "None", named = true, positional = false)},
        useStarlarkThread = true)
    public Composed instance(String id, Object at, Object size, Object path, String facing, Dict<?, ?> knobs,
            Object source, Object blueprint, StarlarkThread thread) throws EvalException {
        try {
            return Composed.instance(thread, id, at, size, path, facing, knobs, source, blueprint);
        } catch (IllegalArgumentException failed) {
            throw Starlark.errorf("instance %s: %s", id, failed.getMessage());
        }
    }

    @StarlarkMethod(name = "route", doc = "Connect the compatible ports of placed shapes.",
        parameters = {@Param(name = "shapes"),
            @Param(name = "type", defaultValue = "''", named = true, positional = false),
            @Param(name = "avoid", defaultValue = "[]", named = true, positional = false)},
        useStarlarkThread = true)
    public Object route(Sequence<?> shapes, String type, Sequence<?> avoid, StarlarkThread thread) throws EvalException {
        try {
            return Composed.route(thread, shapes, type, avoid);
        } catch (IllegalArgumentException failed) {
            throw Starlark.errorf("route: %s", failed.getMessage());
        }
    }

    @StarlarkMethod(name = "port", doc = "A named room connection at a boundary cell.",
        parameters = {@Param(name = "id"), @Param(name = "type"),
            @Param(name = "face"), @Param(name = "at"),
            @Param(name = "spin", defaultValue = "'any'", named = true, positional = false)})
    public RoomPort port(String id, String type,
            String face, Point at, String spin) throws EvalException {
        try {
            return new RoomPort(id, type,
                Direction.byName(face), at.pos(), RoomPort.Spin.parse(spin));
        } catch (IllegalArgumentException invalid) {
            throw Starlark.errorf("%s", invalid.getMessage());
        }
    }

    public static String help() {
        var names = predeclared().keySet();
        String vocabulary = Arrays.stream(Vocabulary.class.getMethods())
            .map(method -> method.getAnnotation(StarlarkMethod.class))
            .filter(method -> method != null && names.contains(method.name()))
            .sorted(Comparator.comparing(StarlarkMethod::name))
            .map(Vocabulary::describe)
            .collect(Collectors.joining("\n"));
        return """
            Pass exactly one of pattern=id or source=program to draft or build. A program defines draw(site)
            and returns a list of parts. Declare accepts = ["zone"] or ["path"] if restricting marks.
            Optional knobs declare settings. lang supplies words for reject and translated.
            Pattern source is capped at %d characters. Inline programs can be assembled in the calling script.
            Path points and area corners are the ground cells the building stands on, as clicked with the Colony Book.
            Building content starts at Y+1. Foundations, ballast and grading can also work at or below the marked Y.
            For railway, use the cell beneath an existing track or the adjacent ground cell along its open end.
            site.zone is the oriented marked scope. site.path.points gives path points; site.kind gives the mark kind.
            site.flag/count/choice/items(key) read knobs. Use load() for installed pattern libraries.

            Solid pad:
            def draw(site):
                return [part("pad", box(site.zone.at(y = 1)), ["minecraft:stone_bricks"])]

            Pad with a palette from a shipped library:
            load("folkways_vanilla:materials.star", "offer")
            def draw(site):
                palette = offer(["minecraft:cobblestone"], ["minecraft:stone"])
                return [part("pad", box(site.zone.at(y = 1)), palette)]

            Pattern vocabulary
            """.formatted(Profile.MAX_PATTERN_SOURCE) + vocabulary + "\n\nScope methods and fields\n" + Arrays.stream(Scope.class.getMethods())
                .map(method -> method.getAnnotation(StarlarkMethod.class))
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(StarlarkMethod::name))
                .map(Vocabulary::describe)
                .collect(Collectors.joining("\n"));
    }

    private static String describe(StarlarkMethod method) {
        List<String> params = new ArrayList<>();
        for (Param param : method.parameters()) {
            if (!param.positional() && !params.contains("*")) {
                params.add("*");
            }
            params.add(param.name() + (param.defaultValue().isEmpty() ? "" : "=" + param.defaultValue()));
        }
        if (!method.extraPositionals().name().isEmpty()) {
            params.add("*" + method.extraPositionals().name());
        }
        String signature = method.name() + (method.structField() ? "" : "(" + String.join(", ", params) + ")");
        String doc = method.doc();
        int sentence = doc.indexOf(". ");
        return signature + " — " + (sentence < 0 ? doc : doc.substring(0, sentence + 1));
    }

    @StarlarkBuiltin(name = "translation", doc = "A translation key used as a rejection's argument.")
    public record Translation(String key) implements StarlarkValue {
        @Override
        public boolean isImmutable() {
            return true;
        }
    }

    @StarlarkMethod(name = "translated", doc = "An argument read from this pattern's lang dictionary in the player's language.",
        parameters = {@Param(name = "key")})
    public Translation translated(String key) throws EvalException {
        checkTranslationKey(key);
        return new Translation(key);
    }

    @StarlarkMethod(name = "reject", doc = "Stop drawing with a key in this pattern's lang dictionary and up to four arguments."
        + " Arguments are text, numbers, booleans, or translated(key).",
        parameters = {@Param(name = "key")}, extraPositionals = @Param(name = "args"), useStarlarkThread = true)
    public Object reject(String key, Tuple args, StarlarkThread thread) throws EvalException {
        checkTranslationKey(key);
        if (args.size() > Notice.MAX_ARGS) {
            throw Starlark.errorf("reject takes at most %d arguments", Notice.MAX_ARGS);
        }
        Derivation drawing = Derivation.of(thread);
        String scoped = drawing.translationKey(key);
        List<Notice.Arg> words = new ArrayList<>();
        for (Object arg : args) {
            if (arg instanceof Translation translation) {
                words.add(Notice.named(drawing.translationKey(translation.key())));
            } else if (arg instanceof String || arg instanceof StarlarkInt || arg instanceof StarlarkFloat
                    || arg instanceof Boolean) {
                words.add(Notice.text(Starlark.str(arg)));
            } else {
                throw Starlark.errorf("reject arguments must be text, numbers, booleans, or translated(key)");
            }
        }
        throw drawing.reject(new Notice(scoped, words));
    }

    private static void checkTranslationKey(String key) throws EvalException {
        if (key.isBlank() || key.length() > Notice.MAX_KEY) {
            throw Starlark.errorf("a translation key must contain 1-%d characters", Notice.MAX_KEY);
        }
    }

    @StarlarkBuiltin(name = "shape", doc = "A region of a building's space.")
    public record Shape(Solid solid) implements StarlarkValue {

        @StarlarkMethod(name = "bounds", doc = "The scope this region was cut to, keeping the way it faces;"
            + " for a region with no frame of its own, the smallest box holding it, facing north.",
            structField = true)
        public Scope bounds() {
            return Facets.roomOf(solid);
        }

        @Override
        public boolean isImmutable() {
            return true;
        }
    }

    @StarlarkBuiltin(name = "part", doc = "One named region of a building, with what it is made of.")
    public record Made(Massing.Part part, Optional<Scope> scope, Location location, int scopeSlot)
            implements StarlarkValue {

        public Made(Massing.Part part, Optional<Scope> scope, Location location) {
            this(part, scope, location, -1);
        }

        public Made(Massing.Part part) {
            this(part, Optional.empty(), Location.BUILTIN);
        }

        // The input scope and call site are editor metadata and must not affect Starlark equality.
        @Override
        public boolean equals(Object other) {
            return other instanceof Made made && part.equals(made.part);
        }

        @Override
        public int hashCode() {
            return part.hashCode();
        }

        @StarlarkMethod(name = "region", doc = "The region this part covers, to go on building from.",
            structField = true)
        public Shape region() {
            return new Shape(part.solid());
        }

        @StarlarkMethod(name = "role", doc = "What this part is called.", structField = true)
        public String roleName() {
            return part.role();
        }

        @StarlarkMethod(name = "labels", doc = "Every name this part is known by, its role first.",
            structField = true)
        public StarlarkList<String> labelNames() {
            List<String> all = new ArrayList<>();
            all.add(part.role());
            all.addAll(part.labels());
            return StarlarkList.immutableCopyOf(all);
        }

        @Override
        public boolean isImmutable() {
            return true;
        }

        @Override
        public void repr(Printer printer) {
            printer.append("<part " + part.role() + ">");
        }
    }

    @StarlarkBuiltin(name = "joint", doc = "Two laid blocks the builders join once both stand.")
    public record Joined(Joint joint) implements StarlarkValue {

        @Override
        public boolean isImmutable() {
            return true;
        }
    }

    @StarlarkBuiltin(name = "knob", doc = "One thing the player fills in.")
    public record Knob(Schema.Setting setting, List<Face.Option> offered) implements StarlarkValue {

        public Knob {
            offered = List.copyOf(offered);
        }

        Knob(Schema.Setting setting) {
            this(setting, List.of());
        }
    }

    @StarlarkBuiltin(name = "option", doc = "One thing a choice offers, and the item whose icon it wears.")
    public record Offered(Face.Option option) implements StarlarkValue {
    }

    @StarlarkMethod(name = "point", doc = "A cell, counted from the site's anchor.",
        parameters = {@Param(name = "x"), @Param(name = "y"), @Param(name = "z")})
    public Point point(StarlarkInt x, StarlarkInt y, StarlarkInt z) throws EvalException {
        return new Point(x.toInt("x"), y.toInt("y"), z.toInt("z"));
    }

    @StarlarkMethod(
        name = "split",
        doc = "Divide a scope along its own x, y or z. A share is '3' cells, '0.5r' of the span, '~1' of what is"
            + " left by weight, '4*' or '~4*' repeated, a piece (its own size), or repeat(...). What no share"
            + " claims is an error unless rest says 'drop', 'center' or 'end'. symmetric keeps the halves"
            + " mirror images. names names each share's scopes. snap pulls cuts within tolerance onto planes an"
            + " earlier phase emitted under that label; emit leaves this split's cuts for later phases.",
        parameters = {
            @Param(name = "scope"), @Param(name = "axis"), @Param(name = "shares"),
            @Param(name = "rest", defaultValue = "'error'", named = true, positional = false),
            @Param(name = "symmetric", defaultValue = "False", named = true, positional = false),
            @Param(name = "names", defaultValue = "None", named = true, positional = false),
            @Param(name = "snap", defaultValue = "None", named = true, positional = false),
            @Param(name = "tolerance", defaultValue = "1", named = true, positional = false),
            @Param(name = "emit", defaultValue = "None", named = true, positional = false)},
        useStarlarkThread = true)
    public StarlarkList<Scope> split(Scope scope, String axis, Sequence<?> shares, String rest, boolean symmetric,
            Object names, Object snap, StarlarkInt tolerance, Object emit, StarlarkThread thread)
            throws EvalException {
        int along = scope.along(axis);
        if (scope.span(along) > Extent.MAX_EDGE || shares.size() > Extent.MAX_EDGE) {
            throw Starlark.errorf("split takes at most %d cells and shares", Extent.MAX_EDGE);
        }
        List<Splits.Share> parsed = new ArrayList<>();
        for (Object share : shares) {
            parsed.add(Splits.parse(share, along));
        }
        List<String> naming = names == Starlark.NONE ? null : Rule.strings(names);
        Splits.Layout layout = Splits.resolve(scope.span(along), parsed, naming, Splits.rest(rest), symmetric);

        List<Splits.Cut> cuts = layout.cuts();
        int[] starts = new int[cuts.size() + 1];
        int cursor = layout.lead();
        for (int index = 0; index < cuts.size(); index++) {
            starts[index] = cursor;
            cursor += cuts.get(index).size();
        }
        starts[cuts.size()] = cursor;

        if (snap != Starlark.NONE || emit != Starlark.NONE) {
            Derivation drawing = Derivation.of(thread);
            Direction way = squareAxis(scope, along);
            if (snap != Starlark.NONE) {
                List<Integer> planes = drawing.planes(Starlark.str(snap), way.getAxis());
                int reach = tolerance.toInt("tolerance");
                for (int index = 1; index < cuts.size(); index++) {
                    int boundary = boundary(scope, along, way, starts[index]);
                    Integer nearest = null;
                    for (int plane : planes) {
                        if (Math.abs(plane - boundary) <= reach
                            && (nearest == null || Math.abs(plane - boundary) < Math.abs(nearest - boundary))) {
                            nearest = plane;
                        }
                    }
                    if (nearest != null) {
                        int moved = offsetOf(scope, along, way, nearest);
                        if (moved > starts[index - 1] && moved < starts[index + 1]) {
                            starts[index] = moved;
                        }
                    }
                }
            }
            if (emit != Starlark.NONE) {
                for (int index = 1; index < cuts.size(); index++) {
                    drawing.emit(Starlark.str(emit), way.getAxis(), boundary(scope, along, way, starts[index]));
                }
            }
        }

        List<Scope> parts = new ArrayList<>(cuts.size());
        for (int index = 0; index < cuts.size(); index++) {
            Scope slice = scope.slice(along, starts[index], starts[index + 1] - starts[index]);
            String name = cuts.get(index).name();
            parts.add(name.isEmpty() ? slice : slice.named(name));
        }
        return StarlarkList.immutableCopyOf(parts);
    }

    private static Direction squareAxis(Scope scope, int along) throws EvalException {
        if (!scope.frame().square()) {
            throw Starlark.errorf("snapping and emitting need a scope square to the world, and this one lies"
                + " at an angle");
        }
        return Frame.nearest(scope.axis(along));
    }

    private static int boundary(Scope scope, int along, Direction way, int offset) {
        return (int) Math.round(component(scope.pointAt(along, offset), way.getAxis()));
    }

    private static int offsetOf(Scope scope, int along, Direction way, int boundary) {
        double start = component(scope.pointAt(along, 0), way.getAxis());
        return (int) Math.round((boundary - start) * way.getAxisDirection().getStep());
    }

    private static double component(Vec3 point, Direction.Axis axis) {
        return switch (axis) {
            case X -> point.x;
            case Y -> point.y;
            case Z -> point.z;
        };
    }

    @StarlarkMethod(
        name = "repeat",
        doc = "A share that tiles what a split leaves over with whole units: '4', '~4' or a piece, with gap '1',"
            + " '~1' or None between them. edges puts a gap before the first unit and after the last too.",
        parameters = {
            @Param(name = "unit"),
            @Param(name = "gap", defaultValue = "None", named = true, positional = false),
            @Param(name = "edges", defaultValue = "True", named = true, positional = false)})
    public Splits.RepeatValue repeat(Object unit, Object gap, boolean edges) {
        return new Splits.RepeatValue(unit, gap, edges);
    }

    @StarlarkMethod(
        name = "comp",
        doc = "The faces of a scope or of a shape, depth cells thick. A scope or a box offers 'sides' (the"
            + " default), 'all' faces, one face by name, 'edges' (twelve, named like 'front-left') or 'corners'"
            + " (eight). A roof offers 'slopes' and 'ridge': a slope's own y runs up the slope, so what is split"
            + " or stamped on it lies along it. Something stood up from an outline offers 'sides', one per edge"
            + " of its plan, 'top' and 'bottom'.",
        parameters = {
            @Param(name = "region"),
            @Param(name = "faces", defaultValue = "'sides'", named = true),
            @Param(name = "depth", defaultValue = "1", named = true, positional = false)})
    public StarlarkList<Scope> comp(Object region, String faces, StarlarkInt depth) throws EvalException {
        int thick = depth.toInt("depth");
        if (thick < 1) {
            throw Starlark.errorf("a comp is at least one cell deep, got %d", thick);
        }
        String selector = faces.toLowerCase(Locale.ROOT);
        if (region instanceof Scope scope) {
            return StarlarkList.immutableCopyOf(
                Facets.box(scope.frame(), scope.size(), scope.mirrored(), selector, thick));
        }
        return StarlarkList.immutableCopyOf(Facets.of(solidOf(region), selector, thick, false));
    }

    @StarlarkMethod(
        name = "outline",
        doc = "A plan drawn flat on the ground: the floor of a scope, or corners written out as [x, z] pairs on"
            + " a scope's own grid lines, (0, 0) being the corner its axes start at. An outline can be drawn in"
            + " or out as a whole with plan.offset(cells), which is how a courtyard or a set-back storey is cut.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "corners", defaultValue = "None", named = true, positional = false)})
    public Outline outline(Scope scope, Object corners) throws EvalException {
        if (corners == Starlark.NONE) {
            return Outline.around(scope);
        }
        List<double[]> written = cornersOf(scope,
            sequenceOf(corners, "an outline's corners are a list of [x, z] pairs"));
        return shaped(() -> new Outline(written));
    }

    @StarlarkMethod(name = "curved_hip", doc = "A continuous concave hip shell with smoothly raised corners."
        + " Rise, upturn and vertical thickness are measured in blocks.", parameters = {
            @Param(name = "scope"),
            @Param(name = "rise", defaultValue = "2.0", named = true, positional = false),
            @Param(name = "upturn", defaultValue = "1.0", named = true, positional = false),
            @Param(name = "thickness", defaultValue = "0.25", named = true, positional = false)})
    public Shape curvedHip(Scope scope, Object rise, Object upturn, Object thickness) throws EvalException {
        double up = number(rise, "rise");
        double corner = number(upturn, "upturn");
        double shell = number(thickness, "thickness");
        return new Shape(shaped(() -> new Solid.CurvedHip(scope.frame(), scope.size(), up, corner, shell)));
    }

    @StarlarkMethod(name = "fractional_box", doc = "A box with continuous local [x,y,z] limits in block units.",
        parameters = {@Param(name = "scope"), @Param(name = "low"), @Param(name = "high")})
    public Shape fractionalBox(Scope scope, Sequence<?> low, Sequence<?> high) throws EvalException {
        if (low.size() != 3 || high.size() != 3) {
            throw Starlark.errorf("a fractional box needs two [x,y,z] triples");
        }
        Vec3 a = new Vec3(number(low.get(0), "x"), number(low.get(1), "y"), number(low.get(2), "z"));
        Vec3 b = new Vec3(number(high.get(0), "x"), number(high.get(1), "y"), number(high.get(2), "z"));
        return new Shape(shaped(() -> new Solid.FractionalBox(scope.frame(), a, b)));
    }

    @StarlarkMethod(name = "box", doc = "The scope, filled.", parameters = {@Param(name = "scope")})
    public Shape box(Scope scope) {
        return new Shape(scope.solid());
    }

    @StarlarkMethod(
        name = "hollow",
        doc = "The scope with its interior taken out, leaving four walls. Open top and bottom.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "thickness", defaultValue = "1", named = true, positional = false)})
    public Shape hollow(Scope scope, StarlarkInt thickness) throws EvalException {
        int walls = thickness.toInt("thickness");
        return new Shape(shaped(() -> new Solid.Hollow(scope.frame(), scope.size(), walls)));
    }

    @StarlarkMethod(
        name = "gable",
        doc = "A pitched roof over the scope, its ridge along the scope's own x or z. A pitch is 1:1, 1:2 or 2:1.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "ridge", defaultValue = "'x'", named = true, positional = false),
            @Param(name = "rise", defaultValue = "1", named = true, positional = false),
            @Param(name = "run", defaultValue = "1", named = true, positional = false),
            @Param(name = "thickness", defaultValue = "1", named = true, positional = false)})
    public Shape gable(Scope scope, String ridge, StarlarkInt rise, StarlarkInt run, StarlarkInt thickness)
            throws EvalException {
        int along = scope.along(ridge);
        if (along == 1) {
            throw Starlark.errorf("a ridge runs along the scope's own x or z, not its y");
        }
        int up = rise.toInt("rise");
        int across = run.toInt("run");
        int courses = thickness.toInt("thickness");
        return new Shape(shaped(() -> new Solid.Gable(scope.frame(), scope.size(), along, up, across, courses)));
    }

    @StarlarkMethod(
        name = "shed",
        doc = "A single-slope roof over the scope, lowest at its front and climbing toward its back.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "rise", defaultValue = "1", named = true, positional = false),
            @Param(name = "run", defaultValue = "1", named = true, positional = false),
            @Param(name = "thickness", defaultValue = "1", named = true, positional = false)})
    public Shape shed(Scope scope, StarlarkInt rise, StarlarkInt run, StarlarkInt thickness) throws EvalException {
        int up = rise.toInt("rise");
        int across = run.toInt("run");
        int courses = thickness.toInt("thickness");
        return new Shape(shaped(() -> new Solid.Shed(scope.frame(), scope.size(), up, across, courses)));
    }

    @StarlarkMethod(
        name = "hip",
        doc = "A roof over the scope sloping up from all four eaves.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "rise", defaultValue = "1", named = true, positional = false),
            @Param(name = "run", defaultValue = "1", named = true, positional = false),
            @Param(name = "thickness", defaultValue = "1", named = true, positional = false)})
    public Shape hip(Scope scope, StarlarkInt rise, StarlarkInt run, StarlarkInt thickness) throws EvalException {
        int up = rise.toInt("rise");
        int across = run.toInt("run");
        int courses = thickness.toInt("thickness");
        return new Shape(shaped(() -> new Solid.Hip(scope.frame(), scope.size(), up, across, courses)));
    }

    @StarlarkMethod(
        name = "cylinder",
        doc = "An elliptic cylinder filling the scope, standing along its own x, y (the default) or z.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "axis", defaultValue = "'y'", named = true, positional = false)})
    public Shape cylinder(Scope scope, String axis) throws EvalException {
        int along = scope.along(axis);
        return new Shape(shaped(() -> new Solid.Cylinder(scope.frame(), scope.size(), along, false)));
    }

    @StarlarkMethod(name = "curved_beam",
        doc = "A parabolic beam, with thickness and end lift in hundredths of a block.",
        parameters = {@Param(name = "scope"), @Param(name = "thickness"), @Param(name = "lift")})
    public Shape curvedBeam(Scope scope, StarlarkInt thickness, StarlarkInt lift) throws EvalException {
        double thick = thickness.toInt("thickness") / 100.0;
        double up = lift.toInt("lift") / 100.0;
        return new Shape(shaped(() -> new Solid.CurvedBeam(scope.frame(), scope.size(), thick, up)));
    }

    @StarlarkMethod(name = "frustum",
        doc = "A round tapered column. Radii, top lean, height and base elevation use hundredths of a block;"
            + " zero height fills the remaining scope.",
        parameters = {@Param(name = "scope"), @Param(name = "bottom"), @Param(name = "top"),
            @Param(name = "lean", defaultValue = "0", named = true, positional = false),
            @Param(name = "height", defaultValue = "0", named = true, positional = false),
            @Param(name = "base", defaultValue = "0", named = true, positional = false)})
    public Shape frustum(Scope scope, StarlarkInt bottom, StarlarkInt top, StarlarkInt lean, StarlarkInt height,
            StarlarkInt base) throws EvalException {
        double radius = bottom.toInt("bottom") / 100.0;
        double tip = top.toInt("top") / 100.0;
        double shift = lean.toInt("lean") / 100.0;
        double elevation = base.toInt("base") / 100.0;
        double tall = height.toInt("height") == 0 ? scope.size().getY() - elevation : height.toInt("height") / 100.0;
        return new Shape(shaped(() -> new Solid.Frustum(scope.frame(), scope.size(), radius, tip, shift, tall,
            elevation)));
    }

    @StarlarkMethod(name = "cone", doc = "A cone standing in the scope, its point at the top.",
        parameters = {@Param(name = "scope")})
    public Shape cone(Scope scope) throws EvalException {
        return new Shape(shaped(() -> new Solid.Cylinder(scope.frame(), scope.size(), 1, true)));
    }

    @StarlarkMethod(name = "dome", doc = "Half an ellipsoid standing on the scope's floor and filling it.",
        parameters = {@Param(name = "scope")})
    public Shape dome(Scope scope) throws EvalException {
        return new Shape(shaped(() -> new Solid.Ellipsoid(scope.frame(), scope.size(), true)));
    }

    @StarlarkMethod(name = "sphere", doc = "An ellipsoid filling the scope.", parameters = {@Param(name = "scope")})
    public Shape sphere(Scope scope) throws EvalException {
        return new Shape(shaped(() -> new Solid.Ellipsoid(scope.frame(), scope.size(), false)));
    }

    @StarlarkMethod(
        name = "extrude",
        doc = "A plan stood up: an outline, or a list of [x, z] corners on the scope's own grid lines, (0, 0)"
            + " being the corner its axes start at. It rises straight up from the scope's floor by height cells"
            + " (the scope's own height when 0).",
        parameters = {
            @Param(name = "scope"), @Param(name = "plan"),
            @Param(name = "height", defaultValue = "0", named = true, positional = false)})
    public Shape extrude(Scope scope, Object plan, StarlarkInt height) throws EvalException {
        List<double[]> corners = plan instanceof Outline drawn ? drawn.corners()
            : cornersOf(scope, sequenceOf(plan, "a plan is an outline or a list of [x, z] corners"));
        int tall = height.toInt("height");
        int minY = scope.bounds().minY();
        int maxY = minY + (tall == 0 ? scope.size().getY() : tall) - 1;
        return new Shape(shaped(() -> new Solid.Prism(corners, minY, maxY)));
    }

    private static List<double[]> cornersOf(Scope scope, Sequence<?> written) throws EvalException {
        List<double[]> corners = new ArrayList<>();
        for (Object corner : written) {
            if (!(corner instanceof Sequence<?> pair) || pair.size() != 2) {
                throw Starlark.errorf("an outline corner is [x, z], got %s", Starlark.repr(corner));
            }
            Vec3 at = scope.frame().at(Starlark.toInt(pair.get(0), "x"), 0, Starlark.toInt(pair.get(1), "z"));
            corners.add(new double[] {at.x, at.z});
        }
        return corners;
    }

    @StarlarkMethod(
        name = "sweep",
        doc = "A band following a line of points (a site.path, or a list of points or [x, y, z] triples, whose y"
            + " may fall between cells): width cells across and height tall, shifted sideways by offset (to the"
            + " right of the way the line runs, when positive). With y it lies level at that height; without, it"
            + " climbs with the points.",
        parameters = {
            @Param(name = "line"),
            @Param(name = "width", defaultValue = "1", named = true, positional = false),
            @Param(name = "height", defaultValue = "1", named = true, positional = false),
            @Param(name = "y", defaultValue = "None", named = true, positional = false),
            @Param(name = "offset", defaultValue = "0", named = true, positional = false)})
    public Shape sweep(Object line, StarlarkInt width, StarlarkInt height, Object y, StarlarkInt offset)
            throws EvalException {
        List<double[]> centres;
        if (line instanceof DraftSite.PathLine path) {
            centres = path.centres();
        } else if (line instanceof Sequence<?> points) {
            centres = new ArrayList<>();
            for (Object point : points) {
                if (point instanceof Point cell) {
                    centres.add(new double[] {cell.x() + 0.5D, cell.y(), cell.z() + 0.5D});
                } else if (point instanceof Sequence<?> triple && triple.size() == 3) {
                    centres.add(new double[] {number(triple.get(0), "x") + 0.5D, number(triple.get(1), "y"),
                        number(triple.get(2), "z") + 0.5D});
                } else {
                    throw Starlark.errorf("a sweep follows points or [x, y, z] triples, got %s", Starlark.repr(point));
                }
            }
        } else {
            throw Starlark.errorf("a sweep follows a path or a list of points, got %s", Starlark.type(line));
        }
        int wide = width.toInt("width");
        int tall = height.toInt("height");
        int shift = offset.toInt("offset");
        boolean level = y != Starlark.NONE;
        int base = level ? Starlark.toInt(y, "y") : 0;
        return new Shape(shaped(() -> new Solid.Sweep(centres, wide, tall, base, !level, shift)));
    }

    @StarlarkMethod(
        name = "cells",
        doc = "Whole cells, as a region: a list of points or [x, y, z] triples. A pattern that works out its own"
            + " cuts and fills column by column hands them over this way.",
        parameters = {@Param(name = "points")})
    public Shape cells(Sequence<?> points) throws EvalException {
        int most = Lattice.maxCells();
        if (points.size() > most) {
            throw Starlark.errorf("cells takes at most %d points", most);
        }
        Set<BlockPos> filled = new HashSet<>();
        for (Object point : points) {
            if (point instanceof Point cell) {
                filled.add(cell.pos());
            } else if (point instanceof Sequence<?> triple && triple.size() == 3) {
                filled.add(new BlockPos(Starlark.toInt(triple.get(0), "x"), Starlark.toInt(triple.get(1), "y"),
                    Starlark.toInt(triple.get(2), "z")));
            } else {
                throw Starlark.errorf("cells are points or [x, y, z] triples, got %s", Starlark.repr(point));
            }
        }
        if (filled.isEmpty()) {
            throw Starlark.errorf("cells needs at least one cell");
        }
        return new Shape(new Solid.Cells(filled));
    }

    private static double number(Object value, String what) throws EvalException {
        if (value instanceof StarlarkInt whole) {
            return whole.toInt(what);
        }
        if (value instanceof StarlarkFloat part) {
            return part.toDouble();
        }
        throw Starlark.errorf("%s is a number, got %s", what, Starlark.type(value));
    }

    @StarlarkMethod(
        name = "under",
        doc = "Everything under a shape (a roof, usually) down to a floor: a scope's own floor or a height.",
        parameters = {@Param(name = "shape", named = true), @Param(name = "floor", named = true)})
    public Shape under(Object shape, Object floor) throws EvalException {
        Solid over = solidOf(shape);
        int floorY = floor instanceof Scope scope ? scope.bounds().minY() : Starlark.toInt(floor, "floor");
        return new Shape(shaped(() -> new Solid.Under(over, floorY)));
    }

    @StarlarkMethod(name = "subtract", doc = "The first region with the second taken out of it.",
        parameters = {@Param(name = "kept"), @Param(name = "taken")})
    public Shape subtract(Object kept, Object taken) throws EvalException {
        return new Shape(new Solid.Difference(solidOf(kept), solidOf(taken)));
    }

    @StarlarkMethod(name = "intersect", doc = "Only what two regions share. Regions that share nothing are an"
        + " error; trim answers None instead.",
        parameters = {@Param(name = "one"), @Param(name = "other")})
    public Shape intersect(Object one, Object other) throws EvalException {
        Solid first = solidOf(one);
        Solid second = solidOf(other);
        return new Shape(shaped(() -> new Solid.Intersection(first, second)));
    }

    @StarlarkMethod(
        name = "trim",
        doc = "A region cut back to what lies inside another, or None where nothing of it does. This is how a"
            + " piece of a rule that runs past what holds it is kept in bounds.",
        parameters = {@Param(name = "region"), @Param(name = "to", named = true)},
        allowReturnNones = true)
    public Shape trim(Object region, Object to) throws EvalException {
        Solid kept = solidOf(region);
        Solid limit = solidOf(to);
        if (!kept.bounds().intersects(limit.bounds())) {
            return null;
        }
        Solid cut = new Solid.Intersection(kept, limit);
        BoundingBox shared = checkedScan(cut.bounds());
        Drafting.checkTime();
        for (BlockPos cell : BlockPos.betweenClosed(shared.minX(), shared.minY(), shared.minZ(), shared.maxX(),
                shared.maxY(), shared.maxZ())) {
            if (Octants.of(cut, cell.getX(), cell.getY(), cell.getZ()) != Octants.NONE) {
                return new Shape(cut);
            }
        }
        return null;
    }

    @StarlarkMethod(name = "arched", doc = "Lift a shape continuously along a scope's z axis."
        + " End heights differ by end; rise is the extra height above their straight line.",
        parameters = {@Param(name = "shape"), @Param(name = "along"), @Param(name = "rise"),
            @Param(name = "end", defaultValue = "0", named = true, positional = false)})
    public Shape arched(Object shape, Scope along, StarlarkInt rise, StarlarkInt end) throws EvalException {
        Solid inner = solidOf(shape);
        int up = rise.toInt("rise");
        int dy = end.toInt("end");
        return new Shape(shaped(() -> new Solid.Arched(inner, along.frame(), along.size().getZ() - 1, up, dy)));
    }

    @StarlarkMethod(name = "vault", doc = "An arched opening filling a scope: straight sides up to its springing,"
        + " then a circular segment rise cells high across its depth. grow widens the curve only, so the"
        + " difference of a grown and a plain vault is the arch ring.",
        parameters = {@Param(name = "scope"), @Param(name = "rise"),
            @Param(name = "grow", defaultValue = "0", named = true, positional = false)})
    public Shape vault(Scope scope, StarlarkInt rise, StarlarkInt grow) throws EvalException {
        int up = rise.toInt("rise");
        int wider = grow.toInt("grow");
        return new Shape(shaped(() -> new Solid.Vault(scope.frame(), scope.size(), up, wider)));
    }

    @StarlarkMethod(name = "pointed_vault", doc = "A two-centred pointed opening across local z, extruded along x."
        + " rise is at least half the span; grow offsets both circular radii and the straight jambs."
        + " inset draws its horizontal footprint inward continuously before growing the profile."
        + " clipped keeps a grown profile inside that horizontal footprint.",
        parameters = {@Param(name = "scope"), @Param(name = "rise"),
            @Param(name = "grow", defaultValue = "0", named = true, positional = false),
            @Param(name = "inset", defaultValue = "0", named = true, positional = false),
            @Param(name = "clipped", defaultValue = "False", named = true, positional = false)})
    public Shape pointedVault(Scope scope, Object rise, Object grow, Object inset, boolean clipped) throws EvalException {
        double up = number(rise, "rise");
        double wider = number(grow, "grow");
        double margin = number(inset, "inset");
        return new Shape(shaped(() -> new Solid.PointedVault(scope.frame(), scope.size(), up, wider, margin, clipped)));
    }

    @StarlarkMethod(name = "tube", doc = "A round tube along local [x, y, z] points in a scope."
        + " Coordinates and radius are continuous; segment ends are round.",
        parameters = {@Param(name = "scope"), @Param(name = "points"), @Param(name = "radius")})
    public Shape tube(Scope scope, Sequence<?> points, Object radius) throws EvalException {
        List<Vec3> line = new ArrayList<>();
        for (Object point : points) {
            if (!(point instanceof Sequence<?> triple) || triple.size() != 3) {
                throw Starlark.errorf("a tube follows [x, y, z] triples");
            }
            line.add(new Vec3(number(triple.get(0), "x"), number(triple.get(1), "y"), number(triple.get(2), "z")));
        }
        double reach = number(radius, "radius");
        return new Shape(shaped(() -> new Solid.Tube(scope.frame(), line, reach)));
    }

    @StarlarkMethod(name = "pitched_roof", doc = "A continuous two-plane roof across local x, with its ridge along z."
        + " rise is the eave-to-ridge height; thickness is measured vertically.",
        parameters = {@Param(name = "scope"), @Param(name = "rise"),
            @Param(name = "thickness", defaultValue = "0.375", named = true, positional = false)})
    public Shape pitchedRoof(Scope scope, Object rise, Object thickness) throws EvalException {
        double up = number(rise, "rise");
        double course = number(thickness, "thickness");
        return new Shape(shaped(() -> new Solid.PitchedRoof(scope.frame(), scope.size(), up, course)));
    }

    @StarlarkMethod(name = "group", doc = "Several shapes or scopes as one.", parameters = {@Param(name = "shapes")})
    public Shape group(Sequence<?> shapes) throws EvalException {
        List<Solid> solids = new ArrayList<>();
        for (Object shape : shapes) {
            solids.add(solidOf(shape));
        }
        return new Shape(shaped(() -> new Solid.Group(solids)));
    }

    @StarlarkMethod(
        name = "part",
        doc = "One named region of a building and its palette: a list of blocks in priority, or mix(...). fit is"
            + " 'solid', 'stepped' (including matching family slabs), 'layered' (column-centre sampling"
            + " with half-block heights), or 'connected' (face-connected columns"
            + " confined to a fitted support role or label, retaining the requested top height). orient lays logs and pillars"
            + " 'along' the region's longest axis, or along 'x', 'y' or 'z'. over says which cells drawn before"
            + " it may take: 'all', 'empty', or a list of labels.",
        parameters = {
            @Param(name = "role"), @Param(name = "region"), @Param(name = "palette"),
            @Param(name = "fit", defaultValue = "'solid'", named = true, positional = false),
            @Param(name = "orient", defaultValue = "'auto'", named = true, positional = false),
            @Param(name = "labels", defaultValue = "[]", named = true, positional = false),
            @Param(name = "over", defaultValue = "'all'", named = true, positional = false),
            @Param(name = "support", defaultValue = "''", named = true, positional = false)},
        useStarlarkThread = true)
    public Made part(String role, Object region, Object palette, String fit, String orient, Object labels,
            Object over, String support, StarlarkThread thread) throws EvalException {
        Fit how = switch (fit.toLowerCase(Locale.ROOT)) {
            case "solid" -> Fit.SOLID;
            case "stepped" -> Fit.STEPPED;
            case "connected" -> Fit.CONNECTED;
            case "layered" -> Fit.LAYERED;
            default -> throw Starlark.errorf(
                "a part is fitted 'solid', 'stepped', 'layered' or 'connected', not '%s' — to empty cells use clear()", fit);
        };
        Solid solid = solidOf(region);
        Direction.Axis axis = switch (orient.toLowerCase(Locale.ROOT)) {
            case "auto" -> null;
            case "along" -> longest(solid.bounds());
            case "x" -> Direction.Axis.X;
            case "y" -> Direction.Axis.Y;
            case "z" -> Direction.Axis.Z;
            default -> throw Starlark.errorf("orient is 'auto', 'along', 'x', 'y' or 'z', not '%s'", orient);
        };
        Materials materials = materialsOf(palette);
        return new Made(new Massing.Part(role, labelsOf(labels), solid,
            shaped(() -> new Skin.Fitted(materials, how, axis, support)), overOf(over), role),
            region instanceof Scope scope ? Optional.of(scope) : Optional.empty(), thread.getCallerLocation(), 1);
    }

    @StarlarkMethod(
        name = "clear",
        doc = "A region that must end up empty. Declared after a part, this is how a doorway is cut.",
        parameters = {
            @Param(name = "role"), @Param(name = "region"),
            @Param(name = "labels", defaultValue = "[]", named = true, positional = false),
            @Param(name = "over", defaultValue = "'all'", named = true, positional = false)},
        useStarlarkThread = true)
    public Made clear(String role, Object region, Object labels, Object over, StarlarkThread thread)
            throws EvalException {
        return new Made(new Massing.Part(role, labelsOf(labels), solidOf(region), Skin.cleared(), overOf(over), role),
            region instanceof Scope scope ? Optional.of(scope) : Optional.empty(), thread.getCallerLocation(), 1);
    }

    @StarlarkMethod(
        name = "mix",
        doc = "A palette whose blocks are mixed by weight: {'minecraft:cobblestone': 7, 'minecraft:mossy_cobblestone': 3}.",
        parameters = {@Param(name = "weights")})
    public Materials mix(Dict<?, ?> weights) throws EvalException {
        List<ItemFilter> filters = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        for (Map.Entry<?, ?> entry : weights.entrySet()) {
            filters.add(filter(Starlark.str(entry.getKey())));
            each.add(Starlark.toInt(entry.getValue(), "weight"));
        }
        return shaped(() -> new Materials(filters, each));
    }

    @StarlarkMethod(
        name = "piece",
        doc = "A piece of building, as a character key and a stack of layers, bottom layer first. Each layer is a"
            + " list of rows, front row first. stretch names the columns ('x'), layers ('y') and rows ('z') that"
            + " may repeat or drop to fit a scope.",
        parameters = {
            @Param(name = "key", named = true),
            @Param(name = "layers", named = true),
            @Param(name = "stretch", defaultValue = "{}", named = true, positional = false)})
    public Piece piece(Dict<?, ?> key, Sequence<?> layers, Dict<?, ?> stretch) throws EvalException {
        var missing = new TreeSet<ResourceLocation>();
        Map<Character, Optional<BlockState>> written = new LinkedHashMap<>();
        Map<Character, CompoundTag> absent = new HashMap<>();
        for (Map.Entry<?, ?> entry : key.entrySet()) {
            String mark = String.valueOf(entry.getKey());
            if (mark.length() != 1) {
                throw Starlark.errorf("a piece's key runs one character to one state, and '%s' is %d",
                    mark, mark.length());
            }
            Object value = entry.getValue();
            written.put(mark.charAt(0),
                value == null || value == Starlark.NONE ? Optional.empty()
                    : Optional.of(stateOf(String.valueOf(value), missing)));
            if (written.get(mark.charAt(0)).filter(state -> state.is(Blocks.STRUCTURE_VOID)).isPresent()) {
                absent.put(mark.charAt(0), unknownState(String.valueOf(value)));
            }
        }

        int height = layers.size();
        if (height == 0) {
            throw Starlark.errorf("a piece has at least one layer");
        }
        int depth = -1;
        int wide = -1;
        Map<BlockPos, UnloadedBlock> unloaded = new LinkedHashMap<>();
        Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
        for (int y = 0; y < height; y++) {
            if (!(layers.get(y) instanceof Sequence<?> rows)) {
                throw Starlark.errorf("a layer is a list of rows, and layer %d is %s", y, Starlark.type(layers.get(y)));
            }
            if (depth < 0) {
                depth = rows.size();
            } else if (rows.size() != depth) {
                throw Starlark.errorf("layer %d has %d rows and layer 0 has %d", y, rows.size(), depth);
            }
            for (int row = 0; row < depth; row++) {
                String line = String.valueOf(rows.get(row));
                if (wide < 0) {
                    wide = line.length();
                } else if (line.length() != wide) {
                    throw Starlark.errorf("row %d of layer %d is %d characters and the first is %d",
                        row, y, line.length(), wide);
                }
                for (int x = 0; x < wide; x++) {
                    char mark = line.charAt(x);
                    Optional<BlockState> state = written.get(mark);
                    if (state == null) {
                        throw Starlark.errorf("'%c' is not in this piece's key", mark);
                    }
                    if (state.isPresent()) {
                        BlockPos at = new BlockPos(x, y, depth - 1 - row);
                        cells.put(at, state.get());
                        if (absent.containsKey(mark) && missing.contains(ResourceLocation.parse(absent.get(mark).getString("Name")))) {
                            unloaded.put(at, new UnloadedBlock(at, absent.get(mark), List.of()));
                        }
                    }
                }
            }
        }
        if (cells.isEmpty()) {
            throw Starlark.errorf("this piece holds no cell at all");
        }
        Vec3i size = new Vec3i(wide, height, depth);
        List<Set<Integer>> slices = slicesOf(stretch, wide, height, depth);
        return shaped(() -> new Piece(cells, size, slices, Map.of(), List.copyOf(missing), unloaded));
    }

    @StarlarkMethod(
        name = "template",
        doc = "A piece read from a structure file a data pack ships, as 'folkways_vanilla:cottage_door'. Its front row"
            + " is the one nearest the structure's own north, so it stamps the way a piece written out does.",
        parameters = {
            @Param(name = "id"),
            @Param(name = "stretch", defaultValue = "{}", named = true, positional = false)})
    public Piece template(String id, Dict<?, ?> stretch) throws EvalException {
        Piece found = Templates.find(id(id))
            .orElseThrow(() -> Starlark.errorf("no piece called '%s' is loaded; a pattern reads pieces from"
                + " data/<namespace>/%s/<name>.nbt", id, Templates.FOLDER));
        Vec3i size = found.size();
        List<Set<Integer>> slices = slicesOf(stretch, size.getX(), size.getY(), size.getZ());
        return slices.equals(found.stretch()) ? found
            : shaped(() -> new Piece(found.cells(), size, slices, found.payloads(), found.missing(), found.unloaded()));
    }

    private static List<Set<Integer>> slicesOf(Dict<?, ?> stretch, int width, int height, int depth)
            throws EvalException {
        List<Set<Integer>> slices = List.of(new TreeSet<>(), new TreeSet<>(), new TreeSet<>());
        for (Map.Entry<?, ?> entry : stretch.entrySet()) {
            String axis = String.valueOf(entry.getKey());
            int along = "xyz".indexOf(axis);
            if (along < 0 || axis.length() != 1) {
                throw Starlark.errorf("a piece stretches along 'x', 'y' or 'z', not '%s'", entry.getKey());
            }
            if (!(entry.getValue() instanceof Sequence<?> indices)) {
                throw Starlark.errorf("stretch names a list of slices per axis, got %s",
                    Starlark.type(entry.getValue()));
            }
            for (Object index : indices) {
                int slice = Starlark.toInt(index, "slice");
                slices.get(along).add(along == 2 ? depth - 1 - slice : slice);
            }
        }
        return slices;
    }

    @StarlarkMethod(name = "variants", doc = "Pieces of one kind at several sizes; a stamp lays the largest that fits.",
        parameters = {@Param(name = "pieces")})
    public Piece.Variants variants(Sequence<?> pieces) throws EvalException {
        List<Piece> all = new ArrayList<>();
        for (Object each : pieces) {
            if (!(each instanceof Piece piece)) {
                throw Starlark.errorf("variants holds pieces, got %s", Starlark.type(each));
            }
            all.add(piece);
        }
        return shaped(() -> new Piece.Variants(all));
    }

    @StarlarkMethod(
        name = "stamp",
        doc = "Lay a piece (or the largest of some variants that fits) into a scope, turned and mirrored to its"
            + " frame. fit is 'start' (the default), 'center', 'end', 'exact', 'stretch' to grow or shrink its"
            + " stretch slices to the scope, or 'tile' to lay it over and over until the scope is full. A piece"
            + " that does not fit is an error unless overflow = 'clip'.",
        parameters = {
            @Param(name = "role"), @Param(name = "piece"), @Param(name = "scope"),
            @Param(name = "swap", defaultValue = "{}", named = true, positional = false),
            @Param(name = "fit", defaultValue = "'start'", named = true, positional = false),
            @Param(name = "parity", defaultValue = "'error'", named = true, positional = false),
            @Param(name = "overflow", defaultValue = "'error'", named = true, positional = false),
            @Param(name = "labels", defaultValue = "[]", named = true, positional = false),
            @Param(name = "over", defaultValue = "'all'", named = true, positional = false)},
        useStarlarkThread = true)
    public Made stamp(String role, Object piece, Scope scope, Dict<?, ?> swap, String fit, String parity,
            String overflow, Object labels, Object over, StarlarkThread thread) throws EvalException {
        String how = fit.toLowerCase(Locale.ROOT);
        if (!List.of("start", "center", "end", "exact", "stretch", "tile").contains(how)) {
            throw Starlark.errorf("a stamp fits 'start', 'center', 'end', 'exact', 'stretch' or 'tile', not '%s'",
                fit);
        }
        boolean clip = switch (overflow.toLowerCase(Locale.ROOT)) {
            case "error" -> false;
            case "clip" -> true;
            default -> throw Starlark.errorf("overflow is 'error' or 'clip', not '%s'", overflow);
        };
        int[] room = {scope.size().getX(), scope.size().getY(), scope.size().getZ()};

        Piece chosen = choose(piece, room, how);
        Derivation.of(thread).missing(chosen.missing());
        if (how.equals("stretch")) {
            int[] target = new int[3];
            for (int axis = 0; axis < 3; axis++) {
                target[axis] = chosen.stretches(axis) ? Math.max(chosen.least(axis), room[axis]) : chosen.span(axis);
            }
            chosen = chosen.stretchedTo(target);
        }
        if (how.equals("tile")) {
            chosen = chosen.tiledTo(room);
        }

        int[] offset = new int[3];
        for (int axis = 0; axis < 3; axis++) {
            int spare = room[axis] - chosen.span(axis);
            if (spare < 0 && !clip) {
                throw Starlark.errorf("a piece %dx%dx%d does not fit a scope %dx%dx%d; pass overflow = 'clip' to"
                    + " keep what does", chosen.span(0), chosen.span(1), chosen.span(2), room[0], room[1], room[2]);
            }
            if (how.equals("exact") && spare != 0) {
                throw Starlark.errorf("fit = 'exact' needs a piece %dx%dx%d and the scope is %dx%dx%d",
                    chosen.span(0), chosen.span(1), chosen.span(2), room[0], room[1], room[2]);
            }
            offset[axis] = switch (how) {
                case "end" -> spare;
                case "center" -> {
                    if (Math.floorMod(spare, 2) != 0) {
                        yield switch (parity.toLowerCase(Locale.ROOT)) {
                            case "low" -> Math.floorDiv(spare, 2);
                            case "high" -> Math.floorDiv(spare, 2) + 1;
                            default -> throw Starlark.errorf("centring a piece %d cells along %s in %d leaves one"
                                + " cell over; pass parity = 'low' or 'high'", chosen.span(axis), "xyz".charAt(axis),
                                room[axis]);
                        };
                    }
                    yield spare / 2;
                }
                default -> 0;
            };
        }
        Map<BlockPos, BlockState> local = new LinkedHashMap<>();
        Map<BlockPos, UnloadedBlock> unloaded = new LinkedHashMap<>();
        Map<BlockPos, StructurePayload> payload = new LinkedHashMap<>();
        for (Map.Entry<BlockPos, BlockState> cell : chosen.cells().entrySet()) {
            BlockPos at = cell.getKey();
            int x = at.getX() + offset[0];
            int y = at.getY() + offset[1];
            int z = at.getZ() + offset[2];
            if (x >= 0 && x < room[0] && y >= 0 && y < room[1] && z >= 0 && z < room[2]) {
                local.put(at, cell.getValue());
                if (chosen.unloaded().containsKey(at)) {
                    unloaded.put(at, chosen.unloaded().get(at));
                }
                if (chosen.payloads().containsKey(at)) {
                    payload.put(at, chosen.payloads().get(at));
                }
            }
        }
        if (local.isEmpty()) {
            throw Starlark.errorf("nothing of this piece lies inside the scope it was stamped into");
        }
        Piece clipped = new Piece(local, chosen.size(), List.of(), payload, chosen.missing(), unloaded);
        Map<BlockPos, BlockState> cells = clipped.laidInto(scope, offset);
        Map<BlockPos, StructurePayload> payloads = clipped.payloadsInto(scope, offset);

        List<Swap> swaps = new ArrayList<>();
        for (Map.Entry<?, ?> entry : swap.entrySet()) {
            swaps.add(new Swap(filter(String.valueOf(entry.getKey())), materialsOf(entry.getValue())));
        }
        Set<BlockPos> filled = new LinkedHashSet<>(cells.keySet());
        return new Made(new Massing.Part(role, labelsOf(labels), shaped(() -> new Solid.Cells(filled)),
            shaped(() -> new Skin.Stamped(cells, swaps, payloads, clipped.unloadedInto(scope, offset))), overOf(over), role),
            Optional.of(scope), thread.getCallerLocation(), 2);
    }

    @StarlarkMethod(
        name = "blocks",
        doc = "Exact block states at exact cells, counted from the site's anchor: a dict from point to a state"
            + " written like 'minecraft:oak_stairs[facing=east]', 'minecraft:air' for a cell that must end up"
            + " empty. swap rewrites blocks to a palette as a stamp does.",
        parameters = {
            @Param(name = "role"), @Param(name = "cells"),
            @Param(name = "swap", defaultValue = "{}", named = true, positional = false),
            @Param(name = "labels", defaultValue = "[]", named = true, positional = false),
            @Param(name = "over", defaultValue = "'all'", named = true, positional = false)},
        useStarlarkThread = true)
    public Made blocks(String role, Dict<?, ?> cells, Dict<?, ?> swap, Object labels, Object over,
            StarlarkThread thread) throws EvalException {
        Map<String, BlockState> read = new HashMap<>();
        Map<BlockPos, BlockState> laid = new LinkedHashMap<>();
        Map<BlockPos, UnloadedBlock> unloaded = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : cells.entrySet()) {
            if (!(entry.getKey() instanceof Point at)) {
                throw Starlark.errorf("blocks maps points to states, and one key is %s",
                    Starlark.type(entry.getKey()));
            }
            String written = Starlark.str(entry.getValue());
            BlockState state = read.get(written);
            if (state == null) {
                state = stateOf(written, thread);
                read.put(written, state);
            }
            laid.put(at.pos(), state);
            if (state.is(Blocks.STRUCTURE_VOID) && missingState(written, BuiltInRegistries.BLOCK::containsKey, new TreeSet<>())) {
                unloaded.put(at.pos(), new UnloadedBlock(at.pos(), unknownState(written), List.of()));
            }
        }
        if (laid.isEmpty()) {
            throw Starlark.errorf("blocks was given no cell to lay");
        }
        List<Swap> swaps = new ArrayList<>();
        for (Map.Entry<?, ?> entry : swap.entrySet()) {
            swaps.add(new Swap(filter(String.valueOf(entry.getKey())), materialsOf(entry.getValue())));
        }
        Set<BlockPos> filled = new LinkedHashSet<>(laid.keySet());
        return new Made(new Massing.Part(role, labelsOf(labels), shaped(() -> new Solid.Cells(filled)),
            shaped(() -> new Skin.Stamped(laid, swaps, Map.of(), unloaded)), overOf(over), role),
            Optional.empty(), thread.getCallerLocation());
    }

    @StarlarkMethod(
        name = "joint",
        doc = "Join two track blocks this drawing lays with the curved or sloping track the game itself lays"
            + " between them, once both stand: a turn between two runs, or a climb between two level pieces"
            + " that point at each other. What the join costs is charged when it is built.",
        parameters = {@Param(name = "from"), @Param(name = "to")})
    public Joined joint(Point from, Point to) throws EvalException {
        return new Joined(shaped(() -> new Joint(from.pos(), to.pos())));
    }

    private static Piece choose(Object piece, int[] room, String how) throws EvalException {
        if (piece instanceof Piece one) {
            return one;
        }
        if (!(piece instanceof Piece.Variants variants)) {
            throw Starlark.errorf("a stamp lays a piece or variants, got %s", Starlark.type(piece));
        }
        Piece best = null;
        long bestVolume = -1;
        for (Piece candidate : variants.pieces()) {
            boolean fits = true;
            for (int axis = 0; axis < 3; axis++) {
                int least = how.equals("stretch") ? candidate.least(axis) : candidate.span(axis);
                fits &= how.equals("tile") || least <= room[axis];
            }
            long volume = (long) candidate.span(0) * candidate.span(1) * candidate.span(2);
            if (fits && volume > bestVolume) {
                best = candidate;
                bestVolume = volume;
            }
        }
        if (best == null) {
            throw Starlark.errorf("none of these %d variants fits a scope %dx%dx%d", variants.pieces().size(),
                room[0], room[1], room[2]);
        }
        return best;
    }

    private static final String AS_WRITTEN = "";

    @StarlarkMethod(
        name = "flag",
        doc = "A knob the player turns on or off.",
        parameters = {
            @Param(name = "key"),
            @Param(name = "default", defaultValue = "False", named = true, positional = false),
            @Param(name = "icon", defaultValue = "'minecraft:paper'", named = true, positional = false)})
    public Knob flag(String key, boolean byDefault, String icon) throws EvalException {
        return new Knob(new Schema.Setting.Flag(key, AS_WRITTEN, id(icon), byDefault));
    }

    @StarlarkMethod(
        name = "count",
        doc = "A knob the player dials between two bounds.",
        parameters = {
            @Param(name = "key"), @Param(name = "min"), @Param(name = "max"),
            @Param(name = "default", named = true, positional = false),
            @Param(name = "icon", defaultValue = "'minecraft:paper'", named = true, positional = false)})
    public Knob count(String key, StarlarkInt min, StarlarkInt max, StarlarkInt byDefault, String icon)
            throws EvalException {
        return new Knob(new Schema.Setting.Count(key, AS_WRITTEN, id(icon),
            min.toInt("min"), max.toInt("max"), byDefault.toInt("default")));
    }

    @StarlarkMethod(
        name = "option",
        doc = "An option of a choice or an items slot that wears an item's icon: option('steep', icon ="
            + " 'minecraft:deepslate_tile_stairs'). An option written as a bare string wears its own icon when it"
            + " is an item, and none otherwise.",
        parameters = {
            @Param(name = "key"),
            @Param(name = "icon", defaultValue = "None", named = true, positional = false)})
    public Offered option(String key, Object icon) throws EvalException {
        return new Offered(new Face.Option(key,
            icon == Starlark.NONE ? Optional.empty() : Optional.of(id(Starlark.str(icon)))));
    }

    @StarlarkMethod(
        name = "choice",
        doc = "A knob the player picks one of a fixed set with. Options are plain words ('steep'), ids, or"
            + " option(...) to give one an icon.",
        parameters = {
            @Param(name = "key"), @Param(name = "options"),
            @Param(name = "default", named = true, positional = false),
            @Param(name = "icon", defaultValue = "'minecraft:paper'", named = true, positional = false)})
    public Knob choice(String key, Sequence<?> options, String byDefault, String icon) throws EvalException {
        List<Face.Option> offered = offeredOf(options);
        List<ResourceLocation> ids = new ArrayList<>();
        for (Face.Option option : offered) {
            ids.add(optionId(option.key()));
        }
        ResourceLocation fallback = optionId(byDefault);
        if (!ids.contains(fallback)) {
            throw Starlark.errorf("choice '%s' defaults to '%s', which is not one of its options", key, byDefault);
        }
        return new Knob(new Schema.Setting.Choice(key, AS_WRITTEN, id(icon), ids, fallback), offered);
    }

    @StarlarkMethod(
        name = "items",
        doc = "A slot the player fills with blocks — a palette a part can be built out of. The player ticks any"
            + " of the options, which are block ids, '#tags', or option(...) to give one an icon; left out, the"
            + " slot offers its defaults alone. What is ticked reaches the pattern in the order written here.",
        parameters = {
            @Param(name = "key"),
            @Param(name = "options", defaultValue = "None"),
            @Param(name = "default", named = true, positional = false),
            @Param(name = "icon", defaultValue = "'minecraft:paper'", named = true, positional = false)})
    public Knob items(String key, Object options, Sequence<?> byDefault, String icon) throws EvalException {
        List<ItemFilter> held = filters(byDefault);
        if (options == Starlark.NONE) {
            List<Face.Option> own = new ArrayList<>();
            for (Object entry : byDefault) {
                own.add(new Face.Option(String.valueOf(entry), Optional.empty()));
            }
            return new Knob(new Schema.Setting.Items(key, AS_WRITTEN, id(icon), held), own);
        }
        if (!(options instanceof Sequence<?> listed)) {
            throw Starlark.errorf("the options of items '%s' are a list, got %s", key, Starlark.type(options));
        }
        List<Face.Option> offered = offeredOf(listed);
        List<ItemFilter> admitted = new ArrayList<>();
        for (Face.Option option : offered) {
            admitted.add(filter(option.key()));
        }
        for (ItemFilter each : held) {
            if (!admitted.contains(each)) {
                throw Starlark.errorf("items '%s' defaults to '%s', which is not one of its options", key,
                    each.describe());
            }
        }
        List<ItemFilter> ordered = new ArrayList<>(admitted);
        ordered.retainAll(held);
        return new Knob(new Schema.Setting.Items(key, AS_WRITTEN, id(icon), ordered), offered);
    }

    private static List<Face.Option> offeredOf(Sequence<?> options) throws EvalException {
        List<Face.Option> offered = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Object entry : options) {
            Face.Option option = entry instanceof Offered written
                ? written.option() : new Face.Option(String.valueOf(entry), Optional.empty());
            if (!seen.add(option.key())) {
                throw Starlark.errorf("the option '%s' is offered twice", option.key());
            }
            offered.add(option);
        }
        return offered;
    }

    @StarlarkMethod(
        name = "rule",
        doc = "A named rule. Calling it on a scope answers a node the drawing expands in the rule's phase (the"
            + " caller's own when None), as fn(site, scope, *args, **kwargs). label or labels name the scope for"
            + " queries in later phases; attrs are handed down to everything the rule draws, to be read with"
            + " attr(name); priority puts a rule before its fellows in the same phase, higher first. A call may"
            + " add to any of them with label =, labels =, name =, attrs = and priority =.",
        parameters = {
            @Param(name = "name"), @Param(name = "fn"),
            @Param(name = "phase", defaultValue = "None", named = true, positional = false),
            @Param(name = "priority", defaultValue = "0", named = true, positional = false),
            @Param(name = "label", defaultValue = "None", named = true, positional = false),
            @Param(name = "labels", defaultValue = "[]", named = true, positional = false),
            @Param(name = "attrs", defaultValue = "{}", named = true, positional = false)})
    public Rule rule(String name, StarlarkCallable fn, Object phase, StarlarkInt priority, Object label,
            Object labels, Dict<?, ?> attrs) throws EvalException {
        Set<String> named = new LinkedHashSet<>(labelsOf(labels));
        if (label != Starlark.NONE) {
            named.add(Starlark.str(label));
        }
        return new Rule(name, fn, phase == Starlark.NONE ? null : Starlark.str(phase), named,
            priority.toInt("priority"), attrsOf(attrs));
    }

    @StarlarkMethod(
        name = "attr",
        doc = "What a rule above this one handed down under this name, or a fallback where none did. Attributes"
            + " pass from a rule to everything it draws, however deep.",
        parameters = {
            @Param(name = "name"),
            @Param(name = "default", defaultValue = "None", named = true, positional = false)},
        useStarlarkThread = true,
        allowReturnNones = true)
    public Object attr(String name, Object fallback, StarlarkThread thread) throws EvalException {
        Object found = Derivation.of(thread).attribute(name);
        return found == null ? fallback : found;
    }

    @StarlarkMethod(
        name = "report",
        doc = "Add to a tally the drawing hands back when it is done — how many rooms it made, how much glass it"
            + " asks for. Numbers add up; anything else is counted once under what it says.",
        parameters = {
            @Param(name = "key"),
            @Param(name = "value", defaultValue = "1", named = true)},
        useStarlarkThread = true)
    public void report(String key, Object value, StarlarkThread thread) throws EvalException {
        Derivation.of(thread).report(key, value);
    }

    @StarlarkMethod(
        name = "occluded",
        doc = "Whether every cell of a scope is taken by what by names: 'terrain', 'parts', 'world', or labels."
            + " Only earlier phases count, and never what this rule or those above it drew.",
        parameters = {@Param(name = "scope", named = true), @Param(name = "by", named = true)},
        useStarlarkThread = true)
    public boolean occluded(Scope scope, Object by, StarlarkThread thread) throws EvalException {
        Derivation drawing = Derivation.of(thread);
        Derivation.By looking = Derivation.By.parse(by);
        BoundingBox box = checkedScan(scope.bounds());
        for (BlockPos cell : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            if (scope.holds(cell.getX() + 0.5D, cell.getY() + 0.5D, cell.getZ() + 0.5D)
                && !drawing.occupied(cell.getX(), cell.getY(), cell.getZ(), looking)) {
                return false;
            }
        }
        return true;
    }

    @StarlarkMethod(
        name = "overlaps",
        doc = "Whether any cell of a scope is taken by what by names.",
        parameters = {@Param(name = "scope", named = true), @Param(name = "by", named = true)},
        useStarlarkThread = true)
    public boolean overlaps(Scope scope, Object by, StarlarkThread thread) throws EvalException {
        return overlapping(Derivation.of(thread), scope, Derivation.By.parse(by));
    }

    private static boolean overlapping(Derivation drawing, Scope scope, Derivation.By looking)
            throws EvalException {
        BoundingBox box = checkedScan(scope.bounds());
        for (BlockPos cell : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            if (scope.holds(cell.getX() + 0.5D, cell.getY() + 0.5D, cell.getZ() + 0.5D)
                && drawing.occupied(cell.getX(), cell.getY(), cell.getZ(), looking)) {
                return true;
            }
        }
        return false;
    }

    @StarlarkMethod(
        name = "touches",
        doc = "Whether a scope, itself clear of what by names, has it right beside it. A face looks only outward.",
        parameters = {@Param(name = "scope", named = true), @Param(name = "by", named = true)},
        useStarlarkThread = true)
    public boolean touches(Scope scope, Object by, StarlarkThread thread) throws EvalException {
        Derivation drawing = Derivation.of(thread);
        Derivation.By looking = Derivation.By.parse(by);
        if (overlapping(drawing, scope, looking)) {
            return false;
        }
        Vec3 out = scope.outward();
        List<Direction> ways = out == null ? List.of(Direction.values()) : List.of(Frame.nearest(out));
        BoundingBox box = checkedScan(scope.bounds());
        for (BlockPos cell : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            if (!scope.holds(cell.getX() + 0.5D, cell.getY() + 0.5D, cell.getZ() + 0.5D)) {
                continue;
            }
            for (Direction way : ways) {
                BlockPos beside = cell.relative(way);
                if (!scope.holds(beside.getX() + 0.5D, beside.getY() + 0.5D, beside.getZ() + 0.5D)
                    && drawing.occupied(beside.getX(), beside.getY(), beside.getZ(), looking)) {
                    return true;
                }
            }
        }
        return false;
    }

    @StarlarkMethod(
        name = "distance",
        doc = "How many cells out from a scope the nearest of what to names lies (0 when it overlaps), or None"
            + " if nothing lies within.",
        parameters = {
            @Param(name = "scope", named = true), @Param(name = "to", named = true),
            @Param(name = "within", defaultValue = "16", named = true, positional = false)},
        useStarlarkThread = true,
        allowReturnNones = true)
    public StarlarkInt distance(Scope scope, Object to, StarlarkInt within, StarlarkThread thread)
            throws EvalException {
        Derivation drawing = Derivation.of(thread);
        Derivation.By looking = Derivation.By.parse(to);
        BoundingBox box = checkedScan(scope.bounds());
        int reach = within.toInt("within");
        if (reach > Extent.MAX_EDGE) {
            throw Starlark.errorf("distance scans at most %d cells outward", Extent.MAX_EDGE);
        }
        if (overlapping(drawing, scope, looking)) {
            return StarlarkInt.of(0);
        }
        for (int ring = 1; ring <= reach; ring++) {
            Drafting.checkTime();
            BoundingBox outer = checkedScan(box.inflatedBy(ring));
            for (BlockPos cell : BlockPos.betweenClosed(outer.minX(), outer.minY(), outer.minZ(), outer.maxX(),
                    outer.maxY(), outer.maxZ())) {
                boolean onRing = cell.getX() == outer.minX() || cell.getX() == outer.maxX()
                    || cell.getY() == outer.minY() || cell.getY() == outer.maxY()
                    || cell.getZ() == outer.minZ() || cell.getZ() == outer.maxZ();
                if (onRing && drawing.occupied(cell.getX(), cell.getY(), cell.getZ(), looking)) {
                    return StarlarkInt.of(ring);
                }
            }
        }
        return null;
    }

    @StarlarkMethod(
        name = "tally",
        doc = "How many parts and rule calls earlier phases made under a label. As with occluded, never what"
            + " this rule or those above it drew.",
        parameters = {@Param(name = "label", named = true)},
        useStarlarkThread = true)
    public StarlarkInt tally(String label, StarlarkThread thread) throws EvalException {
        return StarlarkInt.of(Derivation.of(thread).tally(label));
    }

    @StarlarkMethod(
        name = "extend",
        doc = "A region grown from its edge in one direction (down, up, north, south, east or west) until it"
            + " meets a cell of a kind, at most max cells. Running out of max before meeting one stops the"
            + " drawing. keep = False answers only what was grown, or None if nothing was.",
        parameters = {
            @Param(name = "region"),
            @Param(name = "direction", defaultValue = "'down'", named = true),
            @Param(name = "until", defaultValue = "'ground'", named = true, positional = false),
            @Param(name = "max", defaultValue = "32", named = true, positional = false),
            @Param(name = "keep", defaultValue = "True", named = true, positional = false)},
        useStarlarkThread = true,
        allowReturnNones = true)
    public Shape extend(Object region, String direction, String until, StarlarkInt max, boolean keep,
            StarlarkThread thread) throws EvalException {
        Derivation drawing = Derivation.of(thread);
        Direction step = Direction.byName(direction.toLowerCase(Locale.ROOT));
        if (step == null) {
            throw Starlark.errorf("a region extends up, down, north, south, east or west, not '%s'", direction);
        }
        Solid solid = solidOf(region);
        BlockClass wanted = BlockClass.parse(until);
        int limit = max.toInt("max");
        if (limit > Extent.MAX_EDGE) {
            throw Starlark.errorf("a region extends at most %d cells", Extent.MAX_EDGE);
        }
        Set<BlockPos> inside = cellsOf(solid);
        Set<BlockPos> grown = new HashSet<>();
        for (BlockPos cell : inside) {
            if (inside.contains(cell.relative(step))) {
                continue;
            }
            List<BlockPos> run = new ArrayList<>();
            boolean met = false;
            for (int cells = 1; cells <= limit; cells++) {
                BlockPos at = cell.relative(step, cells);
                if (inside.contains(at) || drawing.belowWorld(at.getY())
                    || wanted.matches(drawing.read(at.getX(), at.getY(), at.getZ()))) {
                    met = true;
                    break;
                }
                if (grown.size() + run.size() >= Lattice.maxCells()) {
                    throw Starlark.errorf("extended region exceeds %d cells", Lattice.maxCells());
                }
                run.add(at);
            }
            if (!met) {
                throw drawing.stop(DraftRefusal.NO_GROUND, "nothing " + until + " within " + limit + " cells "
                    + step.getName() + " of " + cell.toShortString());
            }
            grown.addAll(run);
        }
        if (grown.isEmpty()) {
            return keep ? new Shape(solid) : null;
        }
        Solid added = new Solid.Cells(grown);
        return new Shape(keep ? new Solid.Group(List.of(solid, added)) : added);
    }

    @StarlarkMethod(
        name = "fill_below",
        doc = "Only what lies between a region's underside and the ground below it, or None where it already"
            + " stands on the ground.",
        parameters = {
            @Param(name = "region"),
            @Param(name = "until", defaultValue = "'ground'", named = true, positional = false),
            @Param(name = "max", defaultValue = "32", named = true, positional = false)},
        useStarlarkThread = true,
        allowReturnNones = true)
    public Shape fillBelow(Object region, String until, StarlarkInt max, StarlarkThread thread) throws EvalException {
        return extend(region, "down", until, max, false, thread);
    }

    @StarlarkMethod(
        name = "terrain",
        doc = "The cells of a scope that are of a kind ('solid' by default), as a shape, or None if there are none."
            + " clear('dig', terrain(...)) digs out only what is there.",
        parameters = {
            @Param(name = "scope"),
            @Param(name = "of", defaultValue = "'solid'", named = true, positional = false)},
        useStarlarkThread = true,
        allowReturnNones = true)
    public Shape terrain(Scope scope, String of, StarlarkThread thread) throws EvalException {
        Derivation drawing = Derivation.of(thread);
        BlockClass wanted = BlockClass.parse(of);
        BoundingBox box = checkedScan(scope.bounds());
        Set<BlockPos> found = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            if (scope.holds(cell.getX() + 0.5D, cell.getY() + 0.5D, cell.getZ() + 0.5D)
                && wanted.matches(drawing.read(cell.getX(), cell.getY(), cell.getZ()))) {
                found.add(cell.immutable());
            }
        }
        return found.isEmpty() ? null : new Shape(new Solid.Cells(found));
    }

    @StarlarkMethod(
        name = "conform",
        doc = "A region lifted column by column so its underside lies offset cells above the one cell over the"
            + " ground. smooth reads the ground between columns, so a slope comes out as slabs and stairs when"
            + " the part is fitted 'stepped'.",
        parameters = {
            @Param(name = "region"),
            @Param(name = "offset", defaultValue = "0", named = true, positional = false),
            @Param(name = "smooth", defaultValue = "False", named = true, positional = false)},
        useStarlarkThread = true)
    public Shape conform(Object region, StarlarkInt offset, boolean smooth, StarlarkThread thread)
            throws EvalException {
        Derivation drawing = Derivation.of(thread);
        Solid solid = solidOf(region);
        BoundingBox box = checkedScan(solid.bounds());
        int width = Scope.span(box, Direction.Axis.X);
        int depth = Scope.span(box, Direction.Axis.Z);
        double[] lift = new double[width * depth];
        int above = offset.toInt("offset");
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                Integer ground = drawing.ground(box.minX() + x, box.minZ() + z);
                if (ground == null) {
                    throw drawing.stop(DraftRefusal.NO_GROUND, "no ground under column (" + (box.minX() + x) + ", "
                        + (box.minZ() + z) + ")");
                }
                lift[z * width + x] = ground + 1 + above - box.minY();
            }
        }
        return new Shape(new Solid.Lifted(solid, box.minX(), box.minZ(), width, lift, smooth));
    }

    static BoundingBox checkedScan(BoundingBox box) throws EvalException {
        int max = Lattice.maxCells();
        if (!Extent.fits(box, max)) {
            throw Starlark.errorf("draft scan exceeds %d cells or %d cells along an edge", max, Extent.MAX_EDGE);
        }
        return box;
    }

    private static Set<BlockPos> cellsOf(Solid solid) throws EvalException {
        BoundingBox box = checkedScan(solid.bounds());
        Set<BlockPos> cells = new HashSet<>();
        for (BlockPos cell : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(),
                box.maxZ())) {
            if (Octants.of(solid, cell.getX(), cell.getY(), cell.getZ()) != Octants.NONE) {
                cells.add(cell.immutable());
            }
        }
        return cells;
    }

    private static Direction.Axis longest(BoundingBox box) {
        int x = Scope.span(box, Direction.Axis.X);
        int y = Scope.span(box, Direction.Axis.Y);
        int z = Scope.span(box, Direction.Axis.Z);
        if (y >= x && y >= z) {
            return Direction.Axis.Y;
        }
        return x >= z ? Direction.Axis.X : Direction.Axis.Z;
    }

    static Solid solidOf(Object region) throws EvalException {
        if (region instanceof Shape shape) {
            return shape.solid();
        }
        if (region instanceof Scope scope) {
            return scope.solid();
        }
        if (region instanceof Made made) {
            return made.part().solid();
        }
        if (region instanceof Sequence<?> many) {
            List<Solid> solids = new ArrayList<>();
            for (Object each : many) {
                solids.add(solidOf(each));
            }
            return shaped(() -> new Solid.Group(solids));
        }
        throw Starlark.errorf("this takes a shape, a scope, a part or a list of them, got %s",
            Starlark.type(region));
    }

    private static Sequence<?> sequenceOf(Object written, String wanted) throws EvalException {
        if (written instanceof Sequence<?> many) {
            return many;
        }
        throw Starlark.errorf("%s, got %s", wanted, Starlark.type(written));
    }

    private static Materials materialsOf(Object palette) throws EvalException {
        if (palette instanceof Materials materials) {
            return materials;
        }
        if (palette instanceof Sequence<?> listed) {
            List<ItemFilter> admits = filters(listed);
            return shaped(() -> Materials.inOrder(admits));
        }
        throw Starlark.errorf("a palette is a list of blocks or mix(...), got %s", Starlark.type(palette));
    }

    private static Set<String> labelsOf(Object labels) throws EvalException {
        return new LinkedHashSet<>(Rule.strings(labels));
    }

    static Map<String, Object> attrsOf(Dict<?, ?> written) throws EvalException {
        Map<String, Object> handed = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : written.entrySet()) {
            if (!(entry.getKey() instanceof String name)) {
                throw Starlark.errorf("an attribute is named with a string, got %s", Starlark.type(entry.getKey()));
            }
            handed.put(name, entry.getValue());
        }
        return handed;
    }

    private static Massing.Over overOf(Object over) throws EvalException {
        if (over instanceof String word) {
            return switch (word.toLowerCase(Locale.ROOT)) {
                case "all" -> Massing.Over.ALL;
                case "empty" -> Massing.Over.EMPTY;
                default -> new Massing.Over(Massing.Over.Kind.LABELS, Set.of(word));
            };
        }
        return new Massing.Over(Massing.Over.Kind.LABELS, Set.copyOf(Rule.strings(over)));
    }

    private static BlockState stateOf(String written, StarlarkThread thread) throws EvalException {
        var missing = new TreeSet<ResourceLocation>();
        BlockState state = stateOf(written, missing);
        if (!missing.isEmpty()) {
            Derivation.of(thread).missing(missing);
        }
        return state;
    }

    private static BlockState stateOf(String written, Set<ResourceLocation> missing) throws EvalException {
        if (missingState(written, BuiltInRegistries.BLOCK::containsKey, missing)) {
            return Blocks.STRUCTURE_VOID.defaultBlockState();
        }
        return stateOf(written);
    }

    private static CompoundTag unknownState(String written) {
        CompoundTag state = new CompoundTag();
        int bracket = written.indexOf('[');
        state.putString("Name", ResourceLocation.parse(bracket < 0 ? written : written.substring(0, bracket)).toString());
        if (bracket >= 0 && written.endsWith("]")) {
            CompoundTag properties = new CompoundTag();
            for (String property : written.substring(bracket + 1, written.length() - 1).split(",")) {
                String[] pair = property.split("=", 2);
                if (pair.length == 2) {
                    properties.putString(pair[0].trim(), pair[1].trim());
                }
            }
            state.put("Properties", properties);
        }
        return state;
    }

    static boolean missingState(String written, Predicate<ResourceLocation> registered,
            Set<ResourceLocation> missing) {
        int bracket = written.indexOf('[');
        ResourceLocation block = ResourceLocation.tryParse(bracket < 0 ? written : written.substring(0, bracket));
        if (block != null && !registered.test(block)) {
            missing.add(block);
            return true;
        }
        return false;
    }

    private static BlockState stateOf(String written) throws EvalException {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), written, false).blockState();
        } catch (CommandSyntaxException unreadable) {
            throw Starlark.errorf("'%s' is not a block state: %s", written, unreadable.getMessage());
        }
    }

    private interface Making<T> {
        T make();
    }

    private static <T> T shaped(Making<T> making) throws EvalException {
        try {
            return making.make();
        } catch (IllegalArgumentException refused) {
            throw Starlark.errorf("%s", refused.getMessage());
        }
    }

    static List<ItemFilter> filters(Sequence<?> written) throws EvalException {
        List<ItemFilter> filters = new ArrayList<>();
        for (Object entry : written) {
            filters.add(filter(String.valueOf(entry)));
        }
        return filters;
    }

    static ItemFilter filter(String written) throws EvalException {
        return written.startsWith("#") ? ItemFilter.tag(id(written.substring(1))) : ItemFilter.item(id(written));
    }

    private static ResourceLocation id(String written) throws EvalException {
        ResourceLocation parsed = ResourceLocation.tryParse(written);
        if (parsed == null) {
            throw Starlark.errorf("'%s' is not an id", written);
        }
        return parsed;
    }

    private static ResourceLocation optionId(String written) throws EvalException {
        if (written.contains(":")) {
            return id(written);
        }
        ResourceLocation plain = ResourceLocation.tryBuild(DraftSite.PLAIN, written);
        if (plain == null) {
            throw Starlark.errorf("a choice option is a word of a-z, 0-9, _, - and ., or an id; got '%s'", written);
        }
        return plain;
    }

    @StarlarkMethod(name = "tapered_box", doc = "A rectangular solid with continuously inset top edges, in blocks.",
        parameters = {@Param(name = "scope"), @Param(name = "inset_x"), @Param(name = "inset_z")})
    public Shape taperedBox(Scope scope, Object insetX, Object insetZ) throws EvalException {
        double x = number(insetX, "inset_x");
        double z = number(insetZ, "inset_z");
        return new Shape(shaped(() -> new Solid.TaperedBox(scope.frame(), scope.size(), x, z)));
    }

    @StarlarkMethod(name = "profiled_sweep", doc = "A continuous rounded roof or pavement along local triples."
        + " The quartic crown and upturned edge follow the nearest point of the line, including its elevation."
        + " flat_ends clips the two ends to transverse planes instead of round caps.",
        parameters = {@Param(name = "scope"), @Param(name = "points"), @Param(name = "width"),
            @Param(name = "elevation"), @Param(name = "rise"), @Param(name = "upturn"), @Param(name = "thickness"),
            @Param(name = "flat_ends", defaultValue = "False", named = true, positional = false)})
    public Shape profiledSweep(Scope scope, Sequence<?> points, Object width, Object elevation, Object rise,
            Object upturn, Object thickness, boolean flatEnds) throws EvalException {
        List<Vec3> line = new ArrayList<>();
        for (Object point : points) {
            if (!(point instanceof Sequence<?> triple) || triple.size() != 3) {
                throw Starlark.errorf("a profiled sweep follows [x, y, z] triples");
            }
            line.add(new Vec3(number(triple.get(0), "x"), number(triple.get(1), "y"), number(triple.get(2), "z")));
        }
        double wide = number(width, "width");
        double base = number(elevation, "elevation");
        double crown = number(rise, "rise");
        double edge = number(upturn, "upturn");
        double course = number(thickness, "thickness");
        return new Shape(shaped(() -> new Solid.ProfiledSweep(scope.frame(), line, wide, base, crown, edge,
            course, flatEnds)));
    }

    @StarlarkMethod(name = "offset_scope", doc = "Move a scope continuously along its local axes, in block units.",
        parameters = {@Param(name = "scope"), @Param(name = "x"), @Param(name = "y"), @Param(name = "z")})
    public Scope offsetScope(Scope scope, Object x, Object y, Object z) throws EvalException {
        return scope.framed(scope.frame().moved(number(x, "x"), number(y, "y"), number(z, "z")), scope.size());
    }

}
