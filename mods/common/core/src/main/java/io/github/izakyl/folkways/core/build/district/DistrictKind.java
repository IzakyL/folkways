package io.github.izakyl.folkways.core.build.district;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.build.draft.Face;
import io.github.izakyl.folkways.core.build.draft.Pattern;
import io.github.izakyl.folkways.core.build.draft.Patterns;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner.Parameters;
import io.github.izakyl.folkways.core.build.district.DistrictPlanner.Range;
import io.github.izakyl.folkways.core.front.api.Schema;
import io.github.izakyl.folkways.core.script.api.Profile;
import io.github.izakyl.folkways.core.script.api.ScriptRuntime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.starlark.java.eval.Dict;
import net.starlark.java.eval.EvalException;
import net.starlark.java.eval.Sequence;
import net.starlark.java.eval.Starlark;
import net.starlark.java.eval.StarlarkCallable;
import net.starlark.java.eval.StarlarkFloat;
import net.starlark.java.eval.StarlarkInt;
import net.starlark.java.eval.StarlarkList;
import net.starlark.java.eval.StarlarkThread;
import net.starlark.java.eval.StarlarkValue;
import net.starlark.java.eval.Tuple;

public record DistrictKind(ResourceLocation id, Layer layer, Schema knobs, Face face, Parameters lots,
        Map<String, List<Template>> roles, List<Layout> layout, Map<String, String> crossings, String pattern,
        boolean network, String streetPattern, Map<String, String> mountedRoles,
        Parameters mountedLots, String gradingPattern, Map<String, String> mountedStreets,
        ResourceLocation field, String fence, String bridge, String breadth, List<String> requires,
        CompoundTag fixed, Map<String, String> bridgeKnobs, String patternNamespace) {

    /** A crossing drawn by the right of way itself, as part of its own path: the other side keeps its road. */
    public static final String SELF = "self";

    /**
     * Base districts hold the ground and plan lots on it; rights of way run through them. Groundwork lies over
     * either without taking or giving up ground, prepares what is under it and is let go once it has.
     */
    public enum Layer {
        BASE, RIGHT_OF_WAY, GROUNDWORK
    }

    public record Template(String name, int weight, List<Knob> knobs) implements StarlarkValue {
        public Template {
            knobs = List.copyOf(knobs);
        }

        CompoundTag draw(Random random) {
            var tag = new CompoundTag();
            knobs.forEach(knob -> knob.draw(tag, random));
            return tag;
        }
    }

    @FunctionalInterface
    public interface Knob {
        void draw(CompoundTag tag, Random random);
    }

    public record Layout(String role, int per, Map<String, Integer> weights)
            implements StarlarkValue {

        public Layout {
            weights = Map.copyOf(weights);
            if (per < (role.isEmpty() ? 0 : 1)
                    || weights.values().stream().anyMatch(n -> n < 1)) {
                throw new IllegalArgumentException("Invalid district layout");
            }
        }
    }

    public DistrictKind {
        if (ResourceLocation.tryBuild(patternNamespace, "pattern") == null || patternNamespace.isEmpty()) {
            throw new IllegalArgumentException("Invalid pattern_namespace");
        }
        roles = Map.copyOf(roles);
        mountedRoles = Map.copyOf(mountedRoles);
        mountedStreets = Map.copyOf(mountedStreets);
        if (!roles.keySet().containsAll(mountedRoles.keySet())) {
            throw new IllegalArgumentException("Unknown mounted role");
        }
        layout = List.copyOf(layout);
        crossings = Map.copyOf(crossings);
        requires = List.copyOf(requires);
        if (layer == Layer.RIGHT_OF_WAY && pattern.isBlank()) {
            throw new IllegalArgumentException("A right-of-way kind needs a pattern");
        }
        if (layer == Layer.GROUNDWORK
                && (field != null || !roles.isEmpty() || !layout.isEmpty() || !pattern.isBlank())) {
            throw new IllegalArgumentException("Groundwork plans no lots, field or pattern");
        }
        if (field != null && (layer != Layer.BASE || !roles.isEmpty() || !layout.isEmpty())) {
            throw new IllegalArgumentException("A field must be a base kind without lots");
        }
        if (field == null && !fence.isEmpty()) {
            throw new IllegalArgumentException("Only a field is fenced");
        }
        for (Layout entry : layout) {
            if (!roles.keySet().containsAll(entry.weights().keySet())
                    || (!entry.role().isEmpty() && !roles.containsKey(entry.role()))) {
                throw new IllegalArgumentException("Unknown role in layout");
            }
        }
    }

    public String mountedStreet(String type) {
        return switch (type) {
            case "floor_stair" -> mountedStreets.getOrDefault(type, streetPattern);
            case "wall" -> mountedStreets.getOrDefault(type, "district_wall_walkway");
            case "stair" -> mountedStreets.getOrDefault(type, "district_switchback_stair");
            case "ceiling" -> mountedStreets.getOrDefault(type, "district_suspension_bridge");
            case "ladder" -> mountedStreets.getOrDefault(type, "district_cliff_ladder");
            case "cliff_transition" -> crossings.getOrDefault(type, "district_cliff_transition");
            case "ceiling_transition" -> crossings.getOrDefault(type, "district_ceiling_transition");
            default -> "";
        };
    }

    public static DistrictKind parse(ResourceLocation id, String source) {
        return parse(id, source, wanted -> Optional.ofNullable(Patterns.sources().get(wanted)));
    }

    static DistrictKind parse(ResourceLocation id, String source,
            Function<ResourceLocation, Optional<String>> libraries) {
        Map<String, Object> vocabulary = new LinkedHashMap<>(Pattern.postVocabulary());
        vocabulary.put("variant", new StarlarkCallable() {
            @Override
            public String getName() {
                return "variant";
            }

            @Override
            public Object call(StarlarkThread thread, Tuple args, Dict<String, Object> kwargs) throws EvalException {
                if (args.size() != 1 || !(args.get(0) instanceof String name)
                        || kwargs.keySet().stream().anyMatch(key -> !key.equals("weight") && !key.equals("knobs"))) {
                    throw Starlark.errorf("variant takes a template and optional weight and knobs");
                }
                int weight = integer(kwargs, "weight", 1);
                if (weight < 1) {
                    throw Starlark.errorf("weight must be positive");
                }
                List<Knob> knobs = new ArrayList<>();
                for (var entry : dictionary(kwargs.get("knobs"), "knobs").entrySet()) {
                    if (!(entry.getKey() instanceof String key)) {
                        throw Starlark.errorf("knob keys must be strings");
                    }
                    knobs.add(knob(key, entry.getValue()));
                }
                return new Template(name, weight, knobs);
            }
        });
        vocabulary.put("place", new StarlarkCallable() {
            @Override
            public String getName() {
                return "place";
            }

            @Override
            public Object call(StarlarkThread thread, Tuple args, Dict<String, Object> kwargs) throws EvalException {
                if (args.size() != 1 || !(args.get(0) instanceof String role)
                        || kwargs.size() != 1 || !(kwargs.get("per") instanceof StarlarkInt density)) {
                    throw Starlark.errorf("place takes a role and required integer per");
                }
                int per = density.toInt("per");
                if (per < 1) {
                    throw Starlark.errorf("per must be at least 1");
                }
                return new Layout(role, per, Map.of());
            }
        });
        vocabulary.put("fill", new StarlarkCallable() {
            @Override
            public String getName() {
                return "fill";
            }

            @Override
            public Object call(StarlarkThread thread, Tuple args, Dict<String, Object> kwargs) throws EvalException {
                if (args.size() != 1 || !kwargs.isEmpty()) {
                    throw Starlark.errorf("fill takes weights");
                }
                Map<String, Integer> weights = new LinkedHashMap<>();
                for (var entry : dictionary(args.get(0), "fill").entrySet()) {
                    if (!(entry.getKey() instanceof String role) || !(entry.getValue() instanceof StarlarkInt count)) {
                        throw Starlark.errorf("fill maps roles to weights");
                    }
                    weights.put(role, count.toInt("weight"));
                }
                return new Layout("", 0, weights);
            }
        });
        var runtime = new ScriptRuntime(Profile.draftPattern(Duration.ofSeconds(5), vocabulary,
            Pattern::libraryId, (name, message) -> { }));
        var loaded = ScriptRuntime.result(runtime.submit(() -> {
            runtime.checkSource(source);
            return runtime.load(id, source, libraries);
        }));
        var module = loaded.module();
        try {
            Layer layer = Layer.valueOf(((String) module.getGlobal("layer")).toUpperCase(Locale.ROOT));
            Parameters parameters = parameters(dictionary(module.getGlobal("lots"), "lots"));
            Object mounted = module.getGlobal("mounted_lots");
            Map<String, String> crossings = strings(module.getGlobal("crossings"));
            Object network = module.getGlobal("network");
            if (network != null && !(network instanceof Boolean)) {
                throw Starlark.errorf("network must be a boolean");
            }
            return new DistrictKind(id, layer, Pattern.schema(module.getGlobal("knobs")),
                Pattern.face(module, loaded.libraries()), parameters,
                roles(module.getGlobal("roles")), sequence(module.getGlobal("layout"), Layout.class, "layout"),
                crossings, module.getGlobal("pattern") instanceof String name ? name : "",
                network instanceof Boolean explicit ? explicit
                    : layer == Layer.BASE || layer == Layer.RIGHT_OF_WAY && crossings.isEmpty(),
                module.getGlobal("street") instanceof String street ? street : "",
                strings(module.getGlobal("mounted_roles")),
                mounted == null ? parameters : parameters(dictionary(mounted, "mounted_lots")),
                module.getGlobal("grading") instanceof String grading ? grading : "",
                strings(module.getGlobal("mounted_streets")),
                module.getGlobal("field") instanceof String field ? PlatformIds.parse(field) : null,
                module.getGlobal("fence") instanceof String fence ? fence : "",
                module.getGlobal("bridge") instanceof String bridge ? bridge : "",
                module.getGlobal("breadth") instanceof String breadth ? breadth : "width",
                sequence(module.getGlobal("requires"), String.class, "requires"),
                fixed(module.getGlobal("fixed")),
                strings(module.getGlobal("bridge_knobs")),
                module.getGlobal("pattern_namespace") instanceof String ns ? ns : id.getNamespace());
        } catch (EvalException | RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid district kind " + id + ": " + invalid.getMessage(), invalid);
        }
    }

    private static Map<String, List<Template>> roles(Object value) throws EvalException {
        Map<String, List<Template>> roles = new LinkedHashMap<>();
        for (var entry : dictionary(value, "roles").entrySet()) {
            String role = (String) entry.getKey();
            if (entry.getValue() instanceof String name) {
                roles.put(role, List.of(new Template(name, 1, List.of())));
            } else if (entry.getValue() instanceof StarlarkList<?> list && !list.isEmpty()) {
                roles.put(role, sequence(list, Template.class, "variants"));
            } else {
                throw Starlark.errorf("role %s needs a template or a nonempty list of variants", role);
            }
        }
        return roles;
    }

    private static Knob knob(String key, Object value) throws EvalException {
        if (value instanceof Tuple pair && pair.size() == 2
                && pair.get(0) instanceof StarlarkInt low && pair.get(1) instanceof StarlarkInt high) {
            int min = low.toInt(key);
            int max = high.toInt(key);
            if (min > max) {
                throw Starlark.errorf("invalid range for %s", key);
            }
            return (tag, random) -> tag.putInt(key, (int) random.nextLong(min, (long) max + 1));
        }
        if (value instanceof StarlarkList<?> list && !list.isEmpty()) {
            if (list.get(0) instanceof String) {
                var choices = sequence(list, String.class, key);
                return (tag, random) -> tag.putString(key, choices.get(random.nextInt(choices.size())));
            }
            var flags = sequence(list, Boolean.class, key);
            return (tag, random) -> tag.putBoolean(key, flags.get(random.nextInt(flags.size())));
        }
        throw Starlark.errorf("knob %s needs an integer pair or a nonempty list of strings or booleans", key);
    }

    /** Knob values a right of way always draws its pattern with, whatever the painter chose. */
    private static CompoundTag fixed(Object value) throws EvalException {
        var tag = new CompoundTag();
        for (var entry : dictionary(value, "fixed").entrySet()) {
            String key = (String) entry.getKey();
            if (entry.getValue() instanceof Boolean flag) {
                tag.putBoolean(key, flag);
            } else if (entry.getValue() instanceof StarlarkInt count) {
                tag.putInt(key, count.toInt(key));
            } else if (entry.getValue() instanceof String text) {
                tag.putString(key, text);
            } else {
                throw Starlark.errorf("fixed knob %s is a boolean, an integer or a string", key);
            }
        }
        return tag;
    }

    private static Parameters parameters(Map<?, ?> lots) throws EvalException {
        Object force = lots.get("forceStreetAccess");
        if (force != null && !Boolean.TRUE.equals(force)) {
            throw Starlark.errorf("forceStreetAccess must be true");
        }
        return new Parameters(range(lots, "lotWidth", 9, 17), range(lots, "lotDepth", 11, 17),
            integer(lots, "lotAreaMin", 1), integer(lots, "lotAreaMax", 289), integer(lots, "streetWidth", 3),
            integer(lots, "streetSpacing", 32), number(lots.get("irregularity"), 0), true);
    }

    private static Map<?, ?> dictionary(Object value, String name) throws EvalException {
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw Starlark.errorf("%s is a dictionary", name);
        }
        return map;
    }

    private static <T> List<T> sequence(Object value, Class<T> type, String name) throws EvalException {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof Sequence<?> sequence) || sequence.stream().anyMatch(entry -> !type.isInstance(entry))) {
            throw Starlark.errorf("Invalid %s list", name);
        }
        return sequence.stream().map(type::cast).toList();
    }

    private static Map<String, String> strings(Object value) throws EvalException {
        Map<String, String> result = new LinkedHashMap<>();
        dictionary(value, "mapping").forEach((key, element) -> result.put((String) key, (String) element));
        return result;
    }

    private static Range range(Map<?, ?> map, String key, int min, int max) throws EvalException {
        if (map.get(key) instanceof Sequence<?> pair && pair.size() == 2) {
            return new Range(((StarlarkInt) pair.get(0)).toInt(key), ((StarlarkInt) pair.get(1)).toInt(key));
        }
        if (map.containsKey(key)) {
            throw Starlark.errorf("%s is a pair of integers", key);
        }
        return new Range(min, max);
    }

    private static int integer(Map<?, ?> map, String key, int fallback) throws EvalException {
        if (map.get(key) instanceof StarlarkInt integer) {
            return integer.toInt(key);
        }
        if (map.containsKey(key)) {
            throw Starlark.errorf("%s is an integer", key);
        }
        return fallback;
    }

    private static double number(Object value, double fallback) throws EvalException {
        if (value instanceof StarlarkFloat floating) {
            return floating.toDouble();
        }
        if (value instanceof StarlarkInt integer) {
            return integer.toBigInteger().doubleValue();
        }
        if (value != null) {
            throw Starlark.errorf("irregularity is a number");
        }
        return fallback;
    }
}
